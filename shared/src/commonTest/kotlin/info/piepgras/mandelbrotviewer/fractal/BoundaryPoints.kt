package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode

/**
 * Finds points on the boundary of the set to arbitrary precision, by bisecting
 * between a point that escapes and one that does not.
 *
 * Deep-zoom tests need coordinates that are genuinely interesting a hundred decimal
 * places down, and those cannot be written by hand or guessed: pad a published
 * sixteen-digit coordinate with zeros and the remaining digits put you at an
 * arbitrary spot that is just as likely to be solid colour. Bisection produces a
 * coordinate that is provably within 2^-n of the boundary, so a view framed on it
 * is guaranteed to contain both sides of the set.
 */
object BoundaryPoints {

    /** Whether c is still bounded after [maxIter] iterations, at [digits] of precision. */
    fun isInSet(re: BigDecimal, im: BigDecimal, maxIter: Int, digits: Int): Boolean {
        val orbit = ReferenceOrbitComputer.compute(
            re, im, maxIter, MathContext(digits, RoundingMode.HALF_EVEN),
        )
        return orbit != null && !orbit.escaped
    }

    /**
     * Bisects a vertical segment at [re] between an interior and an exterior point
     * until the bracket is narrower than 10^-[digits], and returns the midpoint.
     */
    fun onVerticalSegment(
        re: String,
        insideIm: String,
        outsideIm: String,
        digits: Int,
        maxIter: Int = 2_000,
    ): Pair<BigDecimal, BigDecimal> {
        val mc = MathContext(digits + 20, RoundingMode.HALF_EVEN)
        val real = BigDecimal(re)
        var inside = BigDecimal(insideIm)
        var outside = BigDecimal(outsideIm)
        require(isInSet(real, inside, maxIter, digits + 20)) { "$re + ${inside}i is not in the set" }
        require(!isInSet(real, outside, maxIter, digits + 20)) { "$re + ${outside}i is in the set" }

        // Each step halves the bracket, so log2(10) steps buy one decimal digit.
        val steps = (digits * 3.33).toInt() + 8
        repeat(steps) {
            val middle = inside.add(outside, mc).multiply(HALF, mc)
            if (isInSet(real, middle, maxIter, digits + 20)) inside = middle else outside = middle
        }
        return real to inside.add(outside, mc).multiply(HALF, mc)
    }

    // Halving is multiplying by one half: the common BigDecimal has no divide, and
    // x / 2 is always an exact decimal, so the rounded result is the same value.
    private val HALF = BigDecimal("0.5")
}
