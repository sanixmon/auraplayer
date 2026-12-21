package com.auraplayer.app.playback

import com.auraplayer.app.data.model.Track
import kotlinx.coroutines.flow.StateFlow

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class PlaybackUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val isConnected: Boolean = false,
    val playbackNotice: String? = null
)

interface PlaybackController {
    val state: StateFlow<PlaybackUiState>
    fun connect() {}
    fun playTracks(tracks: List<Track>, startIndex: Int = 0)
    fun togglePlayPause()
    fun skipToNext()
    fun skipToPrevious()
    fun seekTo(positionMs: Long)
    fun skipToQueueIndex(index: Int)
    fun toggleShuffle()
    fun cycleRepeatMode()
    fun setVolume(volume: Float) {}
    fun toggleMute() {}
    fun release() {}
}
