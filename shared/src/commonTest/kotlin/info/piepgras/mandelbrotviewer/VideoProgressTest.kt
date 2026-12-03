package info.piepgras.mandelbrotviewer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What a progress report says about itself. The arithmetic behind the estimate lives
 * in [ExportEstimateTest]; this is the reporting shape the screen and the notification
 * read.
 */
class VideoProgressTest {

    @Test
    fun `an export starts in the reference orbit with nothing measured`() {
        val progress = VideoProgress.starting(300)
        assertTrue(progress.preparing)
        assertEquals(ExportPhase.ReferenceOrbit(0f), progress.phase)
        assertEquals(300, progress.frameCount)
        assertEquals(0, progress.framesDone)
        assertEquals(0f, progress.fraction, absoluteTolerance = 0f)
        // Nothing has been timed, so there is nothing honest to say about the end.
        assertEquals(null, progress.remainingMillis)
    }

    @Test
    fun `preparing is the orbit phase and nothing else`() {
        assertTrue(VideoProgress(ExportPhase.ReferenceOrbit(0.5f), 0, 100).preparing)
        assertFalse(VideoProgress(ExportPhase.Frames, 0, 100).preparing)
    }

    @Test
    fun `the bar follows time - not frames - so the orbit is not a flat zero`() {
        // The orbit is half the predicted job here; a bar counting frames would sit at
        // zero throughout it. This one is given the share the estimator worked out.
        val half = VideoProgress(ExportPhase.ReferenceOrbit(1f), 0, 100, fraction = 0.5f)
        assertEquals(0.5f, half.fraction, absoluteTolerance = 0f)
        assertEquals(0, half.framesDone)
    }

    @Test
    fun `time left is rounded up into steps a person reads`() {
        assertEquals(TimeLeft.UnderAMinute, TimeLeft.of(0))
        assertEquals(TimeLeft.UnderAMinute, TimeLeft.of(59_999))
        assertEquals(TimeLeft.Minutes(1), TimeLeft.of(60_000))
        // Rounded up: "about 2 min" for 1:00.001 is a promise that can be kept.
        assertEquals(TimeLeft.Minutes(2), TimeLeft.of(60_001))
        assertEquals(TimeLeft.Minutes(59), TimeLeft.of(59 * 60_000L))
        assertEquals(TimeLeft.Hours(1, 0), TimeLeft.of(60 * 60_000L))
        assertEquals(TimeLeft.Hours(1, 26), TimeLeft.of(85 * 60_000L + 1))
        assertEquals(TimeLeft.Hours(12, 0), TimeLeft.of(12 * 3_600_000L))
    }

    @Test
    fun `elapsed time is a clock - exact and the same width from tick to tick`() {
        assertEquals("0:00", Durations.clock(0))
        assertEquals("0:00", Durations.clock(-5_000))
        assertEquals("0:09", Durations.clock(9_400))
        assertEquals("0:42", Durations.clock(42_000))
        assertEquals("1:00", Durations.clock(60_000))
        assertEquals("12:05", Durations.clock(725_000))
        assertEquals("59:59", Durations.clock(3_599_000))
        assertEquals("1:00:00", Durations.clock(3_600_000))
        assertEquals("1:25:30", Durations.clock(5_130_000))
        assertEquals("12:00:00", Durations.clock(12 * 3_600_000L))
    }
}
