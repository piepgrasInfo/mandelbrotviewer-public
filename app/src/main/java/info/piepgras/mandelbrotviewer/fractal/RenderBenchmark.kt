package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.RenderRates
import kotlin.math.pow

/**
 * Measures how fast *this device* renders, at several depths, with both kernels.
 *
 * The projection a user is shown is only as good as the rates behind it, and the
 * rates that arrive by accident — from whatever renders happened to run — are
 * sampled at whatever depths those renders happened to be at. A device that has
 * only ever drawn the home view knows the direct kernel's price and nothing else,
 * and would promise a deep zoom in minutes that take hours.
 *
 * So the benchmark renders a fixed ladder of patches — two depths on the direct
 * kernel, two on the perturbed one, each with the iteration budget its depth
 * actually gets, and the reference orbit timed apart from the pixels at the
 * deepest of them — and turns the measured times into the three rates
 * [RenderCost]'s model is priced in.
 *
 * Pure Kotlin on purpose: the render is the same engine the queue runs, and the
 * arithmetic is what the JVM tests check.
 */
object RenderBenchmark {

    /** One rung of the ladder: a viewport to render a patch of, and the patch's size. */
    data class Rung(val viewport: Viewport, val patchWidth: Int, val patchHeight: Int)

    /** What one rung cost: the pixels, and — at depth — the reference orbit apart from them. */
    data class Timings(val frameMillis: Long, val orbitMillis: Long = 0L)

    /**
     * The ladder every device climbs. Spans are chosen so that the first two rungs
     * stay above [MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT] on a patch-sized frame
     * and the last two sit well below it, around a boundary point where pixels earn
     * their iteration budget — the region deep zooms actually render.
     */
    fun ladder(): List<Rung> {
        val boundary = Viewport.of("-0.75", "0.1", 0.09)
        return listOf(
            Rung(Viewport.HOME, 96, 72),
            Rung(boundary.withSpan(9.0e-5), 96, 72),
            Rung(boundary.withSpan(1.0e-14), 64, 48),
            Rung(boundary.withSpan(1.0e-22), 64, 48),
        )
    }

    /**
     * Renders the ladder and prices the three currencies of [RenderCost]:
     * a direct-kernel unit, a perturbed-kernel unit, and an orbit unit.
     *
     * @param render draws one rung and reports what it cost; the production caller
     *   hands it the real renderer on a real dispatcher, and the tests hand it
     *   numbers.
     */
    suspend fun measure(
        detail: Float,
        render: suspend (kind: FractalKind, rung: Rung, maxIter: Int) -> Timings,
        onProgress: (Float) -> Unit = {},
    ): RenderRates {
        val rungs = ladder()
        var directMillis = 0L
        var directUnits = 0.0
        var perturbedMillis = 0L
        var perturbedUnits = 0.0
        var orbitMillis = 0L
        var orbitUnits = 0.0

        for ((index, rung) in rungs.withIndex()) {
            val maxIter = IterationBudget.forViewport(rung.viewport, detail)
            val timings = render(FractalKind.Mandelbrot, rung, maxIter)
            // The frame is priced without the orbit: the orbit is a separate currency,
            // and the renderer's own timing of the pixels would be polluted by it.
            val frameMillis = (timings.frameMillis - timings.orbitMillis).coerceAtLeast(0L)
            val units = RenderCost.frameWork(
                rung.viewport,
                rung.patchWidth,
                rung.patchHeight,
                detail,
                perturbedFactor = 1.0,
            )
            if (RenderCost.usesPerturbation(rung.viewport, rung.patchWidth, rung.patchHeight)) {
                perturbedMillis += frameMillis
                perturbedUnits += units
            } else {
                directMillis += frameMillis
                directUnits += units
            }
            if (timings.orbitMillis > 0L) {
                orbitMillis += timings.orbitMillis
                orbitUnits += orbitUnits(rung.viewport, detail)
            }
            onProgress((index + 1).toFloat() / rungs.size)
        }

        return RenderRates(
            directMillisPerUnit = directMillis.toDouble() / directUnits.toDouble(),
            perturbedMillisPerUnit = perturbedMillis.toDouble() / perturbedUnits.toDouble(),
            orbitMillisPerUnit = orbitMillis.toDouble() / orbitUnits,
        )
    }

    /** The orbit's price in the cost model's units, for a viewport this deep. */
    fun orbitUnits(viewport: Viewport, detail: Float): Double {
        val iterations = IterationBudget.forViewport(viewport, detail).toDouble()
        val digits = FractalKind.orbitDigits(FractalKind.Mandelbrot, viewport).toDouble()
        return iterations * digits.pow(RenderCost.ORBIT_DIGIT_EXPONENT)
    }
}
