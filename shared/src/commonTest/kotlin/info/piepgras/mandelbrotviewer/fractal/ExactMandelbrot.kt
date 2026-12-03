package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.BigDecimalZero
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode

/**
 * Iterates z -> z^2 + c entirely in [BigDecimal]: unusably slow, and correct at any
 * depth. It is the arbiter the fast kernels are checked against, because neither of
 * them can be checked against the other — the direct one runs out of precision and
 * the perturbed one is the thing under test.
 *
 * It arbitrates both fractals, since they are the same iteration with a different
 * starting point.
 */
object ExactMandelbrot {

    private val TWO = BigDecimal(2)

    fun iterate(cRe: BigDecimal, cIm: BigDecimal, maxIter: Int, digits: Int): Float =
        iterateFrom(BigDecimalZero, BigDecimalZero, cRe, cIm, maxIter, digits)

    /**
     * The same iteration started somewhere other than zero, which is what a Julia set
     * is: c fixed, the pixel as the starting point.
     */
    fun iterateFrom(
        z0Re: BigDecimal,
        z0Im: BigDecimal,
        cRe: BigDecimal,
        cIm: BigDecimal,
        maxIter: Int,
        digits: Int,
    ): Float {
        val mc = MathContext(digits, RoundingMode.HALF_EVEN)
        var zRe = z0Re.round(mc)
        var zIm = z0Im.round(mc)
        var n = 0
        while (n < maxIter) {
            val zReSq = zRe.multiply(zRe, mc)
            val zImSq = zIm.multiply(zIm, mc)
            val nextIm = zRe.multiply(zIm, mc).multiply(TWO, mc).add(cIm, mc)
            zRe = zReSq.subtract(zImSq, mc).add(cRe, mc)
            zIm = nextIm
            n++
            val magnitudeSq = zRe.multiply(zRe, mc).add(zIm.multiply(zIm, mc), mc).toDouble()
            if (magnitudeSq > MandelbrotEngine.ESCAPE_RADIUS_SQ) {
                return MandelbrotEngine.smoothValue(n, magnitudeSq)
            }
        }
        return MandelbrotEngine.INTERIOR
    }
}
