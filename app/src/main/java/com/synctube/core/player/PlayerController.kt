package com.synctube.core.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.synctube.data.remote.sponsorblock.SponsorBlockService
import com.synctube.domain.model.SegmentAction
import com.synctube.domain.model.SponsorSegment
import com.synctube.domain.model.VideoState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sponsorBlockService: SponsorBlockService
) {
    private val _playerState = MutableStateFlow(PlayerState())
    val playerState: StateFlow<PlayerState> = _playerState.asStateFlow()

    private val _localStateChanged = MutableSharedFlow<VideoState>(extraBufferCapacity = 8)
    val localStateChanged: SharedFlow<VideoState> = _localStateChanged.asSharedFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var sponsorSegments: List<SponsorSegment> = emptyList()
    private var positionCheckJob: Job? = null
    private var isApplyingRemoteState = false
    var isInitialized = false
        private set

    lateinit var exoPlayer: ExoPlayer
        private set

    // ─── Init ──────────────────────────────────────────────────────────────

    fun initialize() {
        if (isInitialized) return  // Захист від подвійної ініціалізації
        isInitialized = true

        // Чистий OkHttpClient без AdBlockInterceptor — стріми googlevideo.com не блокуються
        val streamOkHttp = okhttp3.OkHttpClient.Builder()
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val dataSourceFactory = OkHttpDataSource.Factory(streamOkHttp)
            .setUserAgent("com.google.android.youtube/19.09.37 (Linux; U; Android 11) gzip")

        exoPlayer = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(dataSourceFactory))
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply { addListener(playerListener) }

        startPositionTracking()
        Timber.d("PlayerController initialized")
    }

    fun release() {
        if (!isInitialized) return
        positionCheckJob?.cancel()
        exoPlayer.removeListener(playerListener)
        exoPlayer.release()
        scope.cancel()
        isInitialized = false
    }

    // ─── Відтворення ──────────────────────────────────────────────────────

    fun loadVideo(streamUrl: String, videoId: String, startPositionMs: Long = 0L) {
        if (!isInitialized) { Timber.e("loadVideo called before initialize()"); return }
        Timber.d("loadVideo: $videoId url=${streamUrl.take(80)}")

        // Зупиняємо попереднє відео
        exoPlayer.stop()
        exoPlayer.clearMediaItems()

        val MERGE_SEP = "|||"
        if (streamUrl.contains(MERGE_SEP)) {
            // Adaptive: video-only + audio-only потоки
            val parts = streamUrl.split(MERGE_SEP, limit = 2)
            val dsFactory = OkHttpDataSource.Factory(
                okhttp3.OkHttpClient.Builder()
                    .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
            ).setUserAgent("com.google.android.youtube/19.09.37 (Linux; U; Android 11) gzip")
            val videoSrc = ProgressiveMediaSource.Factory(dsFactory)
                .createMediaSource(MediaItem.fromUri(android.net.Uri.parse(parts[0])))
            val audioSrc = ProgressiveMediaSource.Factory(dsFactory)
                .createMediaSource(MediaItem.fromUri(android.net.Uri.parse(parts[1])))
            exoPlayer.setMediaSource(MergingMediaSource(videoSrc, audioSrc), startPositionMs)
            Timber.d("loadVideo: MergingMediaSource video+audio")
        } else {
            exoPlayer.setMediaItem(
                MediaItem.Builder().setUri(streamUrl).build(), startPositionMs
            )
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true

        _playerState.update { it.copy(
            isBuffering = true,
            isEnded = false,
            lastSkippedSegment = null
        ) }

        // SponsorBlock сегменти
        scope.launch {
            sponsorSegments = try {
                sponsorBlockService.getSegments(videoId)
            } catch (e: Exception) { emptyList() }
            Timber.d("SponsorBlock: ${sponsorSegments.size} segments")
            _playerState.update { it.copy(sponsorSegments = sponsorSegments) }
        }
    }

    fun play() {
        if (!isInitialized) return
        exoPlayer.play()
        if (!isApplyingRemoteState) broadcastState()
    }

    fun pause() {
        if (!isInitialized) return
        exoPlayer.pause()
        if (!isApplyingRemoteState) broadcastState()
    }

    fun seekTo(positionMs: Long, fromUser: Boolean = true) {
        if (!isInitialized) return
        exoPlayer.seekTo(positionMs)
        if (fromUser && !isApplyingRemoteState) broadcastState()
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!isInitialized) return
        exoPlayer.setPlaybackSpeed(speed)
        _playerState.update { it.copy(playbackSpeed = speed) }
        if (!isApplyingRemoteState) broadcastState()
    }

    // ─── Синхронізація ────────────────────────────────────────────────────

    fun applyRemoteState(state: VideoState, networkLatencyMs: Long = 0L) {
        if (!isInitialized) return
        isApplyingRemoteState = true
        try {
            val correctedPosition = state.positionMs + networkLatencyMs
            val drift = Math.abs(correctedPosition - exoPlayer.currentPosition)
            if (drift > SYNC_THRESHOLD_MS) exoPlayer.seekTo(correctedPosition)
            if (state.isPlaying && !exoPlayer.isPlaying) exoPlayer.play()
            else if (!state.isPlaying && exoPlayer.isPlaying) exoPlayer.pause()
            if (state.playbackSpeed != exoPlayer.playbackParameters.speed)
                exoPlayer.setPlaybackSpeed(state.playbackSpeed)
        } finally {
            isApplyingRemoteState = false
        }
    }

    // ─── SponsorBlock ──────────────────────────────────────────────────────

    private fun checkSponsorSegments(positionMs: Long) {
        sponsorSegments.forEach { segment ->
            if (positionMs in segment.startMs..segment.endMs) {
                when (segment.actionType) {
                    SegmentAction.SKIP -> {
                        seekTo(segment.endMs, fromUser = false)
                        _playerState.update { it.copy(lastSkippedSegment = segment) }
                    }
                    SegmentAction.MUTE -> {
                        exoPlayer.volume = 0f
                        scope.launch { delay(segment.endMs - positionMs); exoPlayer.volume = 1f }
                    }
                    SegmentAction.CHAPTER -> {}
                }
            }
        }
    }

    // ─── Internal ─────────────────────────────────────────────────────────

    private fun startPositionTracking() {
        positionCheckJob?.cancel()
        positionCheckJob = scope.launch {
            while (isActive) {
                if (isInitialized && ::exoPlayer.isInitialized) {
                    val pos = exoPlayer.currentPosition
                    checkSponsorSegments(pos)
                    _playerState.update { it.copy(currentPositionMs = pos) }
                }
                delay(500L)
            }
        }
    }

    private fun broadcastState() {
        if (!::exoPlayer.isInitialized) return
        _localStateChanged.tryEmit(VideoState(
            positionMs = exoPlayer.currentPosition,
            isPlaying = exoPlayer.isPlaying,
            playbackSpeed = exoPlayer.playbackParameters.speed,
            updatedAtMs = System.currentTimeMillis()
        ))
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playerState.update { it.copy(isPlaying = isPlaying) }
            if (!isApplyingRemoteState) broadcastState()
        }

        override fun onPlaybackStateChanged(state: Int) {
            val stateName = when(state) {
                Player.STATE_IDLE     -> "IDLE"
                Player.STATE_BUFFERING -> "BUFFERING"
                Player.STATE_READY    -> "READY"
                Player.STATE_ENDED    -> "ENDED"
                else -> "UNKNOWN"
            }
            Timber.d("ExoPlayer state: $stateName")
            _playerState.update { it.copy(
                isBuffering = state == Player.STATE_BUFFERING,
                isEnded     = state == Player.STATE_ENDED,
                duration    = if (::exoPlayer.isInitialized) exoPlayer.duration.coerceAtLeast(0L) else 0L
            ) }
        }

        override fun onPlayerError(error: PlaybackException) {
            Timber.e(error, "ExoPlayer error: ${error.message}")
            _playerState.update { it.copy(
                isBuffering = false,
                playerError = error.message ?: "Помилка відтворення"
            ) }
        }
    }

    companion object {
        private const val SYNC_THRESHOLD_MS = 1000L
    }
}

data class PlayerState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val currentPositionMs: Long = 0L,
    val duration: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val sponsorSegments: List<SponsorSegment> = emptyList(),
    val lastSkippedSegment: SponsorSegment? = null,
    val playerError: String? = null
)
