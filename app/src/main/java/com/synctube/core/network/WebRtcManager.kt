package com.synctube.core.network

import com.synctube.BuildConfig
import com.synctube.domain.model.P2PMessage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.*
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * P2P синхронізація через WebSocket.
 *
 * Архітектура:
 * - Кожен учасник підключається до WebSocket сервера кімнати
 * - Сервер relay передає повідомлення між учасниками (broadcast/unicast)
 * - Медіатрафік НЕ проходить через сервер — тільки JSON стан плеєра (~1кб/с)
 *
 * Чому WebSocket замість WebRTC DataChannel:
 * - Не потребує нативних .so бібліотек
 * - Простіша відладка
 * - Достатньо для синхронізації JSON (~100-200 байт на повідомлення)
 * - WebRTC виправданий лише для аудіо/відеозв'язку
 */
@Singleton
class WebRtcManager @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    // ─── Public state ──────────────────────────────────────────────────────

    private val _messages = MutableSharedFlow<P2PMessage>(extraBufferCapacity = 64)
    val messages: SharedFlow<P2PMessage> = _messages.asSharedFlow()

    private val _peers = MutableStateFlow<Set<String>>(emptySet())
    val peers: StateFlow<Set<String>> = _peers.asStateFlow()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    // ─── Internal ──────────────────────────────────────────────────────────

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webSocket: WebSocket? = null
    private var localPeerId: String = ""
    private var currentRoomId: String = ""
    private var reconnectJob: Job? = null
    private var isCreator: Boolean = false

    // ─── Init (no-op, kept for API compatibility) ──────────────────────────
    fun initialize() { /* WebSocket не потребує глобальної ініціалізації */ }

    // ─── Кімната ──────────────────────────────────────────────────────────

    suspend fun joinRoom(roomId: String, localPeerId: String, isCreator: Boolean = false) {
        this.localPeerId = localPeerId
        this.currentRoomId = roomId
        this.isCreator = isCreator
        _peers.value = emptySet()
        _connectionState.value = ConnectionState.CONNECTING
        connect(roomId, localPeerId)
    }

    private fun connect(roomId: String, peerId: String) {
        val creatorParam = if (isCreator) "&creator=1" else ""
        val serverUrl = "${BuildConfig.SIGNALING_SERVER_URL}/room/$roomId?peerId=$peerId$creatorParam"
        val request = Request.Builder().url(serverUrl).build()

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {

            override fun onOpen(webSocket: WebSocket, response: Response) {
                Timber.d("WebSocket connected to room $roomId")
                _connectionState.value = ConnectionState.CONNECTED
                reconnectJob?.cancel()
                // Heartbeat кожні 15с — Android може вбивати idle з'єднання
                scope.launch {
                    while (_connectionState.value == ConnectionState.CONNECTED) {
                        delay(15_000L)
                        try { webSocket.send("""{"type":"ping"}""") } catch (_: Exception) {}
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch {
                    try {
                        val envelope = json.decodeFromString<WsEnvelope>(text)
                        when (envelope.type) {
                            "peer_joined" -> {
                                val pid = envelope.peerId ?: return@launch
                                if (pid != localPeerId) {  // не додаємо себе
                                    _peers.value = _peers.value + pid
                                    Timber.d("Peer joined: $pid")
                                }
                            }
                            "peer_left" -> {
                                val pid = envelope.peerId ?: return@launch
                                _peers.value = _peers.value - pid
                                Timber.d("Peer left: $pid")
                            }
                            "room_joined" -> {
                                val existingPeers = (envelope.peers ?: emptyList())
                                    .filter { it != localPeerId }
                                _peers.value = existingPeers.toSet()
                                Timber.d("Joined room, existing peers: $existingPeers")
                            }
                            "room_not_found" -> {
                                Timber.w("Room not found: ${envelope.roomId}")
                                _connectionState.value = ConnectionState.ROOM_NOT_FOUND
                                _peers.value = emptySet()
                            }
                            "message" -> {
                                val payload = envelope.payload ?: return@launch
                                val msg = json.decodeFromString<P2PMessage>(payload)
                                _messages.emit(msg)
                            }
                        }
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to parse WS message: $text")
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Timber.e(t, "WebSocket failure")
                _peers.value = emptySet()
                if (_connectionState.value != ConnectionState.ROOM_NOT_FOUND) {
                    _connectionState.value = ConnectionState.DISCONNECTED
                    scheduleReconnect()
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Timber.d("WebSocket closed: $reason code=$code")
                _peers.value = emptySet()
                // 1008 = room not found, 1000 = normal — не реконнектимось
                if (code != 1000 && code != 1008 &&
                    _connectionState.value != ConnectionState.ROOM_NOT_FOUND) {
                    _connectionState.value = ConnectionState.DISCONNECTED
                    scheduleReconnect()
                } else {
                    _connectionState.value = if (code == 1008)
                        ConnectionState.ROOM_NOT_FOUND
                    else ConnectionState.DISCONNECTED
                }
            }
        })
    }

    fun leaveRoom() {
        reconnectJob?.cancel()
        webSocket?.close(1000, "User left")
        webSocket = null
        _peers.value = emptySet()
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    // ─── Надсилання ───────────────────────────────────────────────────────

    /** Broadcast всім учасникам кімнати */
    fun broadcast(message: P2PMessage) {
        val payload = json.encodeToString(message)
        val envelope = json.encodeToString(WsEnvelope(
            type = "broadcast",
            from = localPeerId,
            payload = payload
        ))
        webSocket?.send(envelope)
    }

    /** Надіслати конкретному учаснику */
    fun sendTo(peerId: String, message: P2PMessage) {
        val payload = json.encodeToString(message)
        val envelope = json.encodeToString(WsEnvelope(
            type = "message",
            from = localPeerId,
            to = peerId,
            payload = payload
        ))
        webSocket?.send(envelope)
    }

    // ─── Reconnect ────────────────────────────────────────────────────────

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            repeat(5) { attempt ->
                val delayMs = (2000L * (attempt + 1)).coerceAtMost(10_000L)
                Timber.d("Reconnecting in ${delayMs}ms (attempt ${attempt + 1})")
                delay(delayMs)
                if (_connectionState.value == ConnectionState.DISCONNECTED) {
                    _connectionState.value = ConnectionState.CONNECTING
                    connect(currentRoomId, localPeerId) // isCreator=false on reconnect — room already exists
                    delay(3000L)
                    if (_connectionState.value == ConnectionState.CONNECTED) return@launch
                }
            }
        }
    }

    // ─── Types ────────────────────────────────────────────────────────────

    enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ROOM_NOT_FOUND }
}

@kotlinx.serialization.Serializable
data class WsEnvelope(
    val type: String,
    val from: String = "",
    val to: String? = null,
    val peerId: String? = null,
    val peers: List<String>? = null,
    val payload: String? = null,
    val roomId: String? = null
)
