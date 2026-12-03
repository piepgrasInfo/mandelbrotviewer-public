package info.piepgras.mandelbrotviewer.fractal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ZoomPathTest {

    private val width = 1080
    private val height = 1920

    @Test
    fun `the path begins and ends exactly on the two views it was given`() {
        // Reconstructing them from a logarithm would land a rounding error away, and
        // an animation that does not start on the frame the user picked is a bug they
        // see immediately.
        val path = ZoomPath(Viewport.HOME, DeepLocations.SEAHORSE_VALLEY, frameCount = 60)
        assertEquals(Viewport.HOME, path.viewportAt(0))
        assertEquals(DeepLocations.SEAHORSE_VALLEY, path.viewportAt(59))
    }

    @Test
    fun `the magnification is multiplied by the same factor every frame`() {
        // What the eye reads as a steady zoom is a constant ratio per frame, not a
        // constant difference. Interpolating the span linearly would spend the first
        // ninety frames crossing the first factor of two.
        val path = ZoomPath(Viewport.HOME, DeepLocations.SPIRAL, frameCount = 120, easing = ZoomEasing.LINEAR)
        val ratios = (1 until 120).map { path.viewportAt(it - 1).span / path.viewportAt(it).span }
        val first = ratios.first()
        assertTrue(first > 1.0, "expected a real zoom, got $first")
        for (ratio in ratios) {
            assertEquals(first, ratio, absoluteTolerance = first * 1e-9, message = "frame-to-frame ratio drifted")
        }
    }

    @Test
    fun `the destination stays on screen for the whole zoom`() {
        // The reason the centre is not interpolated linearly. With a straight line
        // between the two centres, the view shrinks exponentially while the centre
        // crawls, and the target's offset measured in screen widths explodes in the
        // middle of the animation - it flies off the screen and comes back.
        val path = ZoomPath(Viewport.HOME, DeepLocations.SPIRAL, frameCount = 200, easing = ZoomEasing.LINEAR)
        val target = DeepLocations.SPIRAL
        var previous = Double.MAX_VALUE
        for (frame in 0 until 200) {
            val viewport = path.viewportAt(frame)
            val offset = offsetInPixels(viewport, target)
            assertTrue(offset <= previous + 1e-6, "frame $frame put the target ${offset}px away")
            assertTrue(offset <= height, "frame $frame is off screen at ${offset}px")
            previous = offset
        }
        assertTrue(previous < 1.0, "the last frame should be centred on the target, was $previous")
    }

    @Test
    fun `equal spans make a straight pan`() {
        // The degenerate case the exponential weighting cannot express: with no zoom
        // there is no ratio to interpolate, and the centre simply moves evenly.
        val start = Viewport.of("-0.5", "0", 0.1)
        val end = Viewport.of("-0.3", "0.2", 0.1)
        val path = ZoomPath(start, end, frameCount = 11, easing = ZoomEasing.LINEAR)
        for (frame in 0..10) {
            val viewport = path.viewportAt(frame)
            assertEquals(0.1, viewport.span, absoluteTolerance = 1e-12)
            assertEquals(-0.5 + 0.02 * frame, viewport.centerRe.toDouble(), absoluteTolerance = 1e-9)
            assertEquals(0.02 * frame, viewport.centerIm.toDouble(), absoluteTolerance = 1e-9)
        }
    }

    @Test
    fun `a zoom out is the same path run backwards`() {
        val start = Viewport.HOME
        val end = DeepLocations.SEAHORSE_VALLEY
        val inward = ZoomPath(start, end, frameCount = 41, easing = ZoomEasing.LINEAR)
        val outward = ZoomPath(end, start, frameCount = 41, easing = ZoomEasing.LINEAR)
        for (frame in 0..40) {
            val a = inward.viewportAt(frame)
            val b = outward.viewportAt(40 - frame)
            assertEquals(a.span, b.span, absoluteTolerance = a.span * 1e-9, message = "span at frame $frame")
            assertEquals(
                a.centerRe.toDouble(),
                b.centerRe.toDouble(),
                absoluteTolerance = a.span * 1e-9,
                message = "centre at frame $frame",
            )
        }
    }

    @Test
    fun `a hundred-decade zoom stays finite at every frame`() {
        // The weighting is an exponential, and the naive form of it raises e to +230
        // somewhere in the middle of a zoom this deep - which is not a number that
        // survives being a divisor.
        val path = ZoomPath(Viewport.HOME, DeepLocations.SPIRAL, frameCount = 600)
        for (frame in 0 until 600) {
            val viewport = path.viewportAt(frame)
            assertTrue(viewport.span.isFinite() && viewport.span > 0.0, "frame $frame had span ${viewport.span}")
            assertTrue(viewport.centerRe.toDouble().isFinite(), "frame $frame lost its centre")
        }
        assertTrue(path.viewportAt(599).magnification > 1e90)
    }

    @Test
    fun `easing starts and finishes slowly without changing where it goes`() {
        val start = Viewport.HOME
        val end = DeepLocations.SEAHORSE_VALLEY
        val smooth = ZoomPath(start, end, frameCount = 101, easing = ZoomEasing.SMOOTH)
        val linear = ZoomPath(start, end, frameCount = 101, easing = ZoomEasing.LINEAR)

        assertEquals(end, smooth.viewportAt(100))
        // A smoothed first step covers less ground than an even one, and the halfway
        // frame is the one place the two agree.
        assertTrue(smooth.viewportAt(1).span > linear.viewportAt(1).span)
        assertTrue(smooth.viewportAt(99).span < linear.viewportAt(99).span)
        assertEquals(linear.viewportAt(50).span, smooth.viewportAt(50).span, absoluteTolerance = linear.viewportAt(50).span * 1e-9)
    }

    @Test
    fun `the reference is the deeper of the two ends whichever way round they are`() {
        // Every frame is rendered against this one point's orbit, so it has to be the
        // end that needs the most precision and the most iterations.
        val deep = DeepLocations.SPIRAL
        assertEquals(deep, ZoomPath(Viewport.HOME, deep, 10).reference)
        assertEquals(deep, ZoomPath(deep, Viewport.HOME, 10).reference)
        assertTrue(ZoomPath(Viewport.HOME, deep, 10).maxIterations(1f) > 40_000)
    }

    @Test
    fun `a single frame is the destination`() {
        val path = ZoomPath(Viewport.HOME, DeepLocations.SEAHORSE_VALLEY, frameCount = 1)
        assertEquals(DeepLocations.SEAHORSE_VALLEY, path.viewportAt(0))
    }

    /** How far the centre of [target] sits from the middle of [viewport], in pixels. */
    private fun offsetInPixels(viewport: Viewport, target: Viewport): Double {
        val pixelSpan = viewport.pixelSpan(width, height)
        val mc = viewport.mathContext
        val dRe = target.centerRe.subtract(viewport.centerRe, mc).toDouble() / pixelSpan
        val dIm = target.centerIm.subtract(viewport.centerIm, mc).toDouble() / pixelSpan
        return kotlin.math.hypot(dRe, dIm)
    }
}
