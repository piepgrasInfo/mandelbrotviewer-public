package info.piepgras.mandelbrotviewer.fractal

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class FractalRendererTest {

    private val width = 120
    private val height = 90

    private fun request(viewport: Viewport = Viewport.HOME, maxIter: Int = 600) =
        RenderRequest(viewport, width, height, maxIter)

    private fun render(
        renderer: FractalRenderer,
        request: RenderRequest = request(),
        onPass: (RenderPass) -> Unit = {},
    ): RenderOutcome? = runBlocking {
        renderer.render(request, FloatArray(width * height), OrbitCache(), onPass = onPass)
    }

    @Test
    fun `refining in passes ends up exactly where a single pass would`() {
        // The refinement passes skip the pixels the previous, coarser pass already
        // resolved and paint blocks around the rest. If that bookkeeping were off by
        // one anywhere, the final image would differ from the honest version.
        val progressive = render(FractalRenderer(parallelism = 4))!!
        val singlePass = render(FractalRenderer(parallelism = 4, initialStep = 1))!!
        assertArrayEquals(singlePass.values, progressive.values, 0f)
    }

    @Test
    fun `passes arrive coarse to fine and only the last is complete`() {
        val steps = mutableListOf<Int>()
        val completes = mutableListOf<Boolean>()
        render(FractalRenderer(parallelism = 2)) { pass ->
            steps += pass.step
            completes += pass.complete
        }
        assertEquals(listOf(8, 4, 2, 1), steps)
        assertEquals(listOf(false, false, false, true), completes)
    }

    @Test
    fun `the result is the same however many cores render it`() {
        val single = render(FractalRenderer(parallelism = 1))!!
        val many = render(FractalRenderer(parallelism = 8))!!
        assertArrayEquals(single.values, many.values, 0f)
    }

    @Test
    fun `every pixel is written`() {
        val sentinel = -12345f
        val target = FloatArray(width * height) { sentinel }
        val outcome = runBlocking {
            FractalRenderer(parallelism = 3).render(request(), target, OrbitCache())
        }
        assertNotNull(outcome)
        assertFalse("some pixels were never painted", target.any { it == sentinel })
    }

    @Test
    fun `odd sizes that are not multiples of the block size still fill`() {
        val sentinel = -12345f
        for ((w, h) in listOf(1 to 1, 7 to 5, 13 to 71, 101 to 33)) {
            val target = FloatArray(w * h) { sentinel }
            runBlocking {
                FractalRenderer(parallelism = 4).render(
                    RenderRequest(Viewport.HOME, w, h, 200), target, OrbitCache(),
                )
            }
            assertFalse("${w}x$h left holes", target.any { it == sentinel })
        }
    }

    @Test
    fun `the home view uses plain doubles and a deep view uses perturbation`() {
        val shallow = render(FractalRenderer(parallelism = 2))!!
        assertFalse(shallow.usedPerturbation)
        assertEquals(0, shallow.referenceIterations)

        val deep = render(
            FractalRenderer(parallelism = 2),
            request(Viewport.of("-0.743643887037151", "0.131825904205330", 1e-30), maxIter = 400),
        )!!
        assertTrue(deep.usedPerturbation)
        assertTrue("a reference orbit should have been computed", deep.referenceIterations > 0)
    }

    @Test
    fun `the home view is recognisably the Mandelbrot set`() {
        val outcome = render(FractalRenderer(parallelism = 2))!!
        val interior = outcome.values.count { it.isNaN() }
        val fraction = interior.toDouble() / outcome.values.size
        // The set covers a bit over a tenth of the home frame. Far from that in either
        // direction means the mapping or the iteration is wrong.
        assertTrue("interior fraction was $fraction", fraction in 0.05..0.35)

        // The set is symmetric about the real axis, which in the home view is the
        // middle row - a cheap check that the geometry is not flipped or skewed.
        val middle = height / 2
        var matched = 0
        for (x in 0 until width) {
            val above = outcome.values[(middle - 20) * width + x].isNaN()
            val below = outcome.values[(middle + 19) * width + x].isNaN()
            if (above == below) matched++
        }
        assertTrue("expected symmetry about the real axis, matched $matched of $width", matched > width - 5)
    }

    @Test
    fun `cancelling abandons the frame`() {
        val firstPass = CompletableDeferred<Unit>()
        val outcome = runBlocking {
            val job = async(Dispatchers.Default) {
                FractalRenderer(parallelism = 2).render(
                    // Big and expensive enough that it cannot finish instantly.
                    RenderRequest(Viewport.HOME, 600, 600, 20_000),
                    FloatArray(600 * 600),
                    OrbitCache(),
                ) { firstPass.complete(Unit) }
            }
            firstPass.await()
            job.cancel()
            withContext(Dispatchers.Default) { delay(50) }
            runCatching { job.await() }.getOrNull()
        }
        assertNull("a cancelled render must not report an outcome", outcome)
    }

    @Test
    fun `the orbit cache spares a second render of the same view`() {
        val cache = OrbitCache()
        val deep = RenderRequest(
            Viewport.of("-0.743643887037151", "0.131825904205330", 1e-40), width, height, 1_500,
        )
        val renderer = FractalRenderer(parallelism = 2)
        val first = runBlocking { renderer.render(deep, FloatArray(width * height), cache) }!!
        var progressReports = 0
        val second = runBlocking {
            renderer.render(deep, FloatArray(width * height), cache, onOrbitProgress = { progressReports++ })
        }!!
        assertTrue(first.usedPerturbation)
        assertEquals(0, progressReports)
        assertArrayEquals(first.values, second.values, 0f)
    }

    @Test
    fun `a Julia frame is drawn as a Julia set, not a relabelled Mandelbrot one`() {
        val julia = FractalKind.Julia.of("-0.123", "0.745")
        val outcome = render(
            FractalRenderer(parallelism = 2),
            RenderRequest(Viewport.JULIA_HOME, width, height, 600, julia),
        )!!

        // Every filled Julia set is symmetric under a half turn about the origin,
        // which the Julia home view has in the middle of the frame. The Mandelbrot set
        // has no such symmetry, so this cannot pass by accident if the kind is ignored.
        var matched = 0
        var total = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val here = outcome.values[y * width + x].isNaN()
                val opposite = outcome.values[(height - 1 - y) * width + (width - 1 - x)].isNaN()
                if (here == opposite) matched++
                total++
            }
        }
        assertTrue("expected a half-turn symmetry, matched $matched of $total", matched > total * 0.98)

        val interior = outcome.values.count { it.isNaN() }.toDouble() / outcome.values.size
        assertTrue("the rabbit should have visible area, got $interior", interior in 0.02..0.4)
    }

    @Test
    fun `a Julia frame keeps the centre orbit and the critical orbit apart in the cache`() {
        // Panning a Julia set moves the centre, so the orbit of the centre has to be
        // recomputed - but the critical orbit depends only on c and must not be.
        val julia = FractalKind.Julia.of("-0.123", "0.745")
        val cache = OrbitCache()
        val deep = Viewport(BigDecimal("0.3"), BigDecimal("0.2"), 1.0e-20)
        val first = cache.obtain(julia, deep, 2_000)!!
        val moved = cache.obtain(julia, deep.panBy(30.0, 0.0, width, height), 2_000)!!

        assertNotSame("the centre orbit must follow the centre", first.primary, moved.primary)
        assertSame("the critical orbit depends only on c", first.rebase, moved.rebase)
    }

    @Test
    fun `rendering against a shared reference gives the same picture as rendering against the centre`() {
        // What an animation relies on: perturbation does not need the reference orbit
        // to sit in the middle of the frame, only for every pixel to be a representable
        // offset from it. That is what lets a thousand-frame zoom compute one reference
        // orbit instead of a thousand.
        val viewport = Viewport.of("-0.743643887037151", "0.131825904205330", 1.0e-20)
        // A reference a fifth of a frame off centre, carried at the same precision -
        // roughly where the destination of a zoom sits a few frames before the end.
        val elsewhere = viewport.panBy(width / 5.0, height / 7.0, width, height)
        val renderer = FractalRenderer(parallelism = 4, initialStep = 1)

        val natural = render(renderer, RenderRequest(viewport, width, height, 2_000))!!
        val shared = render(
            renderer,
            RenderRequest(viewport, width, height, 2_000, reference = elsewhere),
        )!!

        assertTrue(natural.usedPerturbation && shared.usedPerturbation)
        var differed = 0
        for (i in natural.values.indices) {
            val a = natural.values[i]
            val b = shared.values[i]
            val same = if (a.isNaN() || b.isNaN()) a.isNaN() == b.isNaN() else kotlin.math.abs(a - b) < 0.02f
            if (!same) differed++
        }
        // Not bit-identical: the two runs round differently, and near the boundary that
        // is amplified. A handful of pixels out of ten thousand is chaotic sensitivity;
        // a broken offset would move the whole frame.
        assertTrue("$differed of ${natural.values.size} pixels differed", differed < natural.values.size / 200)
    }

    @Test
    fun `a smaller buffer than the frame is refused`() {
        val error = runCatching {
            runBlocking {
                FractalRenderer().render(request(), FloatArray(10), OrbitCache())
            }
        }.exceptionOrNull()
        assertTrue("expected a clear failure, got $error", error is IllegalArgumentException)
    }
}
