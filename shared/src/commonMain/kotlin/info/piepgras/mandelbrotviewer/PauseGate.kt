package info.piepgras.mandelbrotviewer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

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

    private val _generation = MutableStateFlow(0L)

    /**
     * How many times the gate has been closed. A frame that sees this change between its
     * start and its end was held up by a pause, even if the gate is open again by then -
     * which is how the iPhone's frames look after the app was away (the gate is reopened
     * the moment it comes back, while the frame that was frozen finishes).
     */
    val generation: Long get() = _generation.value

    fun pause() {
        _generation.update { it + 1 }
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
