package info.piepgras.mandelbrotviewer

import android.content.Context
import kotlin.math.roundToInt

/**
 * The progress of a video export as one line, for the screen and the notification
 * alike.
 *
 * Plain Context functions rather than composables, because the notification needs the
 * same line as the screen and a service has no composition to read it from.
 *
 * Three pieces, in the order they answer the questions a person actually asks: what
 * is it doing, how long has it been doing it, and how much longer. The middle one is
 * a measurement and is exact; the last is a prediction and is rounded, and says
 * "about" so as not to pretend otherwise.
 */
fun Context.videoProgressLabel(progress: VideoProgress, predictedMillis: Long = 0L): String {
    val parts = buildList {
        add(
            when (val phase = progress.phase) {
                is ExportPhase.ReferenceOrbit -> getString(
                    R.string.animation_preparing_percent,
                    (phase.fraction * 100).roundToInt().coerceIn(0, 100),
                )

                ExportPhase.Frames -> getString(
                    R.string.animation_rendering,
                    progress.framesDone,
                    progress.frameCount,
                )
            }
        )
        if (progress.elapsedMillis > 0L) add(Durations.clock(progress.elapsedMillis))
        // The measured estimate as soon as there is one; until then, what was promised
        // before the job started, less what it has already spent. Both are the current
        // best answer to the same question, so both are phrased as one.
        val remaining = progress.remainingMillis
            ?: (predictedMillis - progress.elapsedMillis).takeIf { predictedMillis > 0L && it > 0L }
        remaining?.let { add(timeLeftLabel(it)) }
    }
    return parts.joinToString(" · ")
}

fun Context.timeLeftLabel(millis: Long): String = when (val left = TimeLeft.of(millis)) {
    TimeLeft.UnderAMinute -> getString(R.string.time_left_under_minute)
    is TimeLeft.Minutes -> getString(R.string.time_left_minutes, left.minutes)
    is TimeLeft.Hours -> getString(R.string.time_left_hours, left.hours, left.minutes)
}

/**
 * What an export is predicted to take, before it has started.
 *
 * Deliberately the same wording as the running estimate — "about 40 min" — because it
 * is the same claim, made from the same model, and it is the number a finished job is
 * later held to.
 */
fun Context.predictedLabel(millis: Long): String =
    getString(R.string.animation_estimate, timeLeftLabelBare(millis))

private fun Context.timeLeftLabelBare(millis: Long): String = when (val left = TimeLeft.of(millis)) {
    TimeLeft.UnderAMinute -> getString(R.string.time_bare_under_minute)
    is TimeLeft.Minutes -> getString(R.string.time_bare_minutes, left.minutes)
    is TimeLeft.Hours -> getString(R.string.time_bare_hours, left.hours, left.minutes)
}

/**
 * How a finished export compared with what it was billed at.
 *
 * Kept and shown because an estimator nobody checks drifts, and because a person who
 * waited two hours for something promised in forty minutes is owed the comparison
 * rather than left to work it out.
 */
fun Context.accuracyLabel(accuracy: EstimateAccuracy): String {
    val took = Durations.clock(accuracy.actualMillis)
    val percent = kotlin.math.abs(accuracy.percent)
    return when {
        accuracy.isClose -> getString(R.string.animation_accuracy_close, took)
        accuracy.overran -> getString(R.string.animation_accuracy_over, took, percent)
        else -> getString(R.string.animation_accuracy_under, took, percent)
    }
}

/** What a job is, in three words: "Zoom animation, 1920 x 1080" or "Picture, 4K". */
fun Context.jobTitle(job: ExportJob): String {
    val spec = job.spec
    val name = when (spec) {
        is JobSpec.Video -> getString(R.string.job_kind_video)
        is JobSpec.Image -> getString(R.string.job_kind_image)
    }
    val size = if (spec.resolution.isScreen) {
        getString(R.string.export_size_screen)
    } else {
        getString(R.string.export_dimensions, spec.resolution.width, spec.resolution.height)
    }
    return "$name · $size"
}
