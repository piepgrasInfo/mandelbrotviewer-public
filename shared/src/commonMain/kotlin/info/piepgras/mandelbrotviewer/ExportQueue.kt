package info.piepgras.mandelbrotviewer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/** What renders a job. Injected so the queue can be exercised without a device. */
fun interface JobRunner {
    /** Renders [job] and returns the absolute path of the finished file. */
    suspend fun run(job: ExportJob, pause: PauseGate, onProgress: (VideoProgress) -> Unit): String
}

/** Where the "hold the queue" decision is kept between runs. */
interface HoldStore {
    var held: Boolean

    class InMemory(override var held: Boolean = false) : HoldStore
}

/** Where the queue is written down between runs. */
interface JobStore {
    fun load(): List<ExportJob>
    fun save(jobs: List<ExportJob>)
}

/** A queue that remembers nothing, for tests and for a device with no storage. */
class InMemoryJobStore(private var jobs: List<ExportJob> = emptyList()) : JobStore {
    override fun load(): List<ExportJob> = jobs
    override fun save(jobs: List<ExportJob>) {
        this.jobs = jobs
    }
}

/**
 * The exports waiting, running and finished, in the order they will be done.
 *
 * **One at a time, on purpose.** A single frame already spreads across every core; two
 * jobs at once would halve each, double the peak memory and finish the first one later
 * than running them in turn. The queue is about not losing work and not having to
 * watch it, not about parallelism there is none of.
 *
 * **But which one is the user's choice.** Any waiting job can be started now, and
 * doing so parks whatever was running at its next frame boundary rather than
 * cancelling it. A parked render keeps its encoder and its part-written file open —
 * that is what makes it resumable — and parking is never refused: the encoder a
 * parked video holds was already held while that job was running, so pausing it
 * costs no new resource. The bill for that freedom arrives at the next *start*:
 * starting a render while others are parked asks the device for another encoder,
 * and a device that will not hand one out fails that job visibly and the queue
 * moves on, rather than pretending the pause was the problem.
 *
 * **The list order is the priority.** The job being rendered is kept at the top of
 * the list; when it finishes or is set aside, the first waiting job below it is
 * started and takes the top in its turn. Reordering is drag-and-drop over the
 * whole queue — running and parked jobs included — and dragging the running job
 * below a waiting one sets it aside and starts that one, because the list says
 * what should be running.
 *
 * Process-scoped, like the single export it replaces, and for the same reason: Android
 * kills a cached process that is still using a quarter of a core five minutes after it
 * left the screen, and a killed process runs no `finally`. [VideoExportService] holds
 * the notification that exempts it for as long as anything here is running *or
 * paused* — a paused job is holding an open encoder, and losing the process loses the
 * part-written file.
 */
