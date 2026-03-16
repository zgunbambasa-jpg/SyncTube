package com.synctube.presentation.room

data class WebPlayerState(
    val videoId: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val seekToMs: Long = 0L,
    val seekVersion: Int = 0,   // increment to trigger seek
    val isReady: Boolean = false,
    val durationMs: Long = 0L,
    val availableQualities: List<String> = emptyList(),
    val currentQuality: String = "auto",
    val playbackSpeed: Float = 1f
)
