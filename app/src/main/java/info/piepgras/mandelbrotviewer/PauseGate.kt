package info.piepgras.mandelbrotviewer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * A place a render can be held between frames.
 *
 * Pausing has to happen at a frame boundary and nowhere else. The encoder and the
 * muxer stay open across it — an MP4's index is written when the muxer stops, so
 * abandoning them mid-file would leave nothing playable — and a frame half fed to an
 * encoder is not a state anything can be resumed from.
 *
 * It follows that a paused export is still holding a codec, a muxer, a part-written
 * file and the foreground service that keeps the process alive. That is the price of
 * being able to resume at all, and the notification says so rather than leaving the
 * user to discover it from the battery screen.
 */
class PauseGate {

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    val isPaused: Boolean get() = _paused.value

    fun pause() {
        _paused.value = true
    }

    fun resume() {
        _paused.value = false
    }

    /** Returns at once unless paused, and otherwise when someone resumes. */
    suspend fun await() {
        if (!_paused.value) return
        _paused.first { !it }
    }
}
