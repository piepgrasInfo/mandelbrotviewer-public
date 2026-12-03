package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/** How the frames are spaced along the path. */
enum class ZoomEasing {
    /** Constant zoom rate: the magnification is multiplied by the same factor every frame. */
    LINEAR,

    /** Starts and finishes at rest, which reads better as a piece of film. */
    SMOOTH,
}

/**
 * The sequence of viewports between two views.
 *
 * Two things here are not the obvious thing, and both of them are what makes the
 * result look like a zoom rather than a slide show.
 *
 * **The span moves exponentially.** Interpolating it linearly would spend the whole
 * animation in the first factor of two and then cross ninety orders of magnitude in
 * the last few frames. What the eye reads as a steady zoom is a constant *ratio* per
 * frame, so it is ln(span) that is interpolated.
 *
 * **The centre does not move linearly.** If it did, the destination would drift off
 * the screen and come back: the view shrinks exponentially while the centre crawls,
 * so the target's distance from the middle, measured in screen widths, would explode
 * in the middle of the animation. Instead the centre is placed so the destination's
 * offset *on screen* shrinks linearly to zero — solve
 *
 *     (c1 - c(t)) / span(t) = (1 - t) * (c1 - c0) / span(0)
 *
 * for c(t): the centre sits `(1-t)e^{-At}` of the way back from the destination,
 * with A = ln(span0/span1). The target then travels smoothly from wherever it started
 * on screen to the middle, and is in frame for every frame in between.
 *
 * Zooming out is that path run backwards, and each direction is written anchored on
 * its deeper end — the end where a pixel is small enough for the arithmetic to show.
 */
class ZoomPath(
    val start: Viewport,
    val end: Viewport,
    val frameCount: Int,
    val easing: ZoomEasing = ZoomEasing.SMOOTH,
) {
    init {
        require(frameCount >= 1) { "an animation needs at least one frame, got $frameCount" }
    }

    /** ln(startSpan / endSpan): positive when the animation zooms in. */
    private val exponent = ln(start.span) - ln(end.span)
    private val logStart = ln(start.span)

    private val mathContext = MathContext(
        max(start.decimalDigits, end.decimalDigits),
        RoundingMode.HALF_EVEN,
    )
    private val deltaRe = end.centerRe.subtract(start.centerRe, mathContext)
    private val deltaIm = end.centerIm.subtract(start.centerIm, mathContext)

    /**
     * The deeper of the two views — the one whose reference orbit is long enough and
     * precise enough to render every frame of the path. See [RenderRequest.reference].
     */
    val reference: Viewport get() = if (end.span <= start.span) end else start

    /** Magnification factor between the two ends, e.g. 1e100 for a hundred-decade zoom. */
    val magnificationRatio: Double get() = start.span / end.span

    fun viewportAt(frame: Int): Viewport {
        // The ends are returned as given rather than reconstructed: exp(ln(span)) is
        // not exactly span, and an animation that does not begin on the view the user
        // chose is a bug they would see in the first frame.
        if (frame >= frameCount - 1) return end
        if (frame <= 0) return start
        val t = ease(frame.toDouble() / (frameCount - 1))
        val span = exp(logStart - exponent * t)
        // Anchored on the deeper end, and on the deeper end's *remaining* offset. The
        // weight relative to the shallow end runs to 1 - 1e-15 a fifth of the way into
        // a hundred-decade zoom, at which point a double is holding about one
        // significant digit of the part that matters and the centre lurches by tens of
        // pixels a frame. The distance still to travel, by contrast, is a small number
        // computed as a small number, and stays exact all the way down.
        val (anchor, offset) = when {
            abs(exponent) < FLAT -> start to BigDecimal(t)
            exponent > 0.0 -> end to BigDecimal(-(1.0 - t) * exp(-exponent * t))
            else -> start to BigDecimal(t * exp(exponent * (1.0 - t)))
        }
        return Viewport(
            anchor.centerRe.add(deltaRe.multiply(offset, mathContext), mathContext),
            anchor.centerIm.add(deltaIm.multiply(offset, mathContext), mathContext),
            span,
        )
    }

    /** The largest iteration budget any frame of the path will ask for. */
    fun maxIterations(detail: Float): Int =
        IterationBudget.forViewport(reference, detail)

    private fun ease(t: Double): Double = when (easing) {
        ZoomEasing.LINEAR -> t
        // Smoothstep: zero slope at both ends, so the zoom eases in and out.
        ZoomEasing.SMOOTH -> t * t * (3.0 - 2.0 * t)
    }

    private companion object {
        /** Below this, start and end are the same scale to within a part in a billion. */
        const val FLAT = 1.0e-9
    }
}
