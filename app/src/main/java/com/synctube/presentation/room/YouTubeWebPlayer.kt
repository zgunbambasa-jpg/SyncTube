package com.synctube.presentation.room

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import timber.log.Timber

// Мережевий блок рекламних запитів (shouldInterceptRequest)
private val AD_PATTERNS = listOf(
    "pagead", "doubleclick.net", "googleadservices", "googlesyndication",
    "ad.youtube.com", "googleads.", "securepubads",
    "imasdk.googleapis.com",   // IMA SDK — pre-roll реклама
    "google.com/pagead",
    "youtube.com/api/stats/ads", "youtube.com/api/stats/atr",
    "youtube.com/pagead", "youtube.com/ptracking"
)

// Desktop UA — потрібен для youtube-nocookie.com IFrame API
private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
    "AppleWebKit/537.36 (KHTML, like Gecko) " +
    "Chrome/124.0.0.0 Safari/537.36"

// HTML сторінка з IFrame youtube-nocookie.com — офіційний спосіб без реклами
private fun buildNoCookieHtml(videoId: String) = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<style>
*{margin:0;padding:0;box-sizing:border-box}
html,body{width:100%;height:100%;background:#000;overflow:hidden}
#player{position:fixed;top:0;left:0;width:100%;height:100%}
</style>
</head>
<body>
<div id="player"></div>
<script>
var tag = document.createElement('script');
tag.src = 'https://www.youtube.com/iframe_api';
var first = document.getElementsByTagName('script')[0];
first.parentNode.insertBefore(tag, first);

var player, timer, readySent = false;

function onYouTubeIframeAPIReady() {
    player = new YT.Player('player', {
        videoId: '$videoId',
        host: 'https://www.youtube-nocookie.com',
        playerVars: {
            autoplay: 1,
            playsinline: 1,
            controls: 0,
            rel: 0,
            modestbranding: 1,
            iv_load_policy: 3,
            fs: 0,
            enablejsapi: 1,
            origin: 'https://www.youtube-nocookie.com',
            disablekb: 1
        },
        events: {
            onReady: function(e) {
                if (!readySent) {
                    readySent = true;
                    try { Android.onReady(); } catch(ex) {}
                }
                // Назва відео
                try {
                    var title = player.getVideoData().title;
                    if (title) Android.onTitleChanged(title);
                } catch(ex) {}
                // Тривалість
                try {
                    var dur = player.getDuration();
                    if (dur > 0) Android.onDurationChanged(dur);
                } catch(ex) {}
                timer = setInterval(function() {
                    try {
                        var state = player.getPlayerState();
                        if (state === 1) Android.onTimeUpdate(player.getCurrentTime());
                        // Тривалість може з'явитись пізніше
                        var d = player.getDuration();
                        if (d > 0) Android.onDurationChanged(d);
                    } catch(ex) {}
                }, 500);
                // Якості
                try {
                    var qs = player.getAvailableQualityLevels();
                    if (qs && qs.length > 0) Android.onQualitiesAvailable(JSON.stringify(qs));
                } catch(ex) {}
            },
            onStateChange: function(e) {
                try {
                    if (e.data === 1) Android.onStateChange(1);
                    else if (e.data === 2 || e.data === 0) Android.onStateChange(2);
                } catch(ex) {}
            },
            onError: function(e) {
                Timber.d('YT error: ' + e.data);
            }
        }
    });
}

// Команди керування
window.syncPlay    = function() { try { player.playVideo(); } catch(e){} };
window.syncPause   = function() { try { player.pauseVideo(); } catch(e){} };
window.syncSeek    = function(s) { try { player.seekTo(parseFloat(s), true); } catch(e){} };
window.syncSetSpeed = function(r) { try { player.setPlaybackRate(parseFloat(r)); } catch(e){} };
window.syncSetQuality = function(q) {
    try {
        if (q === 'auto') player.setPlaybackQuality('default');
        else { player.setPlaybackQuality(q); player.setPlaybackQualityRange(q, q); }
        Android.onQualityChanged(q);
    } catch(e){}
};

// Перехоплюємо тап — показуємо наш UI
document.addEventListener('click', function(e) {
    e.stopImmediatePropagation();
    e.preventDefault();
    try { Android.onVideoTapped(); } catch(ex) {}
}, true);
document.addEventListener('touchstart', function(e) {
    e.stopImmediatePropagation();
    try { Android.onVideoTapped(); } catch(ex) {}
}, true);
</script>
</body>
</html>
""".trimIndent()

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeWebPlayer(
    videoId: String,
    isPlaying: Boolean,
    seekToMs: Long,
    seekVersion: Int,
    playbackSpeed: Float,
    onPlayerReady: () -> Unit,
    onPositionChanged: (positionMs: Long) -> Unit,
    onPlayingChanged: (isPlaying: Boolean) -> Unit,
    onDurationChanged: (durationMs: Long) -> Unit = {},
    onQualitiesAvailable: (qualities: List<String>) -> Unit = {},
    onQualityChanged: (quality: String) -> Unit = {},
    onVideoTapped: () -> Unit = {},
    onTitleChanged: (String) -> Unit = {},
    currentQuality: String = "auto",
    modifier: Modifier = Modifier
) {
    val currentVideoId = remember { mutableStateOf("") }
    val webViewRef    = remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(isPlaying) {
        val wv = webViewRef.value ?: return@LaunchedEffect
        if (isPlaying) wv.evaluateJavascript("if(window.syncPlay)syncPlay();", null)
        else           wv.evaluateJavascript("if(window.syncPause)syncPause();", null)
    }
    LaunchedEffect(seekVersion) {
        if (seekVersion == 0) return@LaunchedEffect
        val wv = webViewRef.value ?: return@LaunchedEffect
        wv.evaluateJavascript("if(window.syncSeek)syncSeek(${seekToMs/1000.0});", null)
    }
    LaunchedEffect(playbackSpeed) {
        val wv = webViewRef.value ?: return@LaunchedEffect
        wv.evaluateJavascript("if(window.syncSetSpeed)syncSetSpeed($playbackSpeed);", null)
    }
    LaunchedEffect(currentQuality) {
        val wv = webViewRef.value ?: return@LaunchedEffect
        wv.evaluateJavascript("if(window.syncSetQuality)syncSetQuality('$currentQuality');", null)
    }

    AndroidView(
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    cacheMode = WebSettings.LOAD_DEFAULT
                    allowContentAccess = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    userAgentString = DESKTOP_UA
                    databaseEnabled = true
                }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                webChromeClient = object : WebChromeClient() {
                    override fun onPermissionRequest(request: PermissionRequest) {
                        request.grant(request.resources)
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        Timber.d("WebView loaded: $url")
                        CookieManager.getInstance().flush()
                    }
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val host = request.url.host ?: return true
                        return !(host.endsWith("youtube.com") ||
                                 host.endsWith("youtube-nocookie.com") ||
                                 host.endsWith("ytimg.com") ||
                                 host.endsWith("googlevideo.com") ||
                                 host.endsWith("ggpht.com"))
                    }
                    // Мережевий рівень блокування реклами
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        val url = request.url.toString()
                        return if (AD_PATTERNS.any { url.contains(it) }) {
                            Timber.d("AdBlock: $url")
                            WebResourceResponse("text/plain", "utf-8",
                                java.io.ByteArrayInputStream(ByteArray(0)))
                        } else null
                    }
                }
                addJavascriptInterface(object : Any() {
                    @JavascriptInterface fun onReady() { onPlayerReady() }
                    @JavascriptInterface fun onStateChange(state: Int) {
                        when (state) { 1 -> onPlayingChanged(true); 2, 0 -> onPlayingChanged(false) }
                    }
                    @JavascriptInterface fun onTimeUpdate(sec: Double) {
                        onPositionChanged((sec * 1000).toLong())
                    }
                    @JavascriptInterface fun onDurationChanged(sec: Double) {
                        onDurationChanged((sec * 1000).toLong())
                    }
                    @JavascriptInterface fun onQualitiesAvailable(json: String) {
                        try {
                            val arr = org.json.JSONArray(json)
                            val qs = (0 until arr.length()).map { arr.getString(it) }
                            onQualitiesAvailable(qs)
                        } catch (e: Exception) {}
                    }
                    @JavascriptInterface fun onQualityChanged(quality: String) { onQualityChanged(quality) }
                    @JavascriptInterface fun onVideoTapped() { onVideoTapped() }
                    @JavascriptInterface fun onTitleChanged(title: String) { onTitleChanged(title) }
                }, "Android")
                webViewRef.value = this
            }
        },
        update = { wv ->
            webViewRef.value = wv
            if (videoId.isNotEmpty() && videoId != currentVideoId.value) {
                currentVideoId.value = videoId
                Timber.d("Loading $videoId via youtube-nocookie.com IFrame")
                wv.loadDataWithBaseURL(
                    "https://www.youtube-nocookie.com",
                    buildNoCookieHtml(videoId),
                    "text/html", "utf-8", null
                )
            }
        },
        modifier = modifier
    )
}
