package info.piepgras.mandelbrotviewer.fractal

import kotlin.math.ln
import kotlin.math.log2

/**
 * The two iteration kernels, and the smooth escape value they both return.
 *
 * Everything here is plain Kotlin on primitives and is called once per pixel per
 * iteration — tens of billions of times over the life of a deep zoom — so it
 * allocates nothing and returns a bare Float rather than a result object.
 */
object MandelbrotEngine {

    /**
     * Pixels are declared escaped past this magnitude rather than the textbook 2.
     * A generous radius makes the smooth escape value accurate: the normalisation
     * below is exact only in the limit, and at |z| = 2 it is visibly not.
     */
    const val ESCAPE_RADIUS = 1.0e6
    const val ESCAPE_RADIUS_SQ = ESCAPE_RADIUS * ESCAPE_RADIUS

    /**
     * The reference orbit, by contrast, stops at the textbook radius. Past |Z| = 2 an
     * orbit diverges, and a reference point with a huge |Z| would have to be cancelled
     * against an equally huge delta to describe a pixel that is still bounded — which
     * is precisely the catastrophic cancellation perturbation exists to avoid.
     */
    const val REFERENCE_ESCAPE_RADIUS_SQ = 4.0

    /**
     * Pixel offsets below this are too close to the resolution of a double for the
     * direct kernel: neighbouring pixels would round to the same coordinate and the
     * image would go blocky. Above it, the direct kernel is the faster of the two.
     */
    const val DIRECT_PIXEL_SPAN_LIMIT = 1.0e-13

    /** Marks a pixel that never escaped — the inside of the set. */
    const val INTERIOR = Float.NaN

    private val INV_LN_ESCAPE_RADIUS = 1.0 / ln(ESCAPE_RADIUS)

    /**
     * The continuous ("smooth") escape value: the integer iteration count with the
     * fractional part of the escape folded in, so bands of colour come out as
     * gradients instead of stair steps.
     *
     * `n - log2(ln|z| / ln R)` is invariant under further iteration — squaring z
     * doubles ln|z| and adds one to both terms — which is what makes it continuous
     * across the whole plane, and what lets the perturbation kernel overshoot the
     * escape radius by a few iterations after a rebase without shifting the colours.
     */
    fun smoothValue(n: Int, magnitudeSq: Double): Float {
        val logZ = 0.5 * ln(magnitudeSq)
        return (n - log2(logZ * INV_LN_ESCAPE_RADIUS)).toFloat()
    }

    /**
     * Straight double-precision iteration of z -> z^2 + c. Three multiplications per
     * iteration, which is the minimum.
     */
    fun iterateDirect(cRe: Double, cIm: Double, maxIter: Int): Float {
        if (isInMainBulb(cRe, cIm)) return INTERIOR
        var zRe = 0.0
        var zIm = 0.0
        var zReSq = 0.0
        var zImSq = 0.0
        var n = 0
        while (n < maxIter) {
            zIm = 2.0 * zRe * zIm + cIm
            zRe = zReSq - zImSq + cRe
            zReSq = zRe * zRe
            zImSq = zIm * zIm
            n++
            val magnitudeSq = zReSq + zImSq
            if (magnitudeSq > ESCAPE_RADIUS_SQ) return smoothValue(n, magnitudeSq)
        }
        return INTERIOR
    }

    /**
     * The same iteration with c held fixed and the *pixel* as the starting point,
     * which is what turns the Mandelbrot set into a Julia set.
     *
     * No cardioid shortcut here: that test describes the shape of the Mandelbrot set
     * in the c-plane and says nothing about which starting points of a given c stay
     * bounded. A Julia set has no comparable closed form, so interior pixels are paid
     * for in full.
     */
    fun iterateJuliaDirect(zRe0: Double, zIm0: Double, cRe: Double, cIm: Double, maxIter: Int): Float {
        var zRe = zRe0
        var zIm = zIm0
        var zReSq = zRe * zRe
        var zImSq = zIm * zIm
        var n = 0
        while (n < maxIter) {
            zIm = 2.0 * zRe * zIm + cIm
            zRe = zReSq - zImSq + cRe
            zReSq = zRe * zRe
            zImSq = zIm * zIm
            n++
            val magnitudeSq = zReSq + zImSq
            if (magnitudeSq > ESCAPE_RADIUS_SQ) return smoothValue(n, magnitudeSq)
        }
        return INTERIOR
    }

