package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.resources.Res
import info.piepgras.mandelbrotviewer.resources.app_name
import info.piepgras.mandelbrotviewer.resources.queue_state_queued
import info.piepgras.mandelbrotviewer.resources.queue_title
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * iOS 26's continued-processing task, as the app's Swift side provides it.
 *
 * Implemented in Swift (ContinuedExportHost.swift) and handed in at launch, because
 * Kotlin/Native links Objective-C classes strongly: a BGContinuedProcessingTask named
 * anywhere in Kotlin would stop the app launching at all on iOS 17 to 25. Swift links
 * it weakly behind `#available`. Null below iOS 26.
 */
interface ContinuedProcessingHost {
    /** Main thread, inside the tap that starts rendering. Returns at once; the outcome comes to [listener]. */
    fun begin(title: String, subtitle: String, listener: ContinuedProcessingListener)

    /** Any thread, about once a second: [completed] rises every time, and stays below [total]. */
    fun progress(completed: Long, total: Long)

    fun retitle(title: String, subtitle: String)

    /** Any thread; harmless to call twice. */
    fun end(success: Boolean)
}

interface ContinuedProcessingListener {
    /** The system started the task: the export may go on in the background. */
    fun onAttached()

    /** The system would not start it (or it is still busy with the last one); the app behaves as on iOS 17 to 25. */
    fun onRefused(reason: String)

    /** The system ended it, or the person pressed Stop on it. Any thread. */
    fun onExpired()
}

/** What the Swift side sets at launch. */
object IosHosts {
    var continuedProcessing: ContinuedProcessingHost? = null
}

/**
 * Keeps an export running in the background on iOS 26 and later.
 *
 * One task per *rendering session*: begun by the tap that starts rendering (enqueueing,
 * starting or resuming a job - [AppPlatform.exportsStarted]), kept as the queue moves
 * from job to job, ended once nothing renders. A task cannot be started from the
 * background, and an expired one is never started again by itself: after the system
 * or the person ends it, the export parks when the app is away, as on iOS 17 to 25,
 * until the next tap.
 *
 * Until the system has actually started the task (PENDING) the app is treated as having
 * none: leaving the screen parks the job, and a task that arrives while the app is away
 * lets it go again.
 *
 * The task's progress must keep moving or the system ends it as stalled, and a single
 * deep frame can take minutes. So what it reports is time: the export's working
 * milliseconds as the units done, and the queue's estimate of what is left on top of
 * them as the total - a bar that moves every second and agrees with the app's own
 * estimate, and never reaches the end before the work does. The ticker runs on the main
 * thread, which the renderer never occupies.
 */
object IosBackgroundExports {

    private enum class State { NONE, PENDING, ATTACHED }

    private val lock = ReentrantLock()
    private var state = State.NONE
    private var queue: ExportQueue? = null
    private var ticker: Job? = null
    private var title = "Mandelbrot Viewer"
    private var subtitle = "Export queue"

    /** True while a started task holds the export in the background. */
    val attached: Boolean get() = lock.withLock { state == State.ATTACHED }

    /** Loads the strings the first title needs, which a tap cannot wait for. */
    fun prepare(queue: ExportQueue) {
        lock.withLock { this.queue = queue }
        IosLifecycle.mainScope.launch {
            runCatching {
                title = getString(Res.string.app_name)
                subtitle = getString(Res.string.queue_title)
            }
        }
    }

    /** A tap has started rendering. Main thread. */
    fun begin() {
        val host = IosHosts.continuedProcessing ?: return
        val queue = lock.withLock { queue } ?: return
        val running = queue.jobs.value.any { it.state == JobState.RUNNING }
        val proceed = lock.withLock {
            if (state != State.NONE || !running) return@withLock false
            state = State.PENDING
            true
        }
        if (proceed) host.begin(title, subtitle, listener)
    }

    /**
     * An encoder cannot go on until the app is back (its spool is full, or the join needs
     * the foreground): the task would only report a stall, so it ends, and the job parks.
     */
    internal fun encoderBlocked() {
        if (!attached) return
        end()
        IosLifecycle.parkIfAway()
    }