class ExportQueue(
    private val store: JobStore = InMemoryJobStore(),
    private val scope: CoroutineScope,
    private val runner: JobRunner,
    private val now: () -> Long = ::nowMillis,
    /**
     * Whether the queue starts held, and where that decision is kept.
     *
     * Persisted, because Android kills this process routinely: a hold that evaporated
     * with the process would let the whole queue run the moment the user reopened the
     * app, which is the opposite of what they asked for and exactly the case a hold
     * is for.
     */
    private val holdStore: HoldStore = HoldStore.InMemory(),
) {
    private val _jobs = MutableStateFlow(store.load().restored())
    val jobs: StateFlow<List<ExportJob>> = _jobs.asStateFlow()

    private val _queuePaused = MutableStateFlow(holdStore.held)
    val queuePaused: StateFlow<Boolean> = _queuePaused.asStateFlow()

    /**
     * The launched jobs, running and parked, by id.
     *
     * A parked job is a live coroutine suspended at a frame boundary inside the
     * exporter, still holding whatever it had open — which is precisely why it can be
     * resumed rather than restarted.
     */
    private class InFlight(val job: Job, val gate: PauseGate, val token: Any)

    private val lock = ReentrantLock()
    private val inFlight = mutableMapOf<String, InFlight>()

    /** The one job actually rendering, as against the ones parked. */
    private var runningId: String? = null

    /** Set while the app is away and may not work; see [holdForBackground]. Never persisted. */
    private var backgroundHold = false

    /** The job [holdForBackground] parked, to be resumed when the app comes back. */
    private var parkedForBackground: String? = null

    init {
        // Whatever was still waiting when the process died is waiting still.
        pump()
    }

    val active: ExportJob? get() = _jobs.value.firstOrNull { it.isActive }

    /** True while anything is running or paused, which is when the process must be kept alive. */
    val isBusy: Boolean get() = active != null

    // ---- changing the queue ---------------------------------------------------

    fun enqueue(spec: JobSpec, predictedMillis: Long): ExportJob {
        val job = ExportJob(
            id = randomId(),
            spec = spec,
            enqueuedAt = now(),
            predictedMillis = predictedMillis,
        )
        update { it + job }
        pump()
        return job
    }

    /** Puts a finished, failed or interrupted job back at the end of the queue. */
    fun retry(id: String) {
        update { jobs ->
            jobs.map {
                if (it.id == id && !it.isActive) {
                    it.copy(
                        state = JobState.QUEUED,
                        runningMillis = 0L,
                        startedAt = null,
                        totalMillis = null,
                        failure = null,
                        resultPath = null,
                        progress = null,
                    )
                } else {
                    it
                }
            }
        }
        pump()
    }

    /** Stops a job, whether it is running, parked or merely waiting. */
    fun cancel(id: String) {
        lock.withLock { stop(id) }
        update { jobs ->
            jobs.map {
                if (it.id == id && !it.isFinished) {
                    it.stoppingClock(now()).copy(state = JobState.CANCELLED, progress = null)
                } else {
                    it
                }
            }
        }
        pump()
    }

    /** Takes a job off the list entirely. A running or parked one is stopped first. */
    fun remove(id: String) {
        lock.withLock { stop(id) }
        update { jobs -> jobs.filterNot { it.id == id } }
        pump()
    }

    fun clearFinished() {
        update { jobs -> jobs.filterNot { it.isFinished } }
    }

    /**
     * Moves a job to [targetId]'s place in the queue — drag-and-drop, running and
     * parked jobs included, because the list order *is* the priority.
     *
     * Finished jobs are records rather than queue entries, so one cannot be dragged
     * itself, though anything may be dropped above or below them. Nothing is
     * started or parked by the move itself: a drag is a long transaction of these,
     * and the list settles once, in [settle], when the finger lifts.
     */
    fun reorder(id: String, targetId: String) {
        if (id == targetId) return
        update { jobs ->
            val from = jobs.indexOfFirst { it.id == id }
            val to = jobs.indexOfFirst { it.id == targetId }
            if (from < 0 || to < 0) return@update jobs
            if (jobs[from].isFinished) return@update jobs
            // Move to the target's slot: dropping below the target from above puts
            // the moved job after it, dropping above it from below puts it before.
            jobs.toMutableList().apply { add(to, removeAt(from)) }
        }
    }

    /**
     * Makes the list order true: whatever waiting job now sits above the one being
     * rendered takes over, and the displaced runner is parked — not cancelled — at
     * its frame boundary, exactly as a pause would leave it.
     */
    fun settle() {
        lock.withLock {
            if (_queuePaused.value) return
            val running = runningId ?: return
            val jobs = _jobs.value
            val firstWaiting = jobs.indexOfFirst { it.state == JobState.QUEUED }.let {
                if (it < 0) null else jobs[it]
            }
            if (firstWaiting == null) return
            if (jobs.indexOfFirst { it.id == running } < jobs.indexOfFirst { it.id == firstWaiting.id }) return
            parkRunner()
        }
        // Outside the lock: pump() takes the lock itself and launches, and the
        // waiting job the new order puts first is the one it starts.
        pump()
    }

    // ---- choosing what runs ---------------------------------------------------

    /**
     * Holds a running job at its next frame boundary, and lets the queue carry on
     * with the next one.
     *
     * Never refused while the job is the one running: the encoder a parked video
     * holds was already held while it ran, so parking adds no resource. What the
     * queue asks the device for at the *next* start is the device's to refuse, and
     * it fails visibly then rather than here.
     *
     * @return false when this job is not the one running.
     */
    fun pause(id: String): Boolean {
        val parked = lock.withLock {
            if (runningId != id) return false
            val gate = inFlight[id]?.gate ?: return false
            gate.pause()
            runningId = null
            true
        }
        if (parked) {
            update { jobs ->
                jobs.map {
                    if (it.id == id) it.stoppingClock(now()).copy(state = JobState.PAUSED) else it
                }
            }
            // Pausing this one is not a reason to stop working: the next waiting job
            // starts, which is the whole point of being able to park one.
            pump()
        }
        return parked
    }

    /**
     * Makes this job the one being rendered, now.
     *
     * Resumes it if it was parked, starts it if it was waiting, and parks whatever was
     * running either way. This is what lets a four-hour zoom be set aside for a
     * picture that is wanted immediately, without losing the zoom's progress.
     *
     * @return false when the job cannot be started — it is finished, or it was
     *   interrupted and needs restarting rather than resuming.
     */
    fun start(id: String): Boolean {
        val started = lock.withLock {
            val job = _jobs.value.firstOrNull { it.id == id } ?: return false
            when (job.state) {
                JobState.RUNNING -> return true
                JobState.PAUSED -> {
                    // Whatever is rendering now makes way, parked rather than cancelled.
                    parkRunner()
                    inFlight[id]?.gate?.resume() ?: return false
                    runningId = id
                    true
                }

                JobState.QUEUED -> {
                    parkRunner()
                    launch(job)
                    // launch has already written the running state and pinned the job.
                    false
                }

                else -> return false
            }
        }
        if (started) {
            update { jobs ->
                jobs.map { if (it.id == id) it.copy(state = JobState.RUNNING, startedAt = now()) else it }
            }
            pinToTop(id)
        }
        return true
    }

    /** Whether [pause] would work for this job, so the screen can say why not. */
    fun canPause(id: String): Boolean = lock.withLock { runningId == id }

    /** Whether [start] would be refused for this job. */
    fun canStart(id: String): Boolean = lock.withLock {
        when (_jobs.value.firstOrNull { it.id == id }?.state) {
            JobState.RUNNING, JobState.PAUSED, JobState.QUEUED -> true
            else -> false
        }
    }

    /** Stops the queue starting anything new. Whatever is running carries on. */
    fun pauseQueue() {
        _queuePaused.value = true
        holdStore.held = true
    }

    fun resumeQueue() {
        _queuePaused.value = false
        holdStore.held = false
        pump()
    }

    /**
     * The app is leaving the screen without permission to go on working: parks the job
     * being rendered at its next frame boundary and starts nothing until
     * [releaseFromBackground].
     *
     * The iPhone's, before iOS 26: a process that has left the screen is suspended
     * within seconds, and a frame frozen halfway is a frame nobody can time. Parked, the
     * job's clock stops when the user leaves rather than counting the time they were
     * away as work, and it picks up where it was when they come back.
     *
     * Not [pauseQueue]: that is the user's decision and is kept across runs, and this
     * is the platform's and lasts exactly as long as the absence. A job the user had
     * parked themselves stays parked either way.
     */
    fun holdForBackground() {
        lock.withLock {
            if (backgroundHold) return
            backgroundHold = true
            val current = runningId ?: return
            parkRunner()
            parkedForBackground = current
        }
    }

    /** The app is back: resumes the job [holdForBackground] parked, or starts the next one. */
    fun releaseFromBackground() {
        val parked = lock.withLock {
            if (!backgroundHold) return
            backgroundHold = false
            val id = parkedForBackground
            parkedForBackground = null
            // Decided from the queue's own bookkeeping, not from the published list: the
            // job must still be in flight, parked, and not the one rendering.
            id?.takeIf { runningId != it && inFlight[it]?.gate?.isPaused == true }
        }
        // Resumed even under a queue hold: that hold stops new starts, and this job was
        // already running when the user left.
        if (parked != null) start(parked) else pump()
    }

    /** Whether [holdForBackground] is in force. */
    val isHeldForBackground: Boolean get() = lock.withLock { backgroundHold }

    // ---- running --------------------------------------------------------------

    /** Starts the next waiting job if nothing is running and the queue is not held. */
    private fun pump() {
        lock.withLock {
            if (runningId != null) return
            if (_queuePaused.value) return
            if (backgroundHold) return
            val next = _jobs.value.firstOrNull { it.state == JobState.QUEUED } ?: return
            launch(next)
        }
    }

    /** Launches a job, marks it running and puts it at the top of the list. Call under [lock]. */
    private fun launch(next: ExportJob) {
        val gate = PauseGate()
        val token = Any()
        runningId = next.id
        update { jobs ->
            // Pinned to the top in the same write: the list order is the priority,
            // and the one rendering outranks everything.
            val running = jobs.map {
                if (it.id == next.id) it.copy(state = JobState.RUNNING, startedAt = now()) else it
            }
            val index = running.indexOfFirst { it.id == next.id }
            if (index <= 0) running else running.toMutableList().apply { add(0, removeAt(index)) }
        }
        // Lazy for the same reason the single export was: on an eager dispatcher
        // the body can finish before the map has been written, and then the
        // completion handler finds no run of its own and drops the result.
        val started = scope.launch(start = CoroutineStart.LAZY) {
            val outcome = runCatching { runner.run(next, gate) { report(next.id, it) } }
            finish(next.id, token, outcome)
        }
        inFlight[next.id] = InFlight(started, gate, token)
        started.start()
    }

    /** Cancels and forgets a run, running or parked. Call under [lock]. */
    private fun stop(id: String) {
        val run = inFlight.remove(id) ?: return
        if (runningId == id) runningId = null
        // Resumed first: a coroutine suspended at the gate would otherwise sit there
        // until something woke it, and cancellation is only noticed when it does.
        run.gate.resume()
        run.job.cancel()
    }

    /**
     * Parks the running job so another can take its place. Call under [lock].
     *
     * Never refused: a parked render keeps what it already had open, and the
     * constraint that used to live here — at most one parked video — guarded a
     * resource the *next start* asks for, not this one. That guard moved to where
     * it belongs: a start that cannot get an encoder fails visibly and the queue
     * carries on.
     */
    private fun parkRunner() {
        val current = runningId ?: return
        val gate = inFlight[current]?.gate ?: return
        gate.pause()
        runningId = null
        update { jobs ->
            jobs.map {
                if (it.id == current) it.stoppingClock(now()).copy(state = JobState.PAUSED) else it
            }
        }
    }

    /**
     * The job being rendered goes to the top of the list: the list order is the
     * priority, and nothing outranks the one doing the work.
     */
    private fun pinToTop(id: String) {
        update { jobs ->
            val index = jobs.indexOfFirst { it.id == id }
            if (index <= 0) jobs else jobs.toMutableList().apply { add(0, removeAt(index)) }
        }
    }

    private fun report(id: String, progress: VideoProgress) {
        update { jobs ->
            jobs.map { if (it.id == id && it.isActive) it.copy(progress = progress) else it }
        }
    }

    private fun finish(id: String, token: Any, outcome: Result<String>) {
        lock.withLock {
            // Compared by token, not by id: a retried job is launched again under the
            // same id, and the old run's result is not the new run's to record.
            if (inFlight[id]?.token !== token) return
            inFlight.remove(id)
            if (runningId == id) runningId = null
        }
        val finishedAt = now()
        update { jobs ->
            jobs.map { job ->
                if (job.id != id) return@map job
                val stopped = job.stoppingClock(finishedAt).copy(progress = null)
                outcome.fold(
                    onSuccess = {
                        stopped.copy(
                            state = JobState.DONE,
                            resultPath = it,
                            totalMillis = stopped.runningMillis,
                        )
                    },
                    onFailure = { cause ->
                        when {
                            // Cancel and remove have already written the state they meant.
                            cause is CancellationException || cause is ExportCancelledException ->
                                if (job.state == JobState.CANCELLED) job else stopped.copy(state = JobState.CANCELLED)

                            else -> stopped.copy(
                                state = JobState.FAILED,
                                failure = cause.message ?: cause::class.simpleName ?: "error",
                            )
                        }
                    },
                )
            }
        }
        pump()
    }

    private fun update(change: (List<ExportJob>) -> List<ExportJob>) {
        // Compare-and-set: a progress report from the render thread and a park from the
        // screen can land together, and a plain read-modify-write lets one erase the other.
        val updated = _jobs.updateAndGet(change)
        // Progress reports arrive many times a second and are never persisted, so
        // saving on every change would be writing the same file over and over.
        store.save(updated.map { it.copy(progress = null) })
    }

    private companion object {
        /**
         * A job that was running when the process died cannot be picked up where it
         * stopped: the encoder's state was in memory and the partial file went with
         * it. It comes back as something the user can restart, not as a silent rerun.
         */
        fun List<ExportJob>.restored(): List<ExportJob> = map {
            if (it.isActive) {
                it.copy(state = JobState.INTERRUPTED, startedAt = null, progress = null)
            } else {
                it
            }
        }
    }
}
