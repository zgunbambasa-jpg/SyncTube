package com.synctube.data.remote.sponsorblock

import com.synctube.domain.model.SegmentAction
import com.synctube.domain.model.SegmentCategory
import com.synctube.domain.model.SponsorSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SponsorBlockService @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    companion object {
        private const val BASE_URL = "https://sponsor.ajay.app"

        // Категорії які пропускаємо за замовчуванням
        val DEFAULT_CATEGORIES = listOf(
            SegmentCategory.SPONSOR,
            SegmentCategory.INTRO,
            SegmentCategory.OUTRO,
            SegmentCategory.SELF_PROMO,
            SegmentCategory.INTERACTION
        )
    }

    /**
     * Отримати сегменти для пропуску/заглушення.
     * @param videoId YouTube Video ID
     * @param categories категорії для фільтрації
     */
    suspend fun getSegments(
        videoId: String,
        categories: List<SegmentCategory> = DEFAULT_CATEGORIES
    ): List<SponsorSegment> = withContext(Dispatchers.IO) {
        try {
            val categoriesParam = categories.joinToString(",", "[\"", "\"]") { "\"${it.apiName}\"" }
                .replace(",\"", "\",\"")

            val url = "$BASE_URL/api/skipSegments/$videoId" +
                    "?categories=${categoriesParam.encodeUrl()}" +
                    "&actionTypes=[\"skip\",\"mute\",\"chapter\"]"

            val request = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "SyncTube/1.0")
                .build()

            val response = okHttpClient.newCall(request).execute()

            if (response.code == 404) {
                // Сегментів немає — нормально
                return@withContext emptyList()
            }

            val body = response.body?.string() ?: return@withContext emptyList()
            val rawSegments = json.decodeFromString<List<RawSegment>>(body)

            rawSegments.mapNotNull { raw ->
                val category = SegmentCategory.entries.find { it.apiName == raw.category }
                    ?: return@mapNotNull null
                val action = when (raw.actionType) {
                    "skip" -> SegmentAction.SKIP
                    "mute" -> SegmentAction.MUTE
                    "chapter" -> SegmentAction.CHAPTER
                    else -> SegmentAction.SKIP
                }

                SponsorSegment(
                    uuid = raw.UUID,
                    category = category,
                    startMs = (raw.segment[0] * 1000).toLong(),
                    endMs = (raw.segment[1] * 1000).toLong(),
                    actionType = action
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "SponsorBlock API error for video $videoId")
            emptyList()
        }
    }

    /**
     * Поскаржитись на сегмент (голосувати проти).
     */
    suspend fun voteSegment(uuid: String, vote: Int = 0) = withContext(Dispatchers.IO) {
        // vote: 0 = downvote, 1 = upvote
        try {
            val request = Request.Builder()
                .url("$BASE_URL/api/voteOnSponsorTime?UUID=$uuid&type=$vote")
                .post(okhttp3.RequestBody.create(null, ByteArray(0)))
                .build()
            okHttpClient.newCall(request).execute()
        } catch (e: Exception) {
            Timber.e(e, "Failed to vote on segment $uuid")
        }
    }

    private fun String.encodeUrl() = java.net.URLEncoder.encode(this, "UTF-8")
}

@Serializable
data class RawSegment(
    val UUID: String,
    val category: String,
    val segment: List<Double>,
    val actionType: String = "skip",
    val videoDuration: Double = 0.0,
    val locked: Int = 0,
    val votes: Int = 0
)
