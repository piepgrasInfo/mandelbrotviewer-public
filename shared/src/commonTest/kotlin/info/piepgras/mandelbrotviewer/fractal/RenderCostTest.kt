package info.piepgras.mandelbrotviewer.fractal

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RenderCostTest {

    private val width = 1920
    private val height = 1080

    /** A view of the set at magnification 10^[exponent]. */
    private fun atDepth(exponent: Int): Viewport =
        DeepLocations.SPIRAL.withSpan(Viewport.HOME_SPAN / 10.0.pow(exponent.toDouble()))

    @Test
    fun `the kernel changes where the renderer changes it`() {
        // The one place this has to agree with FractalRenderer, which switches on the
        // pixel span and nothing else. A cost model that drew the line somewhere else
        // would price half the frames of a zoom wrongly.
        val shallow = Viewport.HOME
        val deep = atDepth(20)
        assertFalse(RenderCost.usesPerturbation(shallow, width, height))
        assertTrue(RenderCost.usesPerturbation(deep, width, height))

        // Straddling the limit itself: the span that puts a pixel exactly at the limit
        // is direct, a hair under it is perturbed.
        val limit = MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT * height
        assertFalse(RenderCost.usesPerturbation(Viewport.HOME.withSpan(limit), width, height))
        assertTrue(RenderCost.usesPerturbation(Viewport.HOME.withSpan(limit * 0.99), width, height))
    }

    @Test
    fun `a frame costs its pixels`() {
        val viewport = Viewport.HOME
        val small = RenderCost.frameWork(viewport, 640, 360, 1f)
        val large = RenderCost.frameWork(viewport, 1280, 720, 1f)
        // Four times the pixels, four times the work: nothing else differs.
        assertEquals(4.0, large / small, absoluteTolerance = 1e-9)
    }

    @Test
    fun `a perturbed frame is priced above a direct one at the same cap`() {
        val deep = atDepth(20)
        val plain = RenderCost.frameWork(deep, width, height, 1f, perturbedFactor = 1.0)
        val dearer = RenderCost.frameWork(deep, width, height, 1f, perturbedFactor = 3.0)
        assertEquals(3.0, dearer / plain, absoluteTolerance = 1e-9)
    }

    @Test
    fun `frames get dearer the deeper the zoom goes`() {
        var previous = 0.0
        for (exponent in 0..100 step 10) {
            val work = RenderCost.frameWork(atDepth(exponent), width, height, 1f)
            assertTrue(work >= previous, "work fell between decades at 1e$exponent")
            previous = work
        }
    }

    @Test
    fun `a shallow export needs no reference orbit and is charged for none`() {
        assertEquals(0.0, RenderCost.orbitWork(FractalKind.Mandelbrot, Viewport.HOME, width, height, 1f), absoluteTolerance = 0.0)
    }

    @Test
    fun `the reference orbit grows far faster with depth than the frames do`() {
        // The claim the whole estimate rests on, and the reason a deep export used to
        // surprise people: the orbit is maxIter BigDecimal iterations at a precision
        // that itself grows with depth, so it climbs as roughly the cube of the zoom
        // exponent while the frames climb as its 1.35th power. Deep enough and the one
        // orbit outweighs every frame drawn against it.
        val shallowEnd = atDepth(20)
        val deepEnd = atDepth(80)

        val orbitRatio = RenderCost.orbitWork(FractalKind.Mandelbrot, deepEnd, width, height, 1f) /
            RenderCost.orbitWork(FractalKind.Mandelbrot, shallowEnd, width, height, 1f)
        val frameRatio = RenderCost.frameWork(deepEnd, width, height, 1f) /
            RenderCost.frameWork(shallowEnd, width, height, 1f)

        assertTrue(orbitRatio > 10.0, "orbit grew only ${orbitRatio}x over four decades")
        assertTrue(
            orbitRatio > 2.0 * frameRatio,
            "the orbit should outpace the frames, got orbit ${orbitRatio}x against frames ${frameRatio}x",
        )
    }

    @Test
    fun `a Julia frame pays for both of its orbits`() {
        val deep = atDepth(20)
        val julia = FractalKind.Julia.of("-0.123", "0.745")
        val mandelbrot = RenderCost.orbitWork(FractalKind.Mandelbrot, deep, width, height, 1f)
        val both = RenderCost.orbitWork(julia, deep, width, height, 1f)
        // The centre's orbit and the critical one, at the same length and precision.
        assertEquals(2.0, both / mandelbrot, absoluteTolerance = 1e-6)
    }

    @Test
    fun `asking for more detail costs proportionally more`() {
        val deep = atDepth(30)
        val plain = RenderCost.frameWork(deep, width, height, 1f)
        val doubled = RenderCost.frameWork(deep, width, height, 2f)
        assertEquals(2.0, doubled / plain, absoluteTolerance = 0.01)
    }
}
