package info.piepgras.mandelbrotviewer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExportQueueTest {

    /** Where a finished render says it wrote its file; only ever a path string here. */
    private val filePath = "/tmp/mandelbrot-test.mp4"

    private fun spec(span: Double = 1.0) = JobSpec.Image(
        viewport = ViewportSpec("-0.5", "0", span),
        resolution = ExportResolution.HD,
    )

    private fun video() = JobSpec.Video(
        start = ViewportSpec("-0.5", "0", 3.0),
        end = ViewportSpec("-0.5", "0", 0.001),
    )

    /** A clock the test moves by hand, so elapsed time is not a race with the wall. */
    private class Clock(var millis: Long = 1_000L) : () -> Long {
        override fun invoke(): Long = millis
    }

    private fun TestScope.queue(
        store: JobStore = InMemoryJobStore(),
        clock: Clock = Clock(),
        hold: HoldStore = HoldStore.InMemory(),
        runner: JobRunner = JobRunner { _, _, _ -> filePath },
    ) = ExportQueue(store, backgroundScope, runner, clock, hold)

    @Test
    fun `jobs run in the order they were queued - one at a time`() = runTest {
        val startedIds = mutableListOf<String>()
        val queue = queue(runner = JobRunner { job, _, _ ->
            startedIds += job.id
            filePath
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        runCurrent()

        assertEquals(listOf(first.id, second.id), startedIds)
        assertTrue(queue.jobs.value.all { it.state == JobState.DONE })
    }

    @Test
    fun `only one job runs at a time`() = runTest {
        var concurrent = 0
        var peak = 0
        val queue = queue(runner = JobRunner { _, _, _ ->
            concurrent++
            peak = maxOf(peak, concurrent)
            try {
                awaitCancellation()
            } finally {
                concurrent--
            }
        })
        repeat(3) { queue.enqueue(spec(), 0L) }
        runCurrent()

        // A render already uses every core; a second at the same time would only halve
        // the first and double the memory.
        assertEquals(1, peak)
        assertEquals(1, queue.jobs.value.count { it.state == JobState.RUNNING })
        assertEquals(2, queue.jobs.value.count { it.state == JobState.QUEUED })
    }

    @Test
    fun `a finished job records where it went and what it cost`() = runTest {
        val clock = Clock()
        val queue = queue(clock = clock, runner = JobRunner { _, _, _ ->
            clock.millis += 5_000
            filePath
        })
        queue.enqueue(spec(), predictedMillis = 4_000L)
        runCurrent()

        val job = queue.jobs.value.single()
        assertEquals(JobState.DONE, job.state)
        assertEquals(filePath, job.resultPath)
        assertEquals(5_000L, job.totalMillis)
        // And the prediction it was billed at is scored against that.
        assertEquals(25, assertNotNull(job.accuracy).percent)
    }

    @Test
    fun `a failing job says why and does not block the next one`() = runTest {
        var first = true
        val queue = queue(runner = JobRunner { _, _, _ ->
            if (first) {
                first = false
                error("no encoder for 1920x1080")
            }
            filePath
        })
        val failed = queue.enqueue(spec(), 0L)
        val survived = queue.enqueue(spec(), 0L)
        runCurrent()

        val jobs = queue.jobs.value
        // By id, not position: the job that takes over is pinned to the top.
        assertEquals(JobState.FAILED, jobs.single { it.id == failed.id }.state)
        assertEquals("no encoder for 1920x1080", jobs.single { it.id == failed.id }.failure)
        assertEquals(JobState.DONE, jobs.single { it.id == survived.id }.state)
    }

    // ---- the clock ------------------------------------------------------------

    @Test
    fun `a paused job does not count the time it spends paused`() = runTest {
        val clock = Clock()
        val queue = queue(clock = clock, runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        queue.enqueue(spec(), 0L)
        runCurrent()

        clock.millis += 10_000          // ten seconds of work
        val id = queue.jobs.value.single().id
        queue.pause(id)
        runCurrent()
        clock.millis += 600_000         // ten minutes of sitting paused

        val paused = queue.jobs.value.single()
        assertEquals(JobState.PAUSED, paused.state)
        assertEquals(10_000L, paused.elapsedMillis(clock.millis))

        queue.start(id)
        runCurrent()
        clock.millis += 5_000           // five more seconds of work

        val resumed = queue.jobs.value.single()
        assertEquals(JobState.RUNNING, resumed.state)
        assertEquals(15_000L, resumed.elapsedMillis(clock.millis))
    }

    @Test
    fun `the running clock ticks between reports`() = runTest {
        val clock = Clock()
        val queue = queue(clock = clock, runner = JobRunner { _, _, _ -> awaitCancellation() })
        queue.enqueue(spec(), 0L)
        runCurrent()

        val job = queue.jobs.value.single()
        assertEquals(0L, job.elapsedMillis(clock.millis))
        assertEquals(42_000L, job.elapsedMillis(clock.millis + 42_000))
    }

    // ---- reordering -----------------------------------------------------------

    @Test
    fun `jobs can be dragged anywhere in the queue`() = runTest {
        val queue = queue(runner = JobRunner { _, _, _ -> awaitCancellation() })
        val running = queue.enqueue(spec(), 0L)
        val a = queue.enqueue(spec(), 0L)
        val b = queue.enqueue(spec(), 0L)
        val c = queue.enqueue(spec(), 0L)
        runCurrent()

        // Dragging c up over a, exactly as the drag crossing a would.
        queue.reorder(c.id, a.id)
        assertEquals(
            listOf(running.id, c.id, a.id, b.id),
            queue.jobs.value.map { it.id },
        )

        // Dragging it back down over a: dropping below the target puts it after.
        queue.reorder(c.id, a.id)
        assertEquals(
            listOf(running.id, a.id, c.id, b.id),
            queue.jobs.value.map { it.id },
        )
    }

    @Test
    fun `a finished job is a record - not something to drag`() = runTest {
        val queue = queue()
        val done = queue.enqueue(spec(), 0L)
        runCurrent()
        assertEquals(JobState.DONE, queue.jobs.value.single { it.id == done.id }.state)
        // Held, so the new job stays waiting where it lands rather than starting
        // and taking the top: this test is about the record, not the runner.
        queue.pauseQueue()
        val waiting = queue.enqueue(spec(), 0L)

        queue.reorder(done.id, waiting.id)

        // The record stays where it was and the waiting job keeps its place.
        assertEquals(listOf(done.id, waiting.id), queue.jobs.value.map { it.id })
    }

    @Test
    fun `dragging the running job below a waiting one sets it aside for that one`() = runTest {
        // The list order is the priority: a runner dragged below a waiting job has
        // been told it is no longer the top of the queue, and the queue believes it.
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val running = queue.enqueue(spec(), 0L)
        val waiting = queue.enqueue(spec(), 0L)
        runCurrent()

        queue.reorder(running.id, waiting.id)
        queue.settle()
        runCurrent()

        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == running.id }.state)
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == waiting.id }.state)
        assertEquals(waiting.id, queue.jobs.value.first().id)
    }

    @Test
    fun `the job being rendered is pinned to the top of the list`() = runTest {
        val queue = queue(runner = JobRunner { _, _, _ -> awaitCancellation() })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        val third = queue.enqueue(spec(), 0L)
        runCurrent()

        queue.start(third.id)
        runCurrent()

        assertEquals(listOf(third.id, first.id, second.id), queue.jobs.value.map { it.id })
    }

    @Test
    fun `pausing the running job starts the next and it takes the top`() = runTest {
        // The complaint this answers: pausing the top job should move the second
        // one up, both into the rendering seat and to the top of the list.
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        runCurrent()

        assertTrue(queue.pause(first.id))
        runCurrent()

        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == second.id }.state)
        assertEquals(second.id, queue.jobs.value.first().id)
    }

    // ---- stopping -------------------------------------------------------------

    @Test
    fun `cancelling the running job starts the next`() = runTest {
        val started = mutableListOf<String>()
        val queue = queue(runner = JobRunner { job, _, _ ->
            started += job.id
            awaitCancellation()
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        runCurrent()

        queue.cancel(first.id)
        runCurrent()

        assertEquals(listOf(first.id, second.id), started)
        assertEquals(JobState.CANCELLED, queue.jobs.value.first { it.id == first.id }.state)
    }

    @Test
    fun `cancelling a waiting job leaves the running one alone`() = runTest {
        val queue = queue(runner = JobRunner { _, _, _ -> awaitCancellation() })
        val running = queue.enqueue(spec(), 0L)
        val waiting = queue.enqueue(spec(), 0L)
        runCurrent()

        queue.cancel(waiting.id)
        runCurrent()

        assertEquals(JobState.RUNNING, queue.jobs.value.first { it.id == running.id }.state)
        assertEquals(JobState.CANCELLED, queue.jobs.value.first { it.id == waiting.id }.state)
    }

    @Test
    fun `a held queue finishes what is running and starts nothing new`() = runTest {
        val started = mutableListOf<String>()
        val queue = queue(runner = JobRunner { job, _, _ ->
            started += job.id
            filePath
        })
        queue.pauseQueue()
        val first = queue.enqueue(spec(), 0L)
        queue.enqueue(spec(), 0L)
        runCurrent()

        assertTrue(started.isEmpty(), "nothing should have started")

        queue.resumeQueue()
        runCurrent()
        assertEquals(2, started.size)
        assertEquals(first.id, started.first())
    }

    @Test
    fun `retrying puts a failed job back with its clock reset`() = runTest {
        val clock = Clock()
        var fail = true
        val queue = queue(clock = clock, runner = JobRunner { _, _, _ ->
            clock.millis += 3_000
            if (fail) error("encoder gone") else filePath
        })
        val job = queue.enqueue(spec(), 0L)
        runCurrent()
        assertEquals(JobState.FAILED, queue.jobs.value.single().state)

        fail = false
        queue.retry(job.id)
        runCurrent()

        val done = queue.jobs.value.single()
        assertEquals(JobState.DONE, done.state)
        // Three seconds for the second attempt, not six for both.
        assertEquals(3_000L, done.totalMillis)
        assertNull(done.failure)
    }

    @Test
    fun `clearing keeps what has not finished`() = runTest {
        val queue = queue(runner = JobRunner { _, _, _ -> awaitCancellation() })
        val running = queue.enqueue(spec(), 0L)
        val waiting = queue.enqueue(spec(), 0L)
        runCurrent()
        queue.cancel(waiting.id)

        queue.clearFinished()

        assertEquals(listOf(running.id), queue.jobs.value.map { it.id })
    }

    // ---- surviving the process ------------------------------------------------

    @Test
    fun `the queue is written down and comes back`() = runTest {
        val store = InMemoryJobStore()
        val first = queue(store = store, runner = JobRunner { _, _, _ -> awaitCancellation() })
        first.pauseQueue()
        first.enqueue(spec(span = 1e-40), predictedMillis = 90_000L)
        runCurrent()

        val reloaded = queue(store = store, runner = JobRunner { _, _, _ -> awaitCancellation() })
        runCurrent()
        val job = reloaded.jobs.value.single()
        assertEquals(90_000L, job.predictedMillis)
        // The deep coordinate has to come back exactly, or it renders somewhere else.
        assertEquals(1e-40, (job.spec as JobSpec.Image).viewport.span, absoluteTolerance = 0.0)
    }

    @Test
    fun `a restored queue picks the waiting work up again`() = runTest {
        // The point of writing it down: a phone that killed the process mid-queue
        // should carry on, not sit on a list of jobs waiting to be prodded.
        val store = InMemoryJobStore()
        val first = queue(store = store, runner = JobRunner { _, _, _ -> awaitCancellation() })
        first.pauseQueue()
        first.enqueue(spec(), 0L)
        runCurrent()
        assertEquals(JobState.QUEUED, first.jobs.value.single().state)

        val started = mutableListOf<String>()
        val reloaded = queue(store = store, runner = JobRunner { job, _, _ ->
            started += job.id
            awaitCancellation()
        })
        runCurrent()

        assertEquals(1, started.size)
        assertEquals(JobState.RUNNING, reloaded.jobs.value.single().state)
    }

    @Test
    fun `a hold outlives the process that was told to hold`() = runTest {
        // Android kills this process routinely. A hold that evaporated with it would
        // let the whole queue run the moment the user reopened the app - the opposite
        // of what they asked for, and exactly the case a hold is for.
        val store = InMemoryJobStore()
        val hold = HoldStore.InMemory()
        val first = queue(store = store, hold = hold)
        first.pauseQueue()
        first.enqueue(spec(), 0L)
        runCurrent()

        val started = mutableListOf<String>()
        val reloaded = queue(store = store, hold = hold, runner = JobRunner { job, _, _ ->
            started += job.id
            filePath
        })
        runCurrent()

        assertTrue(reloaded.queuePaused.value, "a held queue must stay held across a restart")
        assertTrue(started.isEmpty(), "and must not have started anything")
    }

    @Test
    fun `a job that was running when the process died comes back as interrupted`() = runTest {
        // Not restarted on its own: an encoder's state cannot be written down, so the
        // work is gone, and silently redoing an hour of it unasked would be worse than
        // waiting to be told.
        val store = InMemoryJobStore()
        val first = queue(store = store, runner = JobRunner { _, _, _ -> awaitCancellation() })
        first.enqueue(spec(), 0L)
        runCurrent()
        assertEquals(JobState.RUNNING, first.jobs.value.single().state)

        val started = mutableListOf<String>()
        val reloaded = queue(store = store, runner = JobRunner { job, _, _ ->
            started += job.id
            filePath
        })
        runCurrent()

        assertEquals(JobState.INTERRUPTED, reloaded.jobs.value.single().state)
        assertTrue(started.isEmpty(), "an interrupted job must not restart itself")
    }

    @Test
    fun `progress reports are not written down`() = runTest {
        var saved: List<ExportJob> = emptyList()
        val store = object : JobStore {
            override fun load() = emptyList<ExportJob>()
            override fun save(jobs: List<ExportJob>) {
                saved = jobs
            }
        }
        val queue = ExportQueue(store, backgroundScope, JobRunner { _, _, report ->
            report(VideoProgress(ExportPhase.Frames, 5, 10))
            awaitCancellation()
        })
        queue.enqueue(spec(), 0L)
        runCurrent()

        // Visible in memory...
        assertNotNull(queue.jobs.value.single().progress)
        // ...and absent from the file, where it would describe a render that is over.
        assertNull(saved.single().progress)
    }

    // ---- choosing what runs ---------------------------------------------------

    @Test
    fun `a waiting job can be started ahead of its turn`() = runTest {
        // The complaint this answers: only the first entry could ever be rendered.
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        val third = queue.enqueue(spec(), 0L)
        runCurrent()

        assertTrue(queue.start(third.id), "the third job must start on request")
        runCurrent()

        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == third.id }.state)
        assertEquals(JobState.QUEUED, queue.jobs.value.single { it.id == second.id }.state)
    }

    @Test
    fun `starting another job parks the one that was running - it does not cancel it`() = runTest {
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        runCurrent()
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == first.id }.state)

        queue.start(second.id)
        runCurrent()

        // Parked, not cancelled: its progress is still there to come back to.
        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == second.id }.state)
    }

    @Test
    fun `a parked job can be picked up again - and parks the one that took its place`() = runTest {
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        runCurrent()
        queue.start(second.id)
        runCurrent()

        assertTrue(queue.start(first.id))
        runCurrent()

        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == second.id }.state)
    }

    @Test
    fun `pausing the running job lets the next one start`() = runTest {
        // Pausing used to stop the queue dead, because a paused job still counted as
        // the one running. Setting a job aside is not the same as holding the queue.
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        runCurrent()

        assertTrue(queue.pause(first.id))
        runCurrent()

        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == second.id }.state)
    }

    @Test
    fun `every job can be paused - videos included`() = runTest {
        // Parking was once refused for a second video, on the theory that a parked
        // video holds an encoder. But that encoder was already held while the job
        // ran — pausing adds no resource. The bill for holding several arrives at
        // the next *start*, and a device that cannot pay it fails that job visibly
        // rather than the pause being blamed for it.
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(video(), 0L)
        val second = queue.enqueue(video(), 0L)
        val third = queue.enqueue(video(), 0L)
        runCurrent()

        assertTrue(queue.pause(first.id))
        runCurrent()
        assertTrue(queue.pause(second.id))
        runCurrent()

        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == second.id }.state)
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == third.id }.state)
    }

    @Test
    fun `a parked video can take over again while another is parked`() = runTest {
        // The swap that the old limit existed to make safe: resuming one parked
        // render parks the one that took its place.
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(video(), 0L)
        val second = queue.enqueue(video(), 0L)
        runCurrent()
        queue.start(second.id)
        runCurrent()

        assertTrue(queue.start(first.id), "swapping back must be allowed")
        runCurrent()
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == second.id }.state)
    }

    @Test
    fun `stills can be set aside freely - because they hold nothing open`() = runTest {
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        val third = queue.enqueue(spec(), 0L)
        runCurrent()

        assertTrue(queue.pause(first.id))
        runCurrent()
        assertTrue(queue.pause(second.id))
        runCurrent()

        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == second.id }.state)
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == third.id }.state)
    }

    @Test
    fun `cancelling a parked job leaves the running one alone`() = runTest {
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        runCurrent()
        queue.pause(first.id)
        runCurrent()

        queue.cancel(first.id)
        runCurrent()

        assertEquals(JobState.CANCELLED, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == second.id }.state)
    }

    @Test
    fun `a finished job cannot be started - it has to be retried`() = runTest {
        val queue = queue()
        val job = queue.enqueue(spec(), 0L)
        runCurrent()
        assertEquals(JobState.DONE, queue.jobs.value.single().state)

        assertFalse(queue.start(job.id))
        assertFalse(queue.canStart(job.id))
    }

    @Test
    fun `an idle queue is not holding the process alive`() = runTest {
        val queue = queue()
        assertFalse(queue.isBusy)
        queue.enqueue(spec(), 0L)
        runCurrent()
        assertFalse(queue.isBusy, "everything finished, nothing to keep alive")
    }

    // ---- the app leaving the screen -------------------------------------------

    @Test
    fun `leaving the screen parks the running job and starts nothing else`() = runTest {
        val clock = Clock()
        val queue = queue(clock = clock, runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val running = queue.enqueue(spec(), 0L)
        val waiting = queue.enqueue(spec(), 0L)
        runCurrent()
        clock.millis += 10_000

        queue.holdForBackground()
        runCurrent()
        clock.millis += 3_600_000       // an hour away

        val jobs = queue.jobs.value
        assertEquals(JobState.PAUSED, jobs.single { it.id == running.id }.state)
        assertEquals(JobState.QUEUED, jobs.single { it.id == waiting.id }.state)
        assertTrue(queue.isHeldForBackground)
        // The hour away is not the job's running time.
        assertEquals(10_000L, jobs.single { it.id == running.id }.elapsedMillis(clock.millis))
    }

    @Test
    fun `coming back resumes the job that was parked - not the next one`() = runTest {
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val running = queue.enqueue(spec(), 0L)
        val waiting = queue.enqueue(spec(), 0L)
        runCurrent()

        queue.holdForBackground()
        runCurrent()
        queue.releaseFromBackground()
        runCurrent()

        val jobs = queue.jobs.value
        assertEquals(JobState.RUNNING, jobs.single { it.id == running.id }.state)
        assertEquals(JobState.QUEUED, jobs.single { it.id == waiting.id }.state)
        assertFalse(queue.isHeldForBackground)
    }

    @Test
    fun `nothing queued while away starts until the app is back`() = runTest {
        val queue = queue(runner = JobRunner { _, _, _ -> awaitCancellation() })
        queue.holdForBackground()
        val job = queue.enqueue(spec(), 0L)
        runCurrent()
        assertEquals(JobState.QUEUED, queue.jobs.value.single { it.id == job.id }.state)

        queue.releaseFromBackground()
        runCurrent()
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == job.id }.state)
    }

    @Test
    fun `a job the user parked stays parked when the app comes back`() = runTest {
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val parkedByUser = queue.enqueue(spec(), 0L)
        runCurrent()
        queue.pause(parkedByUser.id)
        runCurrent()

        queue.holdForBackground()
        queue.releaseFromBackground()
        runCurrent()

        assertEquals(JobState.PAUSED, queue.jobs.value.single { it.id == parkedByUser.id }.state)
    }

    @Test
    fun `the hold is not the user's queue hold and is not kept`() = runTest {
        val hold = HoldStore.InMemory()
        val queue = queue(hold = hold, runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val job = queue.enqueue(spec(), 0L)
        runCurrent()
        // The user held the queue while this one ran; holding the queue stops new starts only.
        queue.pauseQueue()

        queue.holdForBackground()
        runCurrent()
        assertTrue(hold.held, "leaving the screen must not touch the user's hold")
        queue.releaseFromBackground()
        runCurrent()

        // The running job comes back running, and the user's hold is still theirs.
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == job.id }.state)
        assertTrue(queue.queuePaused.value)
    }

    @Test
    fun `a job cancelled while the app is away is not resumed`() = runTest {
        val queue = queue(runner = JobRunner { _, gate, _ ->
            gate.await()
            awaitCancellation()
        })
        val first = queue.enqueue(spec(), 0L)
        val second = queue.enqueue(spec(), 0L)
        runCurrent()
        queue.holdForBackground()
        runCurrent()
        queue.cancel(first.id)
        runCurrent()
        assertEquals(JobState.QUEUED, queue.jobs.value.single { it.id == second.id }.state)

        queue.releaseFromBackground()
        runCurrent()
        assertEquals(JobState.CANCELLED, queue.jobs.value.single { it.id == first.id }.state)
        assertEquals(JobState.RUNNING, queue.jobs.value.single { it.id == second.id }.state)
    }
}
