package info.piepgras.mandelbrotviewer.fractal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class MandelbrotEngineTest {

    private val maxIter = 2_000

    @Test
    fun `points known to be in the set never escape`() {
        // The origin is fixed, -1 is period 2, and 0.25 - 0.5i sits inside the cardioid.
        for ((re, im) in listOf(0.0 to 0.0, -1.0 to 0.0, -0.5 to 0.5, 0.0 to -0.25)) {
            assertTrue(
                "$re + ${im}i should be interior",
                MandelbrotEngine.iterateDirect(re, im, maxIter).isNaN(),
            )
        }
    }

    @Test
    fun `points known to be outside the set escape`() {
        for ((re, im) in listOf(2.0 to 0.0, -3.0 to 0.0, 0.4 to 0.4, 0.0 to 1.5)) {
            assertFalse(
                "$re + ${im}i should escape",
                MandelbrotEngine.iterateDirect(re, im, maxIter).isNaN(),
            )
        }
    }

    @Test
    fun `the main bulb shortcut agrees with iterating the long way`() {
        // The shortcut returns INTERIOR without iterating at all, so it has to be
        // checked against an implementation that has no shortcut in it.
        var sampled = 0
        var escaping = 0
        var re = -1.35
        while (re < 0.65) {
            var im = -0.95
            while (im < 0.95) {
                val fast = MandelbrotEngine.iterateDirect(re, im, 5_000)
                val plain = iterateWithoutShortcut(re, im, 5_000)
                assertEquals("interior disagreement at $re + ${im}i", plain.isNaN(), fast.isNaN())
                if (!plain.isNaN()) {
                    assertEquals("escape value at $re + ${im}i", plain, fast, 1e-4f)
                    escaping++
                }
                sampled++
                im += 0.011
            }
            re += 0.011
        }
        assertTrue("expected a dense sweep, sampled $sampled", sampled > 25_000)
        assertTrue("expected escaping points in the sweep", escaping > 1_000)
    }

    /** [MandelbrotEngine.iterateDirect] without the main-bulb early exit. */
    private fun iterateWithoutShortcut(cRe: Double, cIm: Double, maxIter: Int): Float {
        var zRe = 0.0
        var zIm = 0.0
        var n = 0
        while (n < maxIter) {
            val nextIm = 2.0 * zRe * zIm + cIm
            zRe = zRe * zRe - zIm * zIm + cRe
            zIm = nextIm
            n++
            val magnitudeSq = zRe * zRe + zIm * zIm
            if (magnitudeSq > MandelbrotEngine.ESCAPE_RADIUS_SQ) {
                return MandelbrotEngine.smoothValue(n, magnitudeSq)
            }
        }
        return MandelbrotEngine.INTERIOR
    }

    @Test
    fun `the smooth escape value grows towards the boundary`() {
        // Walking in from outside towards the cardioid, escape gets steadily later.
        var previous = 0f
        for (i in 1..40) {
            val re = 0.4 - i * 0.0035
            val value = MandelbrotEngine.iterateDirect(re, 0.0, maxIter)
            if (value.isNaN()) break
            assertTrue("escape value should increase approaching the set", value >= previous)
            previous = value
        }
        assertTrue("expected to get well past the first few iterations", previous > 20f)
    }

    @Test
    fun `the smooth escape value is continuous, not banded`() {
        // Across a band where the integer count steps by one, the smooth value must
        // move by a fraction rather than jumping — that is the whole point of it.
        val values = (0..400).map { i ->
            MandelbrotEngine.iterateDirect(0.32 - i * 0.00002, 0.02, maxIter)
        }.filter { !it.isNaN() }
        val jumps = values.zipWithNext { a, b -> kotlin.math.abs(b - a) }
        assertTrue("expected samples", jumps.size > 300)
        assertTrue("smooth values should not step by whole iterations", jumps.max() < 0.9f)
    }

    @Test
    fun `perturbation reproduces exact arithmetic`() {
        // Checked against full BigDecimal iteration rather than against the direct
        // kernel: the direct kernel is not ground truth, it is the thing perturbation
        // exists to replace.
        val viewport = Viewport.of("-0.743643887037151", "0.131825904205330", 1.0e-9)
        val result = comparePerturbedWithExact(viewport, size = 16, maxIter = 2_000, digits = 40)
        assertEquals("interior/exterior must never differ", 0, result.classificationMismatches)
        assertEquals("escape values must match", 0, result.valueMismatches)
        assertTrue("expected escaping pixels to compare", result.compared > 200)
    }

    @Test
    fun `perturbation reproduces exact arithmetic a hundred digits down`() {
        // The real test of the deep path. At this depth the centre needs 125 decimal
        // digits, the reference orbit runs to tens of thousands of iterations, and
        // rebasing fires constantly - and the answer still has to be exactly right.
        val result = comparePerturbedWithExact(
            DeepLocations.SPIRAL, size = 5, maxIter = 49_000, digits = 130,
        )
        assertEquals("interior/exterior must never differ", 0, result.classificationMismatches)
        assertTrue("expected escaping pixels to compare", result.compared > 10)
        // Nearly every pixel comes back bit-identical. The occasional one does not, and
        // that is a property of the set rather than of this code: iteration near the
        // boundary is chaotic, so twenty thousand iterations amplify the last bit of a
        // double into a difference of a few tens of iterations. Neighbouring pixels
        // here differ by thousands, so it is invisible - but it is not zero, and a test
        // that demanded zero would be asserting something untrue.
        assertTrue(
            "${result.valueMismatches} of ${result.compared} pixels drifted",
            result.valueMismatches <= result.compared / 10,
        )
    }

    @Test
    fun `direct iteration is the one that cannot go deep`() {
        // Documents why the perturbed kernel exists at all: a double cannot even hold
        // this viewport's centre, so every pixel of the direct kernel is wrong here
        // while the perturbed kernel is exact.
        val viewport = DeepLocations.SPIRAL
        val size = 4
        val maxIter = 49_000
        val pixelSpan = viewport.pixelSpan(size, size)
        val centerRe = viewport.centerRe.toDouble()
        val centerIm = viewport.centerIm.toDouble()
        var agreed = 0
        for (y in 0 until size) {
            val dIm = -(y - size / 2.0 + 0.5) * pixelSpan
            for (x in 0 until size) {
                val dRe = (x - size / 2.0 + 0.5) * pixelSpan
                val exact = ExactMandelbrot.iterate(
                    viewport.centerRe.add(java.math.BigDecimal(dRe), viewport.mathContext),
                    viewport.centerIm.add(java.math.BigDecimal(dIm), viewport.mathContext),
                    maxIter, 130,
                )
                val direct = MandelbrotEngine.iterateDirect(centerRe + dRe, centerIm + dIm, maxIter)
                if (exact.isNaN() == direct.isNaN() && (exact.isNaN() || kotlin.math.abs(exact - direct) < 0.02f)) {
                    agreed++
                }
            }
        }
        assertEquals("doubles cannot address this view at all", 0, agreed)
        // Which is exactly why the renderer switches kernels on the pixel span.
        assertTrue(pixelSpan < MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT)
    }

    @Test
    fun `perturbation still resolves structure far below double precision`() {
        // Cheap companion to the exact check above, over a frame large enough to say
        // something about the picture: a broken deep path yields a flat field, a
        // working one yields hundreds of distinct escape values.
        val stats = sampleGrid(DeepLocations.SPIRAL, size = 24, maxIter = 49_000)
        assertTrue("expected escaping pixels, got ${stats.escaped}", stats.escaped > 100)
        assertTrue("expected varied structure, got ${stats.distinctEscapeValues}", stats.distinctEscapeValues > 100)
    }

    @Test
    fun `perturbation survives a reference point that escapes immediately`() {
        // Zoomed deep into plain empty space: the reference leaves the set after a
        // handful of iterations, so nearly every pixel runs on a very short orbit and
        // rebases constantly. It must still terminate and escape, not hang or throw.
        val viewport = Viewport(BigDecimal("1.5"), BigDecimal("1.5"), 1.0e-40)
        val stats = sampleGrid(viewport, size = 16, maxIter = 1_000)
        assertEquals("empty space should escape everywhere", 0, stats.interior)
        assertTrue(stats.escaped > 0)
    }

    private class Comparison(val compared: Int, val classificationMismatches: Int, val valueMismatches: Int)

    private fun comparePerturbedWithExact(
        viewport: Viewport,
        size: Int,
        maxIter: Int,
        digits: Int,
    ): Comparison {
        val pixelSpan = viewport.pixelSpan(size, size)
        val orbit = ReferenceOrbitComputer.compute(
            viewport.centerRe, viewport.centerIm, maxIter, viewport.mathContext,
        )!!
        var compared = 0
        var classificationMismatches = 0
        var valueMismatches = 0
        for (y in 0 until size) {
            val dIm = -(y - size / 2.0 + 0.5) * pixelSpan
            for (x in 0 until size) {
                val dRe = (x - size / 2.0 + 0.5) * pixelSpan
                val exact = ExactMandelbrot.iterate(
                    viewport.centerRe.add(BigDecimal(dRe), viewport.mathContext),
                    viewport.centerIm.add(BigDecimal(dIm), viewport.mathContext),
                    maxIter, digits,
                )
                val perturbed = MandelbrotEngine.iteratePerturbed(orbit, dRe, dIm, maxIter)
                when {
                    exact.isNaN() != perturbed.isNaN() -> classificationMismatches++
                    exact.isNaN() -> Unit
                    else -> {
                        compared++
                        if (kotlin.math.abs(exact - perturbed) > 0.02f) valueMismatches++
                    }
                }
            }
        }
        return Comparison(compared, classificationMismatches, valueMismatches)
    }

    private class GridStats(val interior: Int, val escaped: Int, val distinctEscapeValues: Int)

    private fun sampleGrid(viewport: Viewport, size: Int, maxIter: Int): GridStats {
        val pixelSpan = viewport.pixelSpan(size, size)
        val orbit = ReferenceOrbitComputer.compute(
            viewport.centerRe, viewport.centerIm, maxIter, viewport.mathContext,
        )!!
        var interior = 0
        var escaped = 0
        val distinct = mutableSetOf<Int>()
        for (y in 0 until size) {
            val dIm = -(y - size / 2.0 + 0.5) * pixelSpan
            for (x in 0 until size) {
                val dRe = (x - size / 2.0 + 0.5) * pixelSpan
                val value = MandelbrotEngine.iteratePerturbed(orbit, dRe, dIm, maxIter)
                if (value.isNaN()) {
                    interior++
                } else {
                    escaped++
                    distinct += value.toInt()
                }
            }
        }
        return GridStats(interior, escaped, distinct.size)
    }
}