    private val listener = object : ContinuedProcessingListener {
        override fun onAttached() {
            val attachedNow = lock.withLock {
                if (state != State.PENDING) return@withLock false
                state = State.ATTACHED
                true
            }
            if (!attachedNow) {
                IosHosts.continuedProcessing?.end(true)
                return
            }
            startTicker()
            // Started after the app had already left: the job was parked meanwhile.
            IosLifecycle.onMain { if (!IosLifecycle.foreground.value) queue?.releaseFromBackground() }
        }

        override fun onRefused(reason: String) {
            logWarning(TAG, "no background time for the export: $reason")
            lock.withLock { if (state == State.PENDING) state = State.NONE }
        }

        override fun onExpired() {
            // Any thread, and it must return at once: everything else is posted to main.
            if (!stop()) return
            IosLifecycle.onMain {
                if (IosLifecycle.foreground.value) {
                    // On screen the export simply goes on; only the system's display ends.
                    IosHosts.continuedProcessing?.end(true)
                } else {
                    lock.withLock { queue }?.holdForBackground()
                    // The open segment is sealed under time of its own before the task is
                    // given back - the app is suspended shortly after that.
                    IosLifecycle.sealAll("seal-after-expiry", wait = EXPIRY_SEAL_WAIT) {
                        IosHosts.continuedProcessing?.end(true)
                    }
                }
            }
        }
    }

    /** Ends the task now. */
    private fun end() {
        if (stop()) IosHosts.continuedProcessing?.end(true)
    }

    /** Forgets the task; true if there was one to forget. */
    private fun stop(): Boolean = lock.withLock {
        val active = state != State.NONE
        state = State.NONE
        ticker?.cancel()
        ticker = null
        active
    }

    private fun startTicker() {
        val host = IosHosts.continuedProcessing ?: return
        val queue = lock.withLock { queue } ?: return
        val job = IosLifecycle.mainScope.launch {
            val attachedAt = TimeSource.Monotonic.markNow()
            var total = 0L
            var idleTicks = 0
            var lastTitle = ""
            while (isActive) {
                val jobs = queue.jobs.value
                val running = jobs.firstOrNull { it.state == JobState.RUNNING }
                if (running == null) {
                    // One job hands over to the next through a moment with none running;
                    // only a second empty look means the work is over.
                    if (++idleTicks >= IDLE_TICKS) {
                        end()
                        if (jobs.any { it.state == JobState.QUEUED }) IosLifecycle.parkIfAway()
                        break
                    }
                    delay(TICK_MILLIS)
                    continue
                }
                idleTicks = 0
                val done = attachedAt.elapsedNow().inWholeMilliseconds + 1
                val progress = running.progress
                val left = progress?.remainingMillis
                    ?: (running.predictedMillis - running.elapsedMillis(nowMillis())).takeIf { it > 0 }
                    ?: UNKNOWN_REMAINDER
                val waiting = jobs.filter { it.state == JobState.QUEUED }.sumOf { it.predictedMillis }
                total = maxOf(total, done + left + waiting + MARGIN)
                host.progress(done, total)
                val heading = jobTitle(running) { res, args -> getString(res, *args) }
                val line = progress?.let { videoProgressLabel(it, running.predictedMillis) { res, args -> getString(res, *args) } }
                    ?: getString(Res.string.queue_state_queued)
                if (heading + line != lastTitle) {
                    host.retitle(heading, line)
                    lastTitle = heading + line
                }
                delay(TICK_MILLIS)
            }
        }
        lock.withLock { ticker = job }
    }

    private const val TAG = "BackgroundExports"
    private const val TICK_MILLIS = 1_000L
    private const val IDLE_TICKS = 2
    private val EXPIRY_SEAL_WAIT = 3.seconds

    /** What is left of a job that has no estimate yet: a guess, only so the bar is not full. */
    private const val UNKNOWN_REMAINDER = 600_000L

    /** Keeps the bar short of full until the work is really done. */
    private const val MARGIN = 5_000L
}
