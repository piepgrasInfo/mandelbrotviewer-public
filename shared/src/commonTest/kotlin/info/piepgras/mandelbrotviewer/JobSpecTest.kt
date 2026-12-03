package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.DeepLocations
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Viewport
import info.piepgras.mandelbrotviewer.fractal.ZoomEasing
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A job spec has to survive being written down and read back.
 *
 * It is what the queue persists, so every one of these cases is a way for a render
 * that sat in `jobs.json` overnight to come back describing a different picture —
 * which is the worst failure this file has, because a fractal drawn at the wrong
 * coordinates looks perfectly plausible.
 */
class JobSpecTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val appearance = AppearanceSpec(
        paletteId = "ice",
        colorCycle = 700f,
        colorOffset = 0.25f,
        detail = 2f,
    )

    private fun roundTrip(spec: JobSpec): JobSpec =
        json.decodeFromString<JobSpec>(json.encodeToString(spec))

    @Test
    fun `a hundred-decade zoom survives the round trip exactly`() {
        // The reason coordinates are strings. This one carries 120 significant digits;
        // a JSON number would keep about 17, and the queue would render somewhere else
        // entirely - which is the kind of bug that only shows up after two hours.
        val plan = AnimationPlan(
            start = Viewport.HOME,
            end = DeepLocations.SPIRAL,
            durationSeconds = 20,
            fps = 60,
            size = ExportResolution.UHD,
            codec = VideoCodec.H265,
            easing = ZoomEasing.LINEAR,
        )
        val spec = JobSpec.of(plan, appearance, screenWidth = 1080, screenHeight = 2400)

        val restored = roundTrip(spec) as JobSpec.Video

        assertEquals(spec, restored)
        assertTrue(restored.end.centerRe.length > 100, "expected a genuinely long coordinate")
        assertEquals(0, DeepLocations.SPIRAL.centerRe.compareTo(restored.end.toViewport().centerRe))
        assertEquals(DeepLocations.SPIRAL.span, restored.end.span, absoluteTolerance = 0.0)
        assertEquals(VideoCodec.H265, restored.codec)
        assertEquals(ZoomEasing.LINEAR, restored.easing)
        assertEquals(appearance, restored.appearance)
    }

    @Test
    fun `a Julia parameter travels with the job`() {
        // Without it the job would render the Mandelbrot set at Julia coordinates,
        // which is a picture of nothing.
        val julia = FractalKind.Julia(DeepLocations.SPIRAL.centerRe, DeepLocations.SPIRAL.centerIm)
        val spec = JobSpec.of(julia, Viewport.JULIA_HOME, ExportResolution.HD, appearance, 1080, 2400)

        val restored = roundTrip(spec)

        assertEquals(julia, restored.kind)
        assertTrue((restored as JobSpec.Image).juliaRe!!.length > 100)
    }

    @Test
    fun `the screen a job was made on travels with it`() {
        // "Screen size" has to mean the screen the user was looking at when they
        // queued it, not whatever the device reports an hour later in another
        // orientation.
        val spec = JobSpec.of(
            FractalKind.Mandelbrot, Viewport.HOME, ExportResolution.SCREEN, appearance,
            screenWidth = 1440, screenHeight = 3120,
        )
        val restored = roundTrip(spec)
        assertEquals(1440, restored.screenWidth)
        assertEquals(3120, restored.screenHeight)
    }

    @Test
    fun `a video spec becomes the plan it describes`() {
        val plan = AnimationPlan(
            start = Viewport.HOME,
            end = DeepLocations.SEAHORSE_VALLEY,
            durationSeconds = 7,
            fps = 24,
            size = ExportResolution.FULL_HD,
        )
        val restored = roundTrip(JobSpec.of(plan, appearance, 1080, 1920)) as JobSpec.Video

        assertEquals(plan.durationSeconds, restored.toPlan().durationSeconds)
        assertEquals(plan.fps, restored.toPlan().fps)
        assertEquals(plan.frameCount, restored.toPlan().frameCount)
        assertEquals(0, plan.end.centerRe.compareTo(restored.toPlan().end.centerRe))
    }

    @Test
    fun `a custom size travels with the job - and survives a queue written without it`() {
        // The numbers are what a custom export *is*; a job that came back 0 x 0 would
        // render a frame nobody asked for. And the queue predates the field, so its
        // absence in an old file has to mean "not custom", not a parse failure.
        val spec: JobSpec = JobSpec.of(
            FractalKind.Mandelbrot, Viewport.HOME, ExportResolution.CUSTOM, appearance,
            1080, 2400, customWidth = 4000, customHeight = 3000,
        )
        val restored = roundTrip(spec) as JobSpec.Image
        assertEquals(ExportResolution.CUSTOM, restored.resolution)
        assertEquals(4000, restored.customWidth)
        assertEquals(3000, restored.customHeight)

        // The queue file is an ExportJob, which is where the spec goes polymorphic.
        val job = ExportJob(id = "abc", spec = spec, enqueuedAt = 1_000L)
        val older = json.decodeFromString<ExportJob>(
            json.encodeToString(job).replace(""","customWidth":4000,"customHeight":3000""", "")
        )
        val stripped = older.spec as JobSpec.Image
        assertEquals(ExportResolution.CUSTOM, stripped.resolution)
        assertEquals(0, stripped.customWidth)
        assertEquals(0, stripped.customHeight)
    }

    @Test
    fun `a custom video size becomes the plan it describes`() {
        val plan = AnimationPlan(
            start = Viewport.HOME,
            end = DeepLocations.SEAHORSE_VALLEY,
            size = ExportResolution.CUSTOM,
            customWidth = 2048,
            customHeight = 858,
        )
        val restored = roundTrip(JobSpec.of(plan, appearance, 1080, 1920)) as JobSpec.Video
        assertEquals(ExportResolution.CUSTOM, restored.toPlan().size)
        assertEquals(2048, restored.toPlan().customWidth)
        assertEquals(858, restored.toPlan().customHeight)
    }

    @Test
    fun `a queue written before the handoff was removed still loads`() {
        // `destination` was a field on every job while the app could address a render
        // to another machine. Dropping it must cost the user nothing: their queue was
        // written with it, and a queue that fails to parse is a queue that is lost.
        val spec = JobSpec.of(FractalKind.Mandelbrot, Viewport.HOME, ExportResolution.HD, appearance, 1080, 1920)
        val job = ExportJob(id = "abc", spec = spec, enqueuedAt = 1_000L)
        val older = json.encodeToString(job).replaceFirst(
            """"enqueuedAt":1000""",
            """"enqueuedAt":1000,"destination":{"type":"info.piepgras.mandelbrotviewer.JobDestination.ThisDevice"}""",
        )
        assertTrue(older.contains("destination"), "the fixture must actually carry the old field")

        val restored = json.decodeFromString<ExportJob>(older)

        assertEquals(job.id, restored.id)
        assertEquals(job.spec, restored.spec)
        assertEquals(JobState.QUEUED, restored.state)
    }

}
