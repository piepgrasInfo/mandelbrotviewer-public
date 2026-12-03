package info.piepgras.mandelbrotviewer

/** Which part of an export is running. */
sealed interface ExportPhase {
    /**
     * The one shared reference orbit, and how far through it is.
     *
     * A phase of its own because at depth it is not a moment but a large fraction of
     * the whole job — tens of thousands of `BigDecimal` iterations at a hundred-odd
     * digits — and it used to report nothing at all while it ran.
     */
    data class ReferenceOrbit(val fraction: Float) : ExportPhase

    /** Drawing and encoding the frames. */
    data object Frames : ExportPhase
}

/** Where a video export has got to, for a progress bar that can say something useful. */
class VideoProgress(
    val phase: ExportPhase,
    val framesDone: Int,
    val frameCount: Int,
    /** The whole job so far, the reference orbit included. */
    val elapsedMillis: Long = 0L,
    /** What the estimator makes of the rest, or null before it has anything to go on. */
    val remainingMillis: Long? = null,
    /**
     * Share of the export's *time* that is behind it — not of its frames.
     *
     * Counting frames leaves the bar at zero for as long as the reference orbit takes,
     * which at a hundred decades is minutes of watching nothing move. See
     * [ExportEstimator.fractionDone].
     */
    val fraction: Float = 0f,
) {
    val preparing: Boolean get() = phase is ExportPhase.ReferenceOrbit

    companion object {
        /** The report an export makes before it has done anything at all. */
        fun starting(frameCount: Int) =
            VideoProgress(ExportPhase.ReferenceOrbit(0f), 0, frameCount)
    }
}

/** How long is left, in the coarse steps a person reads: under a minute, minutes, hours and minutes. */
sealed interface TimeLeft {
    data object UnderAMinute : TimeLeft
    data class Minutes(val minutes: Int) : TimeLeft
    data class Hours(val hours: Int, val minutes: Int) : TimeLeft

    companion object {
        fun of(millis: Long): TimeLeft {
            if (millis < 60_000L) return UnderAMinute
            // Rounded up: "about 3 min" for 2:01 is a promise that can be kept.
            val minutes = ((millis + 59_999L) / 60_000L).toInt()
            return if (minutes < 60) Minutes(minutes) else Hours(minutes / 60, minutes % 60)
        }
    }
}
