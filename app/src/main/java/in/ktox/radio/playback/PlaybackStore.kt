package `in`.ktox.radio.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Live playback status published by PlaybackService for the UI (same process). */
data class PlaybackUiState(
    val stationId: String? = null,
    val stationName: String? = null,
    val modeLabel: String? = null,
    val status: String = "Stopped",
    val title: String? = null,
    val codec: String? = null,
    val sampleRateHz: Int? = null,
    val bitrateBps: Int? = null,
    val channels: Int? = null,
    val isPlaying: Boolean = false,
    val active: Boolean = false,
    val reconnecting: Boolean = false,
    val url: String? = null,
)

object PlaybackStore {
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state

    fun update(transform: (PlaybackUiState) -> PlaybackUiState) {
        _state.value = transform(_state.value)
    }

    fun reset() {
        _state.value = PlaybackUiState()
    }
}
