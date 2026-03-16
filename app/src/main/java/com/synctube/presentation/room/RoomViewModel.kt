package com.synctube.presentation.room

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synctube.core.network.WebRtcManager
import com.synctube.core.player.PlayerController
import com.synctube.data.remote.innertube.InnertubeService
import com.synctube.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class RoomViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val webRtcManager: WebRtcManager,
    val playerController: PlayerController,
    private val innertubeService: InnertubeService
) : ViewModel() {

    // ─── State ─────────────────────────────────────────────────────────────

    private val _uiState = MutableStateFlow(RoomUiState())
    val uiState: StateFlow<RoomUiState> = _uiState.asStateFlow()

    // WebView IFrame player state
    private val _webPlayerState = MutableStateFlow(WebPlayerState())
    val webPlayerState: StateFlow<WebPlayerState> = _webPlayerState.asStateFlow()

    val playerState = playerController.playerState
    val connectionState = webRtcManager.connectionState
    val peerCount = webRtcManager.peers.map { it.size }
    val peers: StateFlow<Set<String>> = webRtcManager.peers

    val localPeerId: String = UUID.randomUUID().toString().take(8)
    private val localUserId get() = localPeerId
    private val localUserName = "User_$localUserId"

    // Вимірювання RTT для корекції затримки
    private val pingTimes = mutableMapOf<String, Long>()
    private var averageLatencyMs = 0L

    // ─── Init ──────────────────────────────────────────────────────────────

    init {
        playerController.initialize()
        observeP2PMessages()
        observeLocalPlayerChanges()
        observePlayerErrors()
    }

    // ─── Кімната ──────────────────────────────────────────────────────────

    fun createRoom(): String {
        val roomId = generateRoomCode()
        // Встановлюємо roomId синхронно — щоб UI одразу показав код кімнати
        _uiState.update { it.copy(roomId = roomId, isHost = true) }
        viewModelScope.launch {
            webRtcManager.joinRoom(roomId, localUserId, isCreator = true)
        }
        return roomId
    }

    fun joinRoom(roomId: String) {
        viewModelScope.launch {
            webRtcManager.joinRoom(roomId, localUserId)
            _uiState.update { it.copy(roomId = roomId, isHost = false) }
        }
    }

    fun syncRoomId(roomId: String) {
        if (_uiState.value.roomId == null) {
            _uiState.update { it.copy(roomId = roomId) }
        }
    }

    fun leaveRoom() {
        webRtcManager.leaveRoom()
        playerController.exoPlayer.stop()
        _uiState.update { it.copy(roomId = null, isHost = false) }
    }

    // ─── Відео ────────────────────────────────────────────────────────────

    fun loadVideo(videoId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingVideo = true, error = null) }
            Timber.d("loadVideo: $videoId -> WebView IFrame (Innertube bypassed)")

            // Метадані (необов'язково — для назви в плейлисті)
            val info = try {
                innertubeService.getVideoInfo(videoId)
            } catch (e: Exception) {
                com.synctube.domain.model.VideoInfo(
                    id = videoId, title = videoId, channelName = "",
                    thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg", durationMs = 0L
                )
            }

            // WebView IFrame відтворює відео напряму — stream URL не потрібен
            _webPlayerState.update { it.copy(
                videoId = videoId, isPlaying = true, positionMs = 0L,
                seekToMs = 0L, seekVersion = 0, isReady = false
            )}

            val videoInfo = info.copy(
                title = info.title.takeIf { it.isNotBlank() && it != videoId } ?: videoId
            )
            _uiState.update { state ->
                val updated = state.playlist.map { if (it.id == videoId) videoInfo else it }
                state.copy(
                    currentVideo = videoInfo, isLoadingVideo = false,
                    playlist = if (state.playlist.any { it.id == videoId }) updated
                               else state.playlist + videoInfo
                )
            }
            webRtcManager.broadcast(P2PMessage.SyncState(
                com.synctube.domain.model.VideoState(
                    videoId = videoId, positionMs = 0L, isPlaying = true,
                    updatedBy = localUserId, updatedAtMs = System.currentTimeMillis()
                )
            ))
        }
    }

    fun search(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, searchResults = emptyList()) }
            try {
                Timber.d("Starting search: $query")
                val results = innertubeService.search(query)
                Timber.d("Search done: ${results.size} results")
                _uiState.update { it.copy(searchResults = results, isSearching = false) }
                if (results.isEmpty()) {
                    Timber.w("Search returned 0 results for: $query")
                }
            } catch (e: Exception) {
                Timber.e(e, "Search failed: $query")
                _uiState.update { it.copy(
                    isSearching = false,
                    error = "Помилка пошуку: ${e.message?.take(60)}"
                ) }
            }
        }
    }

    // ─── Чат ──────────────────────────────────────────────────────────────

    fun sendChatMessage(text: String) {
        if (text.isBlank()) return
        val message = ChatMessage(
            id = UUID.randomUUID().toString(),
            senderId = localUserId,
            senderName = localUserName,
            text = text.trim(),
            timestampMs = System.currentTimeMillis(),
            videoPositionMs = playerController.exoPlayer.currentPosition
        )
        _uiState.update { it.copy(chatMessages = it.chatMessages + message) }
        webRtcManager.broadcast(P2PMessage.Chat(message.toSerializable()))
    }

    // ─── P2P ──────────────────────────────────────────────────────────────

    private fun observeP2PMessages() {
        viewModelScope.launch {
            webRtcManager.messages.collect { message ->
                when (message) {
                    is P2PMessage.SyncState -> {
                        // Застосовуємо стан від піра до WebPlayer
                        val state = message.state
                        applyRemoteWebState(
                            videoId = state.videoId ?: "",
                            positionMs = state.positionMs + averageLatencyMs / 2,
                            isPlaying = state.isPlaying
                        )
                    }

                    is P2PMessage.Chat -> {
                        _uiState.update { it.copy(chatMessages = it.chatMessages + message.message.toDomain()) }
                    }

                    is P2PMessage.Ping -> {
                        // Відповідаємо на ping
                        webRtcManager.broadcast(P2PMessage.Pong(
                            sentAtMs = message.sentAtMs,
                            receivedAtMs = System.currentTimeMillis()
                        ))
                    }

                    is P2PMessage.Pong -> {
                        // Вимірюємо RTT
                        val rtt = System.currentTimeMillis() - message.sentAtMs
                        averageLatencyMs = (averageLatencyMs + rtt) / 2
                        Timber.d("RTT: ${rtt}ms, avg: ${averageLatencyMs}ms")
                    }

                    is P2PMessage.PlaylistUpdated -> {
                        _uiState.update { it.copy(playlist = message.playlist.map { it.toDomain() }) }
                    }

                    else -> {}
                }
            }
        }
    }

    private fun observeLocalPlayerChanges() {
        viewModelScope.launch {
            playerController.localStateChanged.collect { state ->
                webRtcManager.broadcast(P2PMessage.SyncState(
                    state.copy(updatedBy = localUserId)
                ))
            }
        }
    }

    private fun observePlayerErrors() {
        viewModelScope.launch {
            playerController.playerState.collect { state ->
                state.playerError?.let { error ->
                    _uiState.update { it.copy(error = "Плеєр: $error", isLoadingVideo = false) }
                }
            }
        }
    }

    private fun broadcastVideoChange(videoId: String, streamUrl: String) {
        // Сповіщаємо пірів про новий відеоId (вони завантажать стрім самостійно)
        // (Не передаємо URL — кожен отримує свій через Innertube)
        webRtcManager.broadcast(P2PMessage.SyncState(VideoState(
            videoId = videoId,
            positionMs = 0L,
            isPlaying = true,
            updatedBy = localUserId,
            updatedAtMs = System.currentTimeMillis()
        )))
    }

    // ─── UI actions ────────────────────────────────────────────────────────

    // ─── WebView IFrame Player ────────────────────────────────────────────────

    fun onWebPlayerReady() {
        _webPlayerState.update { it.copy(isReady = true) }
        Timber.d("WebPlayer ready, videoId=${_webPlayerState.value.videoId}")
    }

    fun onWebPlayerPositionChanged(positionMs: Long) {
        _webPlayerState.update { it.copy(positionMs = positionMs) }
        // Broadcast sync to peers every ~2s (don't spam)
        if (positionMs % 2000L < 500L) {
            broadcastWebState()
        }
    }

    fun onWebPlayerTitleChanged(title: String) {
        val videoId = _webPlayerState.value.videoId
        if (videoId.isBlank()) return
        _uiState.update { state ->
            val updated = state.playlist.map {
                if (it.id == videoId) it.copy(title = title) else it
            }
            state.copy(
                playlist = updated,
                currentVideo = state.currentVideo?.takeIf { it.id == videoId }?.copy(title = title)
                    ?: state.currentVideo
            )
        }
    }

    fun onWebPlayerDurationChanged(durationMs: Long) {
        _webPlayerState.update { it.copy(durationMs = durationMs) }
    }

    fun onWebPlayerQualitiesAvailable(qualities: List<String>) {
        _webPlayerState.update { it.copy(availableQualities = qualities) }
    }

    fun onWebPlayerQualityChanged(quality: String) {
        _webPlayerState.update { it.copy(currentQuality = quality) }
    }

    fun webSetQuality(quality: String) {
        _webPlayerState.update { it.copy(currentQuality = quality) }
    }

    fun onWebPlayerStateChanged(isPlaying: Boolean) {
        val prev = _webPlayerState.value.isPlaying
        _webPlayerState.update { it.copy(isPlaying = isPlaying) }
        if (prev != isPlaying) {
            broadcastWebState()
        }
    }

    fun webPlayPause() {
        _webPlayerState.update { it.copy(isPlaying = !it.isPlaying) }
        broadcastWebState()
    }

    fun webSeekTo(positionMs: Long) {
        _webPlayerState.update { it.copy(
            seekToMs = positionMs,
            seekVersion = it.seekVersion + 1,
            positionMs = positionMs
        )}
        broadcastWebState()
    }
    fun webSetSpeed(speed: Float) {
        _webPlayerState.update { it.copy(playbackSpeed = speed) }
        broadcastWebState()
    }

    private fun broadcastWebState() {
        val state = _webPlayerState.value
        webRtcManager.broadcast(P2PMessage.SyncState(
            com.synctube.domain.model.VideoState(
                videoId = state.videoId,
                positionMs = state.positionMs,
                isPlaying = state.isPlaying,
                updatedBy = localUserId,
                updatedAtMs = System.currentTimeMillis()
            )
        ))
    }

    fun applyRemoteWebState(videoId: String, positionMs: Long, isPlaying: Boolean) {
        val current = _webPlayerState.value
        if (videoId != current.videoId && videoId.isNotEmpty()) {
            // Інше відео — завантажуємо
            loadVideo(videoId)
            return
        }
        val drift = kotlin.math.abs(positionMs - current.positionMs)
        if (drift > 2000L) {
            // Велике відхилення — перемотуємо
            _webPlayerState.update { it.copy(
                seekToMs = positionMs,
                seekVersion = it.seekVersion + 1
            )}
        }
        if (isPlaying != current.isPlaying) {
            _webPlayerState.update { it.copy(isPlaying = isPlaying) }
        }
    }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    /** Діагностика — викликається з UI для перевірки API */
    fun diagnoseVideo(videoId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(error = null, isLoadingVideo = true) }
            try {
                Timber.d("DIAGNOSE: starting for $videoId")
                val streams = innertubeService.getVideoStreams(videoId)
                val msg = if (streams.isEmpty()) {
                    "DIAGNOSE: 0 streams. Перевір логи Timber (tag InnertubeService)"
                } else {
                    "DIAGNOSE OK: ${streams.keys} url=${streams.values.first().take(60)}"
                }
                Timber.d(msg)
                _uiState.update { it.copy(isLoadingVideo = false, error = msg) }
            } catch (e: Exception) {
                Timber.e(e, "DIAGNOSE exception")
                _uiState.update { it.copy(isLoadingVideo = false, error = "DIAGNOSE EX: ${e.message}") }
            }
        }
    }
    fun clearSearch() = _uiState.update { it.copy(searchResults = emptyList()) }
    fun setShowChat(show: Boolean) = _uiState.update { it.copy(showChat = show) }
    fun setShowSearch(show: Boolean) = _uiState.update { it.copy(showSearch = show) }

    // ─── Helpers ──────────────────────────────────────────────────────────

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars.random() }.joinToString("")
    }

    override fun onCleared() {
        super.onCleared()
        playerController.release()
        webRtcManager.leaveRoom()
    }
}

data class RoomUiState(
    val roomId: String? = null,
    val isHost: Boolean = false,
    val currentVideo: VideoInfo? = null,
    val playlist: List<VideoInfo> = emptyList(),
    val chatMessages: List<ChatMessage> = emptyList(),
    val searchResults: List<VideoInfo> = emptyList(),
    val isLoadingVideo: Boolean = false,
    val isSearching: Boolean = false,
    val showChat: Boolean = false,
    val showSearch: Boolean = false,
    val error: String? = null
)
