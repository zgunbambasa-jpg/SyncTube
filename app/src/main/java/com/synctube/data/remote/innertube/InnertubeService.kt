package com.synctube.data.remote.innertube

import com.synctube.domain.model.VideoInfo
import com.synctube.domain.model.VideoQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Отримує YouTube стріми через прямий Innertube API.
 *
 * Стратегія клієнтів (2025):
 * 1. IOS        — повертає прямі URL без cipher, без po_token
 * 2. TVHTML5    — повертає прямі URL, не потребує токенів  
 * 3. ANDROID_TESTSUITE — bypass вікових обмежень
 *
 * Android ANDROID client з версії 2024 вимагає po_token → пропускаємо.
 */
@Singleton
class InnertubeService @Inject constructor(
    injectedClient: OkHttpClient  // отримуємо для сумісності з DI, але не використовуємо
) {
    // Власний чистий OkHttpClient - гарантовано без AdBlock та будь-яких interceptor-ів
    // Це критично: будь-який interceptor може заблокувати запити до youtube.com
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .build()
    companion object {
        // API key is public and required for Innertube calls without auth
        private const val API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        private const val BASE_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false&key=$API_KEY"
    }

    // Клієнти у порядку пріоритету (2025)
    // ANDROID з API ключем повертає прямі незашифровані URL
    private val clients = listOf(
        // ANDROID — найнадійніший для отримання прямих stream URL з API ключем
        InnertubeClient(
            name = "ANDROID",
            id = "3",
            version = "19.09.37",
            userAgent = "com.google.android.youtube/19.09.37 (Linux; U; Android 11; sdk_gphone_x86 Build/RSR1.210722.013.A6) gzip",
            extraStrings = mapOf("osVersion" to "11"),
            extraInts = mapOf("androidSdkVersion" to 30),
            useVisitorData = false
        ),
        // IOS — прямі URL без cipher
        InnertubeClient(
            name = "IOS",
            id = "5",
            version = "19.09.3",
            userAgent = "com.google.ios.youtube/19.09.3 (iPhone14,3; U; CPU iOS 15_6 like Mac OS X)",
            extraStrings = mapOf("deviceModel" to "iPhone14,3", "osVersion" to "15.6.0", "osName" to "iPhone"),
            useVisitorData = false
        ),
        // TVHTML5 — Smart TV, не вимагає токенів
        InnertubeClient(
            name = "TVHTML5",
            id = "7",
            version = "7.20240101",
            userAgent = "Mozilla/5.0 (SMART-TV; LINUX; Tizen 6.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/6.0 TV Safari/538.1",
            extraStrings = mapOf("clientFormFactor" to "LARGE_FORM_FACTOR"),
            useVisitorData = false
        ),
        // ANDROID_TESTSUITE — bypass деяких обмежень
        InnertubeClient(
            name = "ANDROID_TESTSUITE",
            id = "30",
            version = "1.9",
            userAgent = "com.google.android.youtube/1.9 (Linux; U; Android 11)",
            extraStrings = emptyMap(),
            extraInts = mapOf("androidSdkVersion" to 30),
            useVisitorData = false
        )
    )

    // ─── STREAMS ──────────────────────────────────────────────────────────

    // Публічна змінна для діагностики — останній статус від API
    var lastDiagnostic: String = ""
        private set
    private var lastFetchError: String = ""

    suspend fun getVideoStreams(videoId: String): Map<VideoQuality, String> =
        withContext(Dispatchers.IO) {
            Timber.d("getVideoStreams: $videoId")
            val diagLines = mutableListOf<String>()

            for (client in clients) {
                Timber.d("Trying client: ${client.name}")
                val json = fetchPlayer(videoId, client)
                if (json == null) {
                    diagLines.add("${client.name}: null | $lastFetchError")
                    lastFetchError = ""
                    continue
                }

                val playability = json["playabilityStatus"]?.safeObj
                val status = playability?.get("status")?.safePrim?.content ?: "NO_STATUS"
                val reason = playability?.get("reason")?.safePrim?.content ?: ""
                val errorScreen = playability?.get("errorScreen")?.safeObj
                    ?.get("playerErrorMessageRenderer")?.safeObj
                    ?.get("reason")?.safeObj
                    ?.get("runs")?.safeArr
                    ?.firstOrNull()?.safeObj?.get("text")?.safePrim?.content ?: ""

                diagLines.add("${client.name}: status=$status${if (reason.isNotEmpty()) " reason=$reason" else ""}${if (errorScreen.isNotEmpty()) " error=$errorScreen" else ""}")
                Timber.d("Client ${client.name}: status=$status reason=$reason errorScreen=$errorScreen")

                if (status != "OK") continue

                val streamingData = json["streamingData"]?.safeObj
                if (streamingData == null) {
                    diagLines.add("${client.name}: status=OK but NO streamingData!")
                    continue
                }

                // Діагностика що є в streamingData
                val hasDash = streamingData["dashManifestUrl"]?.safePrim?.content?.isNotEmpty() == true
                val hasHls  = streamingData["hlsManifestUrl"]?.safePrim?.content?.isNotEmpty() == true
                val fmtCount = streamingData["formats"]?.safeArr?.size ?: 0
                val adaptCount = streamingData["adaptiveFormats"]?.safeArr?.size ?: 0
                // Перевіряємо чи є cipher (зашифровані URL)
                val hasCipher = streamingData["formats"]?.safeArr?.any { fmt ->
                    fmt.safeObj?.get("signatureCipher") != null || fmt.safeObj?.get("cipher") != null
                } == true
                Timber.d("${client.name} streamingData: dash=$hasDash hls=$hasHls formats=$fmtCount adaptive=$adaptCount cipher=$hasCipher")
                diagLines.add("${client.name}: dash=$hasDash hls=$hasHls fmt=$fmtCount adp=$adaptCount cipher=$hasCipher")

                val result = extractStreams(streamingData)
                if (result.isNotEmpty()) {
                    Timber.d("Client ${client.name} succeeded: ${result.keys}")
                    lastDiagnostic = diagLines.joinToString(" | ")
                    return@withContext result
                } else {
                    diagLines.add("${client.name}: extractStreams returned empty!")
                }
            }

            lastDiagnostic = diagLines.joinToString(" | ")
            Timber.e("All clients failed. Diag: $lastDiagnostic")
            emptyMap()
        }

    private fun extractStreams(streamingData: JsonObject): Map<VideoQuality, String> {
        val result = mutableMapOf<VideoQuality, String>()

        // 1. DASH MPD — ExoPlayer сам обирає треки
        streamingData["dashManifestUrl"]?.safePrim?.content?.takeIf { it.isNotEmpty() }?.let {
            result[VideoQuality.AUTO] = it
            Timber.d("Stream: DASH MPD -> $it")
            return result
        }

        // 2. HLS
        streamingData["hlsManifestUrl"]?.safePrim?.content?.takeIf { it.isNotEmpty() }?.let {
            result[VideoQuality.AUTO] = it
            Timber.d("Stream: HLS -> $it")
        }

        // 3. Progressive formats (combined video+audio, itag 18=360p, 22=720p)
        streamingData["formats"]?.safeArr?.forEach { fmt ->
            val obj = fmt.safeObj ?: return@forEach
            val itag = obj["itag"]?.safePrim?.content?.toIntOrNull() ?: return@forEach

            // Логуємо кожен формат для діагностики
            val hasUrl    = obj["url"]?.safePrim?.content != null
            val hasCipher = obj["signatureCipher"] != null || obj["cipher"] != null
            Timber.d("Format itag=$itag hasUrl=$hasUrl hasCipher=$hasCipher")

            val url = obj["url"]?.safePrim?.content ?: return@forEach  // cipher — пропускаємо

            val quality = when (itag) {
                22   -> VideoQuality.Q720
                18   -> VideoQuality.Q360
                37   -> VideoQuality.Q1080
                17   -> VideoQuality.Q144
                else -> null
            } ?: return@forEach

            if (!result.containsKey(quality)) {
                result[quality] = url
                Timber.d("Stream: progressive itag=$itag -> $quality url=${url.take(60)}")
            }
        }

        // 4. Adaptive: video-only + audio-only → "videoUrl|||audioUrl" для MergingMediaSource
        if (result.isEmpty()) {
            val adaptive = streamingData["adaptiveFormats"]?.safeArr
            if (adaptive == null) {
                Timber.w("extractStreams: no adaptiveFormats either")
                return result
            }

            // Логуємо всі адаптивні формати
            adaptive.mapNotNull { it.safeObj }.forEach { obj ->
                val itag = obj["itag"]?.safePrim?.content
                val mime = obj["mimeType"]?.safePrim?.content ?: ""
                val hasUrl = obj["url"]?.safePrim?.content != null
                val hasCipher = obj["signatureCipher"] != null || obj["cipher"] != null
                Timber.d("Adaptive itag=$itag mime=${mime.take(20)} hasUrl=$hasUrl hasCipher=$hasCipher")
            }

            val bestVideo = adaptive.mapNotNull { it.safeObj }
                .filter { it["url"]?.safePrim?.content != null }
                .filter { (it["mimeType"]?.safePrim?.content ?: "").startsWith("video/") }
                .maxByOrNull { it["width"]?.safePrim?.content?.toIntOrNull() ?: 0 }

            val bestAudio = adaptive.mapNotNull { it.safeObj }
                .filter { it["url"]?.safePrim?.content != null }
                .filter { (it["mimeType"]?.safePrim?.content ?: "").startsWith("audio/") }
                .maxByOrNull { it["averageBitrate"]?.safePrim?.content?.toIntOrNull() ?: 0 }

            val vUrl = bestVideo?.get("url")?.safePrim?.content
            val aUrl = bestAudio?.get("url")?.safePrim?.content
            val vRes = bestVideo?.get("qualityLabel")?.safePrim?.content ?: "?"

            Timber.d("Best video: $vRes url=${vUrl?.take(60)} | Best audio url=${aUrl?.take(60)}")

            when {
                vUrl != null && aUrl != null -> {
                    result[VideoQuality.AUTO] = "$vUrl|||$aUrl"
                    Timber.d("Stream: adaptive merge ($vRes)")
                }
                vUrl != null -> {
                    result[VideoQuality.AUTO] = vUrl
                    Timber.w("Stream: video-only no audio ($vRes)")
                }
                else -> Timber.e("extractStreams: no usable urls in adaptiveFormats (all ciphered?)")
            }
        }

        return result
    }

    // ─── VIDEO INFO ────────────────────────────────────────────────────────

    suspend fun getVideoInfo(videoId: String): VideoInfo = withContext(Dispatchers.IO) {
        try {
            for (client in clients) {
                val json = fetchPlayer(videoId, client) ?: continue
                val status = json["playabilityStatus"]?.safeObj?.get("status")?.safePrim?.content
                if (status != "OK") continue
                val d = json["videoDetails"]?.safeObj ?: continue
                return@withContext VideoInfo(
                    id = videoId,
                    title = d["title"]?.safePrim?.content ?: videoId,
                    channelName = d["author"]?.safePrim?.content ?: "",
                    thumbnailUrl = d["thumbnail"]?.safeObj?.get("thumbnails")?.safeArr
                        ?.lastOrNull()?.safeObj?.get("url")?.safePrim?.content
                        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                    durationMs = (d["lengthSeconds"]?.safePrim?.content?.toLongOrNull() ?: 0L) * 1000L
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "getVideoInfo failed: $videoId")
        }
        VideoInfo(videoId, videoId, "", "https://i.ytimg.com/vi/$videoId/hqdefault.jpg", 0L)
    }

    // ─── SEARCH ───────────────────────────────────────────────────────────

    suspend fun search(query: String): List<VideoInfo> = withContext(Dispatchers.IO) {
        Timber.d("Searching: $query")
        searchWithIos(query).ifEmpty { searchWithWeb(query) }
    }

    // ─── PRIVATE ──────────────────────────────────────────────────────────

    private fun fetchPlayer(videoId: String, client: InnertubeClient): JsonObject? {
        return try {
            val clientObj = buildJsonObject {
                put("clientName", client.name)
                put("clientVersion", client.version)
                put("hl", "en")
                put("gl", "US")
                put("utcOffsetMinutes", 0)
                client.extraStrings.forEach { (k, v) -> put(k, v) }
                client.extraInts.forEach    { (k, v) -> put(k, v) }
            }

            val body = buildJsonObject {
                putJsonObject("context") { put("client", clientObj) }
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }.toString()

            val resp = okHttpClient.newCall(
                Request.Builder()
                    .url(BASE_URL)
                    .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("Content-Type", "application/json")
                    .header("X-YouTube-Client-Name", client.id)
                    .header("X-YouTube-Client-Version", client.version)
                    .header("User-Agent", client.userAgent)
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()
            ).execute()

            val bodyStr = resp.body?.string()
            Timber.d("fetchPlayer ${client.name}: HTTP ${resp.code} bodyLen=${bodyStr?.length}")
            Timber.d("fetchPlayer ${client.name} preview: ${bodyStr?.take(200)}")
            if (resp.code != 200) {
                lastFetchError = "${client.name} HTTP ${resp.code}: ${bodyStr?.take(100)}"
                Timber.e("fetchPlayer ${client.name}: HTTP ${resp.code}")
                return null
            }
            if (bodyStr.isNullOrEmpty()) {
                lastFetchError = "${client.name} empty body"
                Timber.e("fetchPlayer ${client.name}: empty body")
                return null
            }
            try {
                val parsed = Json { ignoreUnknownKeys = true; isLenient = true }
                    .parseToJsonElement(bodyStr)
                val obj = parsed.safeObj
                if (obj == null) {
                    // YouTube returned valid JSON but not an object (e.g. array or primitive)
                    lastFetchError = "${client.name} non-object JSON: ${bodyStr.take(100)}"
                    Timber.e("fetchPlayer ${client.name}: parsed JSON is not object: ${bodyStr.take(100)}")
                }
                obj
            } catch (parseEx: Exception) {
                lastFetchError = "${client.name} parse error: ${bodyStr.take(100)}"
                Timber.e("fetchPlayer ${client.name}: JSON parse failed on: ${bodyStr.take(200)}")
                null
            }
        } catch (e: Exception) {
            val cause = e.cause?.let { " caused by: " + it.javaClass.simpleName + ": " + it.message } ?: ""
            val msg = e.javaClass.simpleName + ": " + (e.message ?: "(no message)") + cause
            Timber.e(e, "fetchPlayer ${client.name} EXCEPTION: $msg")
            lastFetchError = msg
            null
        }
    }

    private fun searchWithIos(query: String): List<VideoInfo> = try {
        val json = postSearch(
            body = buildJsonObject {
                put("query", query)
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "IOS"); put("clientVersion", "19.45.4")
                        put("deviceModel", "iPhone16,2"); put("hl", "en"); put("gl", "US")
                    }
                }
            }.toString(),
            clientId = "5", clientVersion = "19.45.4",
            userAgent = "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)"
        )
        parseSearchResults(json)
    } catch (e: Exception) { Timber.w(e, "iOS search failed"); emptyList() }

    private fun searchWithWeb(query: String): List<VideoInfo> = try {
        val json = postSearch(
            body = buildJsonObject {
                put("query", query)
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB"); put("clientVersion", "2.20240813.00.00")
                        put("hl", "en"); put("gl", "US")
                    }
                }
            }.toString(),
            clientId = "1", clientVersion = "2.20240813.00.00",
            userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
        )
        parseSearchResults(json)
    } catch (e: Exception) { Timber.w(e, "Web search failed"); emptyList() }

    private fun postSearch(body: String, clientId: String, clientVersion: String, userAgent: String): JsonObject {
        val resp = okHttpClient.newCall(
            Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Content-Type", "application/json")
                .header("X-YouTube-Client-Name", clientId)
                .header("X-YouTube-Client-Version", clientVersion)
                .header("User-Agent", userAgent)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
        ).execute()
        val str = resp.body?.string() ?: "{}"
        return try { Json.parseToJsonElement(str).safeObj ?: buildJsonObject {} }
        catch (_: Exception) { buildJsonObject {} }
    }

    private fun parseSearchResults(json: JsonObject): List<VideoInfo> {
        val results = mutableListOf<VideoInfo>()
        try {
            val sections = json["contents"]?.safeObj
                ?.get("twoColumnSearchResultsRenderer")?.safeObj
                ?.get("primaryContents")?.safeObj
                ?.get("sectionListRenderer")?.safeObj
                ?.get("contents")?.safeArr
                ?: json["contents"]?.safeArr
                ?: return results
            sections.forEach { section ->
                section.safeObj?.get("itemSectionRenderer")?.safeObj
                    ?.get("contents")?.safeArr
                    ?.forEach { item ->
                        extractVideoFromSearch(item.safeObj ?: return@forEach)?.let { results.add(it) }
                    }
            }
        } catch (e: Exception) { Timber.e(e, "parseSearch error") }
        return results
    }

    private fun extractVideoFromSearch(obj: JsonObject): VideoInfo? {
        val r = obj["videoRenderer"]?.safeObj ?: obj["compactVideoRenderer"]?.safeObj ?: return null
        val id = r["videoId"]?.safePrim?.content ?: return null
        val title = r["title"]?.safeObj?.get("runs")?.safeArr?.firstOrNull()
            ?.safeObj?.get("text")?.safePrim?.content
            ?: r["title"]?.safeObj?.get("simpleText")?.safePrim?.content ?: return null
        val channel = r["ownerText"]?.safeObj?.get("runs")?.safeArr?.firstOrNull()
            ?.safeObj?.get("text")?.safePrim?.content
            ?: r["shortBylineText"]?.safeObj?.get("runs")?.safeArr?.firstOrNull()
                ?.safeObj?.get("text")?.safePrim?.content ?: ""
        val dur = r["lengthText"]?.safeObj?.get("simpleText")?.safePrim?.content?.parseDuration() ?: 0L
        return VideoInfo(id, title, channel, "https://i.ytimg.com/vi/$id/hqdefault.jpg", dur)
    }

    private fun String.parseDuration(): Long {
        val p = trim().split(":").mapNotNull { it.trim().toLongOrNull() }
        return when (p.size) {
            3 -> (p[0] * 3600 + p[1] * 60 + p[2]) * 1000
            2 -> (p[0] * 60 + p[1]) * 1000
            1 -> p[0] * 1000
            else -> 0L
        }
    }

    private val JsonElement.safeObj:  JsonObject?    get() = try { jsonObject   } catch (_: Exception) { null }
    private val JsonElement.safeArr:  JsonArray?     get() = try { jsonArray    } catch (_: Exception) { null }
    private val JsonElement.safePrim: JsonPrimitive? get() = try { jsonPrimitive } catch (_: Exception) { null }
}

private data class InnertubeClient(
    val name: String,
    val id: String,
    val version: String,
    val userAgent: String,
    val extraStrings: Map<String, String> = emptyMap(),
    val extraInts: Map<String, Int> = emptyMap(),
    val useVisitorData: Boolean = false
)