    /**
     * Exact membership test for the main cardioid and the period-2 bulb — the two
     * shapes that make up most of the black in a zoomed-out view.
     *
     * Those points never escape, so without this they cost the full iteration limit
     * each, and they are the majority of the pixels on the home screen. The test is
     * algebraic rather than approximate, so it cannot colour a pixel wrongly.
     */
    private fun isInMainBulb(cRe: Double, cIm: Double): Boolean {
        val imSq = cIm * cIm
        // Period-2 bulb: the disc of radius 1/4 centred on -1.
        val bulbRe = cRe + 1.0
        if (bulbRe * bulbRe + imSq < 0.0625) return true
        // Main cardioid, in the form that avoids a square root.
        val shifted = cRe - 0.25
        val q = shifted * shifted + imSq
        return q * (q + shifted) < 0.25 * imSq
    }

    /**
     * Perturbation iteration with rebasing, which is what lets this app zoom past
     * the point where doubles run out.
     *
     * Write the pixel's orbit as a reference orbit plus a small offset, z_n = Z_n + d_n,
     * with c = C + dc. Squaring gives
     *
     *     d_{n+1} = 2*Z_n*d_n + d_n^2 + dc
     *
     * which involves only the *offsets* — and offsets stay inside a double's range
     * even when the coordinates themselves need three hundred digits. Z_n is read from
     * the high-precision [orbit], computed once for the whole frame.
     *
     * The catch is that d_n can grow until z_n = Z_n + d_n is a difference of two
     * nearly-equal numbers, at which point the double result is mostly rounding error
     * — the classic perturbation "glitch", visible as blotches of wrong colour.
     * Zhuoran's rebasing fixes it outright rather than detecting it: whenever the true
     * value is smaller than the offset describing it, Z_0 = 0 is the better reference,
     * so the offset becomes the value and the reference index restarts. The identity
     * z_n = Z_0 + z_n is exact, so this is a change of bookkeeping, not an
     * approximation, and one reference orbit then suffices for the whole image.
     *
     * The rebase target is the one place the two fractals differ. Rebasing needs an
     * orbit that *starts* at zero, and for the Mandelbrot set the reference orbit is
     * already one — Z_0 is always zero there, so [rebaseOrbit] is the same object. A
     * Julia set's reference orbit starts at the centre of the view instead, so it
     * carries a second orbit: the one from zero under the same c, which is the
     * critical orbit. The identity is the same either way, and so is the code.
     *
     * [dz0Re]/[dz0Im] is the pixel's offset in the *starting point* and [dcRe]/[dcIm]
     * its offset in c. The Mandelbrot set sets the first pair to zero, a Julia set the
     * second; nothing else in the loop knows which it is drawing.
     */
    fun iteratePerturbed(
        orbit: ReferenceOrbit,
        rebaseOrbit: ReferenceOrbit,
        dz0Re: Double,
        dz0Im: Double,
        dcRe: Double,
        dcIm: Double,
        maxIter: Int,
    ): Float {
        var refRe = orbit.re
        var refIm = orbit.im
        var lastIndex = orbit.length - 1
        var dzRe = dz0Re
        var dzIm = dz0Im
        var m = 0
        var n = 0
        while (n < maxIter) {
            val zRe = refRe[m]
            val zIm = refIm[m]
            val nextDzRe = 2.0 * (zRe * dzRe - zIm * dzIm) + (dzRe * dzRe - dzIm * dzIm) + dcRe
            val nextDzIm = 2.0 * (zRe * dzIm + zIm * dzRe + dzRe * dzIm) + dcIm
            dzRe = nextDzRe
            dzIm = nextDzIm
            m++
            n++
            val fullRe = refRe[m] + dzRe
            val fullIm = refIm[m] + dzIm
            val fullMagnitudeSq = fullRe * fullRe + fullIm * fullIm
            if (fullMagnitudeSq > ESCAPE_RADIUS_SQ) return smoothValue(n, fullMagnitudeSq)
            if (fullMagnitudeSq < dzRe * dzRe + dzIm * dzIm || m == lastIndex) {
                dzRe = fullRe
                dzIm = fullIm
                m = 0
                refRe = rebaseOrbit.re
                refIm = rebaseOrbit.im
                lastIndex = rebaseOrbit.length - 1
            }
        }
        return INTERIOR
    }

    /** The Mandelbrot case: the reference orbit starts at zero, so it rebases onto itself. */
    fun iteratePerturbed(orbit: ReferenceOrbit, dcRe: Double, dcIm: Double, maxIter: Int): Float =
        iteratePerturbed(orbit, orbit, 0.0, 0.0, dcRe, dcIm, maxIter)
}
