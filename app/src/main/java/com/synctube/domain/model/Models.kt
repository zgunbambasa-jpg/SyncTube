package com.synctube.domain.model

import kotlinx.serialization.Serializable

// ─── Кімната ───────────────────────────────────────────────────────────────

data class Room(
    val id: String,
    val hostId: String,
    val participants: List<Participant>,
    val currentVideo: VideoInfo?,
    val videoState: VideoState,
    val playlist: List<VideoInfo>,
    val chat: List<ChatMessage>
)

data class Participant(
    val id: String,
    val name: String,
    val isHost: Boolean,
    val isReady: Boolean
)

// ─── Відео ──────────────────────────────────────────────────────────────────

data class VideoInfo(
    val id: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String,
    val durationMs: Long,
    val streamUrl: String = ""
)

// ─── Стан плеєра (синхронізується між пірами) ──────────────────────────────

@Serializable
data class VideoState(
    val videoId: String = "",
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val quality: String = "AUTO",
    val updatedAtMs: Long = 0L,
    val updatedBy: String = ""
)

enum class VideoQuality(val label: String, val itag: Int) {
    AUTO("Авто", -1),
    Q144("144p", 160),
    Q360("360p", 18),
    Q720("720p", 22),
    Q1080("1080p", 37)
}

// ─── SponsorBlock ───────────────────────────────────────────────────────────

data class SponsorSegment(
    val uuid: String,
    val category: SegmentCategory,
    val startMs: Long,
    val endMs: Long,
    val actionType: SegmentAction
)

enum class SegmentCategory(val apiName: String, val label: String, val color: Long) {
    SPONSOR("sponsor", "Спонсор", 0xFF00D400),
    INTRO("intro", "Вступ", 0xFF00FFFF),
    OUTRO("outro", "Кінцівка", 0xFF0202ED),
    SELF_PROMO("selfpromo", "Самореклама", 0xFFFFFF00),
    INTERACTION("interaction", "Взаємодія", 0xFFCC00FF),
    MUSIC_OFFTOPIC("music_offtopic", "Не музика", 0xFFFF9900),
    FILLER("filler", "Філлер", 0xFF7300FF)
}

enum class SegmentAction { SKIP, MUTE, CHAPTER }

// ─── Чат ───────────────────────────────────────────────────────────────────

data class ChatMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val timestampMs: Long,
    val videoPositionMs: Long? = null
)

// ─── Серіалізовані версії для P2P передачі ─────────────────────────────────

@Serializable
data class SerializableChatMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val timestampMs: Long,
    val videoPositionMs: Long? = null
)

fun ChatMessage.toSerializable() = SerializableChatMessage(
    id, senderId, senderName, text, timestampMs, videoPositionMs
)

fun SerializableChatMessage.toDomain() = ChatMessage(
    id, senderId, senderName, text, timestampMs, videoPositionMs
)

@Serializable
data class SerializableParticipant(
    val id: String,
    val name: String,
    val isHost: Boolean,
    val isReady: Boolean
)

fun Participant.toSerializable() = SerializableParticipant(id, name, isHost, isReady)
fun SerializableParticipant.toDomain() = Participant(id, name, isHost, isReady)

@Serializable
data class SerializableVideoInfo(
    val id: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String,
    val durationMs: Long
)

fun VideoInfo.toSerializable() = SerializableVideoInfo(id, title, channelName, thumbnailUrl, durationMs)
fun SerializableVideoInfo.toDomain() = VideoInfo(id, title, channelName, thumbnailUrl, durationMs)

// ─── P2P повідомлення ───────────────────────────────────────────────────────

@Serializable
sealed class P2PMessage {

    @Serializable
    data class SyncState(val state: VideoState) : P2PMessage()

    @Serializable
    data class Chat(val message: SerializableChatMessage) : P2PMessage()

    @Serializable
    data class Ping(val sentAtMs: Long) : P2PMessage()

    @Serializable
    data class Pong(val sentAtMs: Long, val receivedAtMs: Long) : P2PMessage()

    @Serializable
    data class ParticipantJoined(val participant: SerializableParticipant) : P2PMessage()

    @Serializable
    data class ParticipantLeft(val participantId: String) : P2PMessage()

    @Serializable
    data class PlaylistUpdated(val playlist: List<SerializableVideoInfo>) : P2PMessage()
}
