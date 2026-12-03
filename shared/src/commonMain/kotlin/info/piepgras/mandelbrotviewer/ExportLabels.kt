package info.piepgras.mandelbrotviewer

import androidx.compose.runtime.Composable
import info.piepgras.mandelbrotviewer.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * The progress of a video export as one line, for the screen and the notification
 * alike.
 *
 * Written once, with the strings supplied by the caller: the screen passes
 * stringResource (the *Text composables below), the Android notification its own
 * resources (VideoExportService), because a service has no composition to read
 * Compose resources from and its first notification cannot wait for a suspend call.
 * The functions are inline so that either kind of lookup can be called from the
 * lambda.
 *
 * Three pieces, in the order they answer the questions a person actually asks: what
 * is it doing, how long has it been doing it, and how much longer. The middle one is
 * a measurement and is exact; the last is a prediction and is rounded, and says
 * "about" so as not to pretend otherwise.
 */
inline fun videoProgressLabel(
    progress: VideoProgress,
    predictedMillis: Long = 0L,
    string: (StringResource, Array<out Any>) -> String,
): String {
    val parts = buildList {
        add(
            when (val phase = progress.phase) {
                is ExportPhase.ReferenceOrbit -> string(
                    Res.string.animation_preparing_percent,
                    arrayOf((phase.fraction * 100).roundToInt().coerceIn(0, 100)),
                )

                ExportPhase.Frames -> string(
                    Res.string.animation_rendering,
                    arrayOf(progress.framesDone, progress.frameCount),
                )
            }
        )
        if (progress.elapsedMillis > 0L) add(Durations.clock(progress.elapsedMillis))
        // The measured estimate as soon as there is one; until then, what was promised
        // before the job started, less what it has already spent. Both are the current
        // best answer to the same question, so both are phrased as one.
        val remaining = progress.remainingMillis
            ?: (predictedMillis - progress.elapsedMillis).takeIf { predictedMillis > 0L && it > 0L }
        remaining?.let { add(timeLeftLabel(it, string)) }
    }
    return parts.joinToString(" · ")
}

inline fun timeLeftLabel(millis: Long, string: (StringResource, Array<out Any>) -> String): String =
    when (val left = TimeLeft.of(millis)) {
        TimeLeft.UnderAMinute -> string(Res.string.time_left_under_minute, emptyArray())
        is TimeLeft.Minutes -> string(Res.string.time_left_minutes, arrayOf(left.minutes))
        is TimeLeft.Hours -> string(Res.string.time_left_hours, arrayOf(left.hours, left.minutes))
    }

/**
 * What an export is predicted to take, before it has started.
 *
 * Deliberately the same wording as the running estimate — "about 40 min" — because it
 * is the same claim, made from the same model, and it is the number a finished job is
 * later held to.
 */
inline fun predictedLabel(millis: Long, string: (StringResource, Array<out Any>) -> String): String =
    string(Res.string.animation_estimate, arrayOf(timeLeftLabelBare(millis, string)))

inline fun timeLeftLabelBare(millis: Long, string: (StringResource, Array<out Any>) -> String): String =
    when (val left = TimeLeft.of(millis)) {
        TimeLeft.UnderAMinute -> string(Res.string.time_bare_under_minute, emptyArray())
        is TimeLeft.Minutes -> string(Res.string.time_bare_minutes, arrayOf(left.minutes))
        is TimeLeft.Hours -> string(Res.string.time_bare_hours, arrayOf(left.hours, left.minutes))
    }

/**
 * How a finished export compared with what it was billed at.
 *
 * Kept and shown because an estimator nobody checks drifts, and because a person who
 * waited two hours for something promised in forty minutes is owed the comparison
 * rather than left to work it out.
 */
inline fun accuracyLabel(accuracy: EstimateAccuracy, string: (StringResource, Array<out Any>) -> String): String {
    val took = Durations.clock(accuracy.actualMillis)
    val percent = kotlin.math.abs(accuracy.percent)
    return when {
        accuracy.isClose -> string(Res.string.animation_accuracy_close, arrayOf(took))
        accuracy.overran -> string(Res.string.animation_accuracy_over, arrayOf<Any>(took, percent))
        else -> string(Res.string.animation_accuracy_under, arrayOf<Any>(took, percent))
    }
}

/** What a job is, in three words: "Zoom animation, 1920 x 1080" or "Picture, 4K". */
inline fun jobTitle(job: ExportJob, string: (StringResource, Array<out Any>) -> String): String {
    val spec = job.spec
    val name = when (spec) {
        is JobSpec.Video -> string(Res.string.job_kind_video, emptyArray())
        is JobSpec.Image -> string(Res.string.job_kind_image, emptyArray())
    }
    val size = if (spec.resolution.isScreen) {
        string(Res.string.export_size_screen, emptyArray())
    } else {
        string(Res.string.export_dimensions, arrayOf(spec.resolution.width, spec.resolution.height))
    }
    return "$name · $size"
}

// The same lines read through Compose resources, for the screens.

@Composable
fun videoProgressText(progress: VideoProgress, predictedMillis: Long = 0L): String =
    videoProgressLabel(progress, predictedMillis) { res, args -> stringResource(res, *args) }

@Composable
fun predictedText(millis: Long): String = predictedLabel(millis) { res, args -> stringResource(res, *args) }

@Composable
fun accuracyText(accuracy: EstimateAccuracy): String = accuracyLabel(accuracy) { res, args -> stringResource(res, *args) }

@Composable
fun jobTitleText(job: ExportJob): String = jobTitle(job) { res, args -> stringResource(res, *args) }
