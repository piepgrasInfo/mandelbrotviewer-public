package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.BigDecimalZero
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode
import info.piepgras.mandelbrotviewer.formatUS
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * The region of the complex plane currently on screen.
 *
 * The centre is a [BigDecimal] because that is the one quantity a double cannot
 * carry: at magnification 1e40 the interesting coordinate differs from -0.75 in
 * the fortieth decimal place, and a double holds sixteen. The *offsets* from the
 * centre stay doubles throughout — that is the whole premise of perturbation
 * rendering, and it is why [span] can be a plain double.
 *
 * [span] is the extent of the shorter screen edge in complex-plane units, so the
 * same viewport frames the same thing in portrait and in landscape, and an export
 * at a different resolution shows exactly the region that was on screen.
 */
class Viewport(
    centerRe: BigDecimal,
    centerIm: BigDecimal,
    span: Double,
) {
    val span: Double = span.coerceIn(MIN_SPAN, MAX_SPAN)

    /** Digits of precision the centre is carried at: enough to place a pixel, plus guard digits. */
    val decimalDigits: Int =
        max(MIN_DIGITS, ceil(-log10(this.span)).toInt() + GUARD_DIGITS)

    val mathContext: MathContext = MathContext(decimalDigits, RoundingMode.HALF_EVEN)

    val centerRe: BigDecimal = centerRe.round(mathContext)
    val centerIm: BigDecimal = centerIm.round(mathContext)

    /** 1.0 in the home view, 1e40 when the home view has been magnified 1e40 times. */
    val magnification: Double get() = HOME_SPAN / span

    /** True when zooming in further would push pixel offsets below what a double can hold. */
    val atMaxZoom: Boolean get() = span <= MIN_SPAN
    val atMinZoom: Boolean get() = span >= MAX_SPAN

    /** Complex-plane distance between neighbouring pixels. */
    fun pixelSpan(widthPx: Int, heightPx: Int): Double = span / min(widthPx, heightPx)

    /**
     * Offset of a pixel centre from [centerRe]/[centerIm]. Pixel (0,0) is top left and
     * the imaginary axis points up, hence the negated y.
     */
    fun deltaRe(x: Double, widthPx: Int, heightPx: Int): Double =
        (x - widthPx / 2.0 + 0.5) * pixelSpan(widthPx, heightPx)

    fun deltaIm(y: Double, widthPx: Int, heightPx: Int): Double =
        -(y - heightPx / 2.0 + 0.5) * pixelSpan(widthPx, heightPx)

    /** The full-precision complex coordinate under a pixel, for display and for bookmarks. */
    fun complexAt(x: Double, y: Double, widthPx: Int, heightPx: Int): Pair<BigDecimal, BigDecimal> =
        centerRe.add(BigDecimal(deltaRe(x, widthPx, heightPx)), mathContext) to
            centerIm.add(BigDecimal(deltaIm(y, widthPx, heightPx)), mathContext)

    /**
     * Drags the image with the finger: a rightward drag reveals what was to the left,
     * so the centre moves the other way.
     */
    fun panBy(dxPixels: Double, dyPixels: Double, widthPx: Int, heightPx: Int): Viewport {
        val ps = pixelSpan(widthPx, heightPx)
        return Viewport(
            centerRe.subtract(BigDecimal(dxPixels * ps), mathContext),
            centerIm.add(BigDecimal(dyPixels * ps), mathContext),
            span,
        )
    }

    /**
     * Scales by [factor] about a screen point, keeping the complex number under that
     * point exactly where it is — which is what makes a pinch feel anchored to the
     * fingers rather than to the middle of the screen.
     */
    fun zoomBy(factor: Double, pivotX: Double, pivotY: Double, widthPx: Int, heightPx: Int): Viewport {
        if (factor <= 0.0 || !factor.isFinite()) return this
        val newSpan = (span / factor).coerceIn(MIN_SPAN, MAX_SPAN)
        val minEdge = min(widthPx, heightPx)
        val shift = span / minEdge - newSpan / minEdge
        // The precision needed grows as we zoom in, so round at the finer of the two.
        val mc = MathContext(
            max(decimalDigits, max(MIN_DIGITS, ceil(-log10(newSpan)).toInt() + GUARD_DIGITS)),
            RoundingMode.HALF_EVEN,
        )
        // The +0.5 is the same pixel-centre convention deltaRe/deltaIm use. Without it
        // the anchored point drifts by half a pixel per zoom step, measured at the
        // scale *before* the step - which on the very first step is half a pixel of a
        // view three units wide.
        return Viewport(
            centerRe.add(BigDecimal((pivotX - widthPx / 2.0 + 0.5) * shift), mc),
            centerIm.subtract(BigDecimal((pivotY - heightPx / 2.0 + 0.5) * shift), mc),
            newSpan,
        )
    }

    fun withSpan(newSpan: Double): Viewport = Viewport(centerRe, centerIm, newSpan)

    /**
     * Where the centre of [other] lands on this viewport's screen, in pixels from the
     * screen centre. Used to transform an already-rendered frame while a new one is
     * still being computed.
     */
    fun offsetOfCenterOf(other: Viewport, widthPx: Int, heightPx: Int): Pair<Double, Double> {
        val ps = pixelSpan(widthPx, heightPx)
        val dRe = other.centerRe.subtract(centerRe, mathContext).toDouble() / ps
        val dIm = other.centerIm.subtract(centerIm, mathContext).toDouble() / ps
        return dRe to -dIm
    }

    /** A short, human-readable magnification, e.g. "1.0x", "4.2e12x". */
    fun formatMagnification(): String {
        val m = magnification
        return when {
            m < 10_000 -> formatUS("%.1fx", m)
            else -> {
                val exponent = log10(m).toInt()
                val mantissa = m / 10.0.pow(exponent.toDouble())
                formatUS("%.2fe%dx", mantissa, exponent)
            }
        }
    }

    /**
     * The centre, trimmed to the digits that are actually meaningful at this zoom.
     *
     * Note this is *not* [MIN_DIGITS]: that is the floor on the precision the
     * arithmetic is carried at, which is deliberately generous, and showing thirty
     * decimal places of a viewport two times magnified is noise.
     */
    fun formatCenter(): Pair<String, String> {
        val digits = max(DISPLAY_MIN_DIGITS, ceil(-log10(span)).toInt() + 3)
        return format(centerRe, digits) to format(centerIm, digits)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Viewport) return false
        // BigDecimal.equals is scale-sensitive (1.0 != 1.00) and would report two
        // identical viewports as different, re-rendering for nothing.
        return span == other.span &&
            centerRe.compareTo(other.centerRe) == 0 &&
            centerIm.compareTo(other.centerIm) == 0
    }

    override fun hashCode(): Int {
        var result = span.hashCode()
        result = 31 * result + centerRe.stripTrailingZeros().hashCode()
        result = 31 * result + centerIm.stripTrailingZeros().hashCode()
        return result
    }

    override fun toString(): String {
        val (re, im) = formatCenter()
        return "Viewport($re, $im, span=$span, ${formatMagnification()})"
    }

    companion object {
        /** The span of the home view: the whole set with a little air around it. */
        const val HOME_SPAN = 3.2

        /** Zoomed out far enough to see the set is finite; further is just empty space. */
        const val MAX_SPAN = 8.0

        /**
         * The floor on the zoom. Pixel offsets are doubles, and the smallest normal
         * double is ~2.2e-308; at a span of 1e-295 a pixel offset on a large display
         * is still around 1e-298, comfortably normal. Below that the offsets go
         * subnormal, lose precision and the image would quietly degrade.
         */
        const val MIN_SPAN = 1.0e-295

        private const val MIN_DIGITS = 30

        /** Decimals worth showing in the home view; more arrive as the zoom deepens. */
        private const val DISPLAY_MIN_DIGITS = 3
        private const val GUARD_DIGITS = 24

        val HOME = Viewport(BigDecimal("-0.6"), BigDecimalZero, HOME_SPAN)

        /**
         * The view a Julia set opens on: the origin, at the same span as the home view
         * so a Julia set also starts at exactly 1.0x.
         *
         * A filled Julia set lies inside the disc of radius two, and the ones that
         * reach that far — the dendrites near c = -2 — reach along an axis, which the
         * longer screen edge covers.
         */
        val JULIA_HOME = Viewport(BigDecimalZero, BigDecimalZero, HOME_SPAN)

        fun of(centerRe: String, centerIm: String, span: Double): Viewport =
            Viewport(BigDecimal(centerRe), BigDecimal(centerIm), span)

        private fun format(value: BigDecimal, digits: Int): String =
            value.setScale(digits, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()
    }
}
