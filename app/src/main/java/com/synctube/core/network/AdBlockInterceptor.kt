package com.synctube.core.network

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AdBlock interceptor для OkHttp.
 *
 * Блокує відомі рекламні ендпоінти YouTube на рівні HTTP-клієнта.
 * Оскільки ми використовуємо Innertube API для отримання прямих URL стріму,
 * більшість реклами вже відфільтрована. Цей interceptor — додатковий рівень захисту.
 *
 * Список оновлюється з EasyList / uBlock Origin filter list.
 */
@Singleton
class AdBlockInterceptor @Inject constructor() : Interceptor {

    companion object {
        private val AD_URL_PATTERNS = listOf(
            // YouTube рекламні ендпоінти
            Regex("youtube\\.com/api/stats/ads"),
            Regex("youtube\\.com/pagead"),
            Regex("youtube\\.com/ptracking"),
            Regex("youtube\\.com/youtubei/v1/log_event"),
            Regex("youtube\\.com/api/stats/qoe.*adformat"),
            // Google Ads мережа
            Regex("doubleclick\\.net"),
            Regex("googleadservices\\.com"),
            Regex("googlesyndication\\.com"),
            Regex("google-analytics\\.com/collect"),
            Regex("google\\.com/pagead"),

            // Додаткові трекери
            Regex("youtube\\.com/api/stats/watchtime.*adunit"),
            Regex("static\\.doubleclick\\.net"),
            Regex("ad\\.youtube\\.com"),
        )

        private val TRACKING_PATTERNS = listOf(
            Regex("youtube\\.com/api/stats/watchtime"),
            Regex("youtube\\.com/api/stats/playback"),
        )
    }

    private var isAdBlockEnabled = true
    private var isTrackingBlockEnabled = true

    fun setAdBlockEnabled(enabled: Boolean) { isAdBlockEnabled = enabled }
    fun setTrackingBlockEnabled(enabled: Boolean) { isTrackingBlockEnabled = enabled }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url.toString()

        if (isAdBlockEnabled && AD_URL_PATTERNS.any { it.containsMatchIn(url) }) {
            Timber.d("AdBlock: blocked $url")
            return emptyResponse(request)
        }

        if (isTrackingBlockEnabled && TRACKING_PATTERNS.any { it.containsMatchIn(url) }) {
            Timber.d("TrackingBlock: blocked $url")
            return emptyResponse(request)
        }

        return chain.proceed(request)
    }

    private fun emptyResponse(request: Request): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(204)
        .message("Blocked by SyncTube AdBlock")
        .body("".toResponseBody("text/plain".toMediaType()))
        .build()
}
