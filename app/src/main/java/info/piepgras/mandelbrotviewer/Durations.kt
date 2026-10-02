package info.piepgras.mandelbrotviewer

import java.util.Locale

/**
 * Durations written as a clock: `0:42`, `12:05`, `1:25:30`.
 *
 * For elapsed time, which is a measurement and should be exact, as against
 * [TimeLeft], which is a prediction and is deliberately rounded into coarse steps so
 * that it does not claim a precision it has not got. A running timer that ticks
 * every second also has to be the same width from one second to the next, or the
 * line it sits on jitters.
 *
 * Not translated: a colon-separated clock reads the same in every language this app
 * ships in, and an hours-and-minutes phrase would not.
 */
object Durations {

    fun clock(millis: Long): String {
        val total = (millis / 1_000L).coerceAtLeast(0L)
        val hours = total / 3_600L
        val minutes = (total % 3_600L) / 60L
        val seconds = total % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }
}
