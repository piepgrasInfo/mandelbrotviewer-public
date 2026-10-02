package info.piepgras.mandelbrotviewer

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Where a job is in its life. */
@Serializable
enum class JobState {
    QUEUED,
    RUNNING,
    PAUSED,
    DONE,
    FAILED,
    CANCELLED,

    /**
     * Was running when the process died.
     *
     * Its partial file is gone — an encoder's state cannot be written down — so the
     * work has to start again. It is not restarted automatically: silently repeating
     * an hour of rendering that nobody asked for twice is worse than waiting to be
     * told.
     */
    INTERRUPTED,
}

/**
 * One export, and this device's bookkeeping about it.
 *
 * The render itself is [spec] — a description complete enough to be rendered from
 * nothing but itself, which is what lets a job that has sat in the queue for an hour
 * draw the picture it describes rather than the one on screen. Everything else here
 * is local: its turn in the queue, how long it has run, what became of it.
 */
@Serializable
data class ExportJob(
    val id: String,
    val spec: JobSpec,
    val enqueuedAt: Long,
    val state: JobState = JobState.QUEUED,
    /** What it was billed at when it was queued. */
    val predictedMillis: Long = 0L,
    /** Time spent actually running, paused stretches excluded. */
    val runningMillis: Long = 0L,
    /** When the current running stretch began, or null when it is not running. */
    val startedAt: Long? = null,
    /** How long it took in the end, once it is done. */
    val totalMillis: Long? = null,
    val resultPath: String? = null,
    val failure: String? = null,

    /**
     * Not written down: a progress report describes a render that is happening now,
     * and after a restart there is no such render.
     */
    @Transient
    val progress: VideoProgress? = null,
) {
    val isFinished: Boolean
        get() = state == JobState.DONE || state == JobState.FAILED || state == JobState.CANCELLED

    val isActive: Boolean
        get() = state == JobState.RUNNING || state == JobState.PAUSED

    /** Can be started, now or when its turn comes. */
    val isPending: Boolean
        get() = state == JobState.QUEUED || state == JobState.INTERRUPTED

    /**
     * How long this job has run, at [now].
     *
     * The accumulated total plus whatever the current stretch has added, so a job
     * paused for an hour does not claim to have been working for it.
     */
    fun elapsedMillis(now: Long = System.currentTimeMillis()): Long {
        val running = if (state == JobState.RUNNING && startedAt != null) {
            (now - startedAt).coerceAtLeast(0L)
        } else {
            0L
        }
        return runningMillis + running
    }

    /** How the prediction turned out, once there is something to compare it with. */
    val accuracy: EstimateAccuracy?
        get() {
            val actual = totalMillis ?: return null
            if (predictedMillis <= 0L || state != JobState.DONE) return null
            return EstimateAccuracy(predictedMillis, actual)
        }

    /** Folds the current running stretch into the accumulated total and stops the clock. */
    fun stoppingClock(now: Long = System.currentTimeMillis()): ExportJob =
        copy(runningMillis = elapsedMillis(now), startedAt = null)
}
