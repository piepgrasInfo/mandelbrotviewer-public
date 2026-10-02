package info.piepgras.mandelbrotviewer.fractal

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How many iterations to spend at a given magnification.
 *
 * Deeper views need more: the filaments near the boundary take longer to escape the
 * further in you go, and an iteration limit that is too low renders them as solid
 * interior — the image looks like a blob rather than a fractal. Too high and every
 * frame is slow for nothing, because the limit is paid in full by every interior
 * pixel.
 *
 * The growth is super-linear in the *exponent* of the magnification, which matches
 * how the escape time actually behaves, and the user's detail multiplier scales the
 * result for anyone who wants to trade time for filaments.
 */
object IterationBudget {

    const val MIN_ITERATIONS = 64
    const val MAX_ITERATIONS = 500_000

    /** The multipliers offered in the UI; 1.0 is the automatic budget. */
    val MULTIPLIERS = listOf(0.5f, 1f, 2f, 4f)

    fun forMagnification(magnification: Double, multiplier: Float = 1f): Int {
        val exponent = log10(max(1.0, magnification))
        val budget = 256.0 + 96.0 * exponent.pow(1.35)
        return (budget * multiplier).roundToInt().coerceIn(MIN_ITERATIONS, MAX_ITERATIONS)
    }

    fun forViewport(viewport: Viewport, multiplier: Float = 1f): Int =
        forMagnification(viewport.magnification, multiplier)
}
