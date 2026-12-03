package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.BigDecimalZero
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JuliaEngineTest {

    /**
     * The Douady rabbit: c sits in the period-three bud of the Mandelbrot set, so its
     * Julia set is connected and has real interior — which the deep comparison needs,
     * since a frame that is entirely outside the set proves very little. Several of
     * the parameters the app ships with are just *outside* the Mandelbrot set, where
     * the Julia set is a dust with no interior at all.
     */
    private val rabbit = FractalKind.Julia.of("-0.123", "0.745")

    @Test
    fun `the Julia set of c = 0 is exactly the unit disc`() {
        // The one Julia set with a closed form: z -> z^2 leaves the unit disc
        // invariant, everything inside spirals to zero and everything outside runs
        // away. Anything but a disc here means the kernel has the roles of z and c
        // the wrong way round.
        var checked = 0
        var re = -1.6
        while (re <= 1.6) {
            var im = -1.6
            while (im <= 1.6) {
                val radius = kotlin.math.hypot(re, im)
                // Skip a band around the boundary itself, where the iteration count
                // rather than the geometry decides the answer.
                if (abs(radius - 1.0) > 0.02) {
                    val value = MandelbrotEngine.iterateJuliaDirect(re, im, 0.0, 0.0, 5_000)
                    assertEquals(radius < 1.0, value.isNaN(), "at $re + ${im}i (r=$radius)")
                    checked++
                }
                im += 0.02
            }
            re += 0.02
        }
        assertTrue(checked > 20_000, "expected a dense sweep, checked $checked")
    }

    @Test
    fun `a Julia set has the symmetry of its formula`() {
        // z and -z square to the same thing, so every filled Julia set is symmetric
        // under a half turn about the origin. It is free to check and catches a sign
        // or an axis swapped anywhere in the kernel. Checked on the dragon, whose c
        // lies just outside the Mandelbrot set, so the dust case is covered too.
        var re = -1.5
        while (re <= 1.5) {
            var im = -1.5
            while (im <= 1.5) {
                val here = MandelbrotEngine.iterateJuliaDirect(re, im, -0.8, 0.156, 2_000)
                val opposite = MandelbrotEngine.iterateJuliaDirect(-re, -im, -0.8, 0.156, 2_000)
                assertEquals(here.isNaN(), opposite.isNaN(), "$re + ${im}i")
                if (!here.isNaN()) assertEquals(here, opposite, absoluteTolerance = 1e-4f)
                im += 0.037
            }
            re += 0.037
        }
    }

    @Test
    fun `a parameter outside the Mandelbrot set makes dust - one inside makes a solid`() {
        // The defining relationship between the two fractals: the Julia set of c is
        // connected exactly when c is in the Mandelbrot set. Measured crudely, as the
        // share of the frame that never escapes.
        val inside = interiorFraction(rabbit)
        val outside = interiorFraction(FractalKind.Julia.of("0.4", "0.4"))
        assertTrue(inside > 0.05, "a connected Julia set should have area, got $inside")
        assertEquals(0.0, outside, absoluteTolerance = 1e-9, message = "dust has no area")
    }

    @Test
    fun `the perturbed kernel agrees with the direct one where both are valid`() {
        // At this scale doubles are still exact enough for the direct kernel, so the
        // two must produce the same picture - which is what makes it safe for the
        // renderer to switch between them on the pixel span alone.
        val viewport = Viewport(BigDecimal("0.1"), BigDecimal("0.2"), 0.05)
        val agreement = compareWithDirect(viewport, size = 24, maxIter = 3_000)

        assertTrue(agreement.compared > 100, "expected escaping pixels to compare, got ${agreement.compared}")
        // Not every last pixel: the two kernels round differently, and a pixel that
        // takes eight hundred iterations to escape is close enough to the boundary
        // that the last bit of a double decides when. That is chaotic sensitivity in
        // the set, the same effect the deep Mandelbrot comparison allows for, and it
        // is a handful of pixels out of hundreds rather than a blotch.
        assertTrue(
            agreement.mismatches <= agreement.compared / 50,
            "${agreement.mismatches} of ${agreement.compared} pixels differed",
        )
    }

    @Test
    fun `perturbation reproduces exact arithmetic deep inside a Julia set`() {
        // The deep path for Julia sets, checked the only way it can be: against full
        // BigDecimal iteration. The viewport is forty decades below what a double can
        // address, straddling the boundary so that both classifications occur.
        val viewport = boundaryViewport(span = 1.0e-40)
        val result = compareWithExact(viewport, size = 7, maxIter = BOUNDARY_MAX_ITER, digits = 70)

        assertTrue(viewport.pixelSpan(7, 7) < MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT, "expected the deep kernel to be in use")
        assertEquals(0, result.classificationMismatches, "interior/exterior must never differ")
        assertEquals(0, result.valueMismatches, "escape values must match")
        assertTrue(result.compared > 5, "expected escaping pixels to compare")
        // A frame of one flat colour would satisfy everything above and mean nothing:
        // the boundary has to actually be in shot.
        assertTrue(result.distinctValues > 5, "expected structure in the frame, got ${result.distinctValues}")
    }

    @Test
    fun `rebasing onto an orbit that starts at zero reproduces plain iteration exactly`() {
        // The identity rebasing rests on, tested on its own rather than hoped for.
        //
        // Hand the kernel a reference orbit two entries long - 0 and c, which is the
        // start of the critical orbit and nothing more - and it has to rebase on every
        // single iteration. Each of those iterations then reduces to d -> d^2 + c with
        // the reference contributing zero, which is the direct kernel's arithmetic in
        // the same order, so the two must agree bit for bit. If the rebase were not an
        // exact change of bookkeeping, this is where it would show.
        val cRe = rabbit.cRe.toDouble()
        val cIm = rabbit.cIm.toDouble()
        val stub = ReferenceOrbit(
            doubleArrayOf(0.0, cRe), doubleArrayOf(0.0, cIm), length = 2, escaped = false,
        )
        var compared = 0
        for (y in -20..20) {
            for (x in -20..20) {
                val zRe = x * 0.08
                val zIm = y * 0.08
                assertEquals(
                    MandelbrotEngine.iterateJuliaDirect(zRe, zIm, cRe, cIm, 400),
                    MandelbrotEngine.iteratePerturbed(stub, stub, zRe, zIm, 0.0, 0.0, 400),
                    "at $zRe + ${zIm}i",
                )
                compared++
            }
        }
        assertEquals(41 * 41, compared)
    }

    @Test
    fun `a Julia frame rebases onto the critical orbit - not the orbit of its centre`() {
        // The one thing about the Julia deep path that is not obvious. Rebasing
        // replaces the offset with the whole value and restarts the reference at index
        // zero, which is only an identity if the reference orbit *starts* at zero. A
        // Mandelbrot reference orbit does; a Julia one starts at the centre of the
        // view, so a second orbit - the critical one, from zero under the same c - is
        // what it rebases onto.
        val viewport = Viewport(BigDecimal("0.6"), BigDecimal("0.3"), 3.0)
        val orbits = orbitsFor(rabbit, viewport, 2_000)
        assertEquals(0.6, orbits.primary.re[0], absoluteTolerance = 1e-12, message = "the reference orbit starts at the centre")
        assertEquals(0.3, orbits.primary.im[0], absoluteTolerance = 1e-12)
        assertEquals(0.0, orbits.rebase.re[0], absoluteTolerance = 0.0, message = "the rebase orbit is the critical one")
        assertEquals(0.0, orbits.rebase.im[0], absoluteTolerance = 0.0)

        // Offsets here are of order one, so rebasing fires all over the frame. The
        // careless port - rebasing onto the centre orbit, as the Mandelbrot code can
        // afford to - then corrupts every rebased pixel by the centre coordinate.
        val correct = compareWithDirect(viewport, size = 40, maxIter = 2_000)
        val naive = compareWithDirect(viewport, size = 40, maxIter = 2_000, rebaseOntoCentre = true)
        assertTrue(correct.compared > 400, "expected pixels to compare")
        assertTrue(
            naive.mismatches > 20 * correct.mismatches + 10,
            "rebasing onto the centre orbit should break the picture, but it did not",
        )
    }

    @Test
    fun `a Julia view whose centre escapes at once still terminates`() {
        // Far outside the set the centre's orbit is two entries long, so every pixel
        // falls straight through to the critical orbit and rebases from there. It must
        // escape rather than hang or run off the end of an array.
        val viewport = Viewport(BigDecimal("3"), BigDecimal("3"), 1.0e-40)
        val maxIter = 1_000
        val orbits = orbitsFor(rabbit, viewport, maxIter)
        val pixelSpan = viewport.pixelSpan(8, 8)
        var escaped = 0
        for (y in 0 until 8) {
            val dIm = -(y - 4 + 0.5) * pixelSpan
            for (x in 0 until 8) {
                val dRe = (x - 4 + 0.5) * pixelSpan
                val value = MandelbrotEngine.iteratePerturbed(
                    orbits.primary, orbits.rebase, dRe, dIm, 0.0, 0.0, maxIter,
                )
                assertFalse(value.isNaN(), "empty space should escape")
                escaped++
            }
        }
        assertEquals(64, escaped)
    }

    @Test
    fun `the Mandelbrot kernel is unchanged by the generalisation`() {
        // The two-argument form must still be exactly the old behaviour: same orbit
        // for reference and rebase, no starting offset.
        val viewport = Viewport.of("-0.743643887037151", "0.131825904205330", 1.0e-20)
        val maxIter = 2_000
        val orbit = ReferenceOrbitComputer.compute(
            viewport.centerRe, viewport.centerIm, maxIter, viewport.mathContext,
        )!!
        val pixelSpan = viewport.pixelSpan(16, 16)
        for (y in 0 until 16) {
            val dIm = -(y - 8 + 0.5) * pixelSpan
            for (x in 0 until 16) {
                val dRe = (x - 8 + 0.5) * pixelSpan
                assertEquals(
                    MandelbrotEngine.iteratePerturbed(orbit, dRe, dIm, maxIter),
                    MandelbrotEngine.iteratePerturbed(orbit, orbit, 0.0, 0.0, dRe, dIm, maxIter),
                )
            }
        }
    }

    // ---- helpers --------------------------------------------------------------

    private fun orbitsFor(kind: FractalKind.Julia, viewport: Viewport, maxIter: Int) =
        OrbitCache().obtain(kind, viewport, maxIter)!!

    private fun interiorFraction(kind: FractalKind.Julia): Double {
        val cRe = kind.cRe.toDouble()
        val cIm = kind.cIm.toDouble()
        var interior = 0
        var total = 0
        var re = -1.6
        while (re <= 1.6) {
            var im = -1.6
            while (im <= 1.6) {
                if (MandelbrotEngine.iterateJuliaDirect(re, im, cRe, cIm, 2_000).isNaN()) interior++
                total++
                im += 0.02
            }
            re += 0.02
        }
        return interior.toDouble() / total
    }

    /**
     * A viewport of the given span centred on the boundary of the rabbit's Julia set.
     *
     * Found rather than written down, and found in [BigDecimal]: a boundary point
     * located to sixteen digits is nowhere near the boundary at a span of 1e-40, and a
     * frame that is entirely interior or entirely exterior would compare two kernels
     * on a picture with nothing in it.
     */
    private fun boundaryViewport(span: Double): Viewport {
        val mc = MathContext(80, RoundingMode.HALF_EVEN)
        // Halving by multiplying by one half: the exact result is the same as dividing
        // by two, rounded to the same context, and the common BigDecimal has no divide.
        val half = BigDecimal("0.5")
        // Zero is in the filled set (c is in the Mandelbrot set, so its critical orbit
        // is bounded) and 2 is outside it, so the segment between them crosses the
        // boundary.
        var inside = BigDecimalZero
        var outside = BigDecimal(2)
        repeat(BOUNDARY_STEPS) {
            val middle = inside.add(outside, mc).multiply(half, mc)
            if (isInside(middle)) inside = middle else outside = middle
        }
        return Viewport(inside.add(outside, mc).multiply(half, mc), BigDecimalZero, span)
    }

    private fun isInside(re: BigDecimal): Boolean = ExactMandelbrot.iterateFrom(
        re, BigDecimalZero, rabbit.cRe, rabbit.cIm, BOUNDARY_MAX_ITER, 80,
    ).isNaN()

    private class Comparison(
        val compared: Int,
        val interior: Int,
        val classificationMismatches: Int,
        val valueMismatches: Int,
        val distinctValues: Int,
    )

    private class Agreement(val compared: Int, val mismatches: Int)

    /** Perturbed against the plain double kernel, over a frame shallow enough for both. */
    private fun compareWithDirect(
        viewport: Viewport,
        size: Int,
        maxIter: Int,
        rebaseOntoCentre: Boolean = false,
    ): Agreement {
        val orbits = orbitsFor(rabbit, viewport, maxIter)
        val rebase = if (rebaseOntoCentre) orbits.primary else orbits.rebase
        val pixelSpan = viewport.pixelSpan(size, size)
        val centerRe = viewport.centerRe.toDouble()
        val centerIm = viewport.centerIm.toDouble()
        val cRe = rabbit.cRe.toDouble()
        val cIm = rabbit.cIm.toDouble()
        var compared = 0
        var mismatches = 0
        for (y in 0 until size) {
            val dIm = -(y - size / 2.0 + 0.5) * pixelSpan
            for (x in 0 until size) {
                val dRe = (x - size / 2.0 + 0.5) * pixelSpan
                val direct = MandelbrotEngine.iterateJuliaDirect(
                    centerRe + dRe, centerIm + dIm, cRe, cIm, maxIter,
                )
                val perturbed = MandelbrotEngine.iteratePerturbed(
                    orbits.primary, rebase, dRe, dIm, 0.0, 0.0, maxIter,
                )
                compared++
                val agrees = if (direct.isNaN() || perturbed.isNaN()) {
                    direct.isNaN() == perturbed.isNaN()
                } else {
                    abs(direct - perturbed) <= 0.02f
                }
                if (!agrees) mismatches++
            }
        }
        return Agreement(compared, mismatches)
    }

    private fun compareWithExact(
        viewport: Viewport,
        size: Int,
        maxIter: Int,
        digits: Int,
        rebaseOntoCentre: Boolean = false,
    ): Comparison {
        val pixelSpan = viewport.pixelSpan(size, size)
        val orbits = orbitsFor(rabbit, viewport, maxIter)
        val rebase = if (rebaseOntoCentre) orbits.primary else orbits.rebase
        val mc = viewport.mathContext
        var compared = 0
        var interior = 0
        var classificationMismatches = 0
        var valueMismatches = 0
        val distinct = mutableSetOf<Int>()
        for (y in 0 until size) {
            val dIm = -(y - size / 2.0 + 0.5) * pixelSpan
            for (x in 0 until size) {
                val dRe = (x - size / 2.0 + 0.5) * pixelSpan
                val exact = ExactMandelbrot.iterateFrom(
                    viewport.centerRe.add(BigDecimal(dRe), mc),
                    viewport.centerIm.add(BigDecimal(dIm), mc),
                    rabbit.cRe,
                    rabbit.cIm,
                    maxIter,
                    digits,
                )
                val perturbed = MandelbrotEngine.iteratePerturbed(
                    orbits.primary, rebase, dRe, dIm, 0.0, 0.0, maxIter,
                )
                when {
                    exact.isNaN() != perturbed.isNaN() -> classificationMismatches++
                    exact.isNaN() -> interior++
                    else -> {
                        compared++
                        distinct += exact.toInt()
                        if (abs(exact - perturbed) > 0.02f) valueMismatches++
                    }
                }
            }
        }
        return Comparison(compared, interior, classificationMismatches, valueMismatches, distinct.size)
    }

    private companion object {
        /** Halvings of the segment 0..2, which places the boundary to about 1e-45. */
        const val BOUNDARY_STEPS = 150

        /**
         * The cut-off both the search and the comparison use. It has to be the same
         * number in both: "interior" at this depth means "had not escaped yet", and
         * comparing two kernels that disagree about when to stop would prove nothing.
         */
        const val BOUNDARY_MAX_ITER = 3_000
    }
}
