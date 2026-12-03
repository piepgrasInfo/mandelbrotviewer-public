package info.piepgras.mandelbrotviewer.fractal

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Regenerates [DeepLocations.SPIRAL] by walking from Seahorse Valley down to a
 * hundred-digit depth, re-centring at every scale on the most structured spot in the
 * frame.
 *
 * This is how a deep coordinate has to be produced: it must sit on the boundary at
 * every magnification on the way down, which is a property no amount of typing digits
 * can achieve. Skipped unless asked for, since it takes some twenty seconds and its
 * output is a constant, not an assertion:
 *
 *   ./gradlew :shared:testAndroidHostTest --tests '*DeepLocationSeekerTest*' -Pmandelbrot.samples=true
 */
class DeepLocationSeekerTest {

    @Test
    fun seekDeepLocation() {
        assumeTrue("set -Pmandelbrot.samples=true to regenerate deep coordinates", System.getProperty("mandelbrot.samples") == "true")
        val grid = 48
        val renderer = FractalRenderer(parallelism = Runtime.getRuntime().availableProcessors())
        val values = FloatArray(grid * grid)
        var viewport = Viewport.of("-0.743643887037151", "0.131825904205330", 0.02)
        val started = System.currentTimeMillis()
        var step = 0
        while (viewport.span > 1.0e-100 && step < 400) {
            val maxIter = IterationBudget.forViewport(viewport).coerceAtMost(60_000)
            val outcome = runBlocking {
                renderer.render(RenderRequest(viewport, grid, grid, maxIter), values, OrbitCache())
            }!!
            val best = bestPixel(outcome.values, grid, maxIter)
            if (best == null) { println("stalled at step $step span=${viewport.span}"); break }
            val (bx, by) = best
            val (re, im) = viewport.complexAt(bx.toDouble(), by.toDouble(), grid, grid)
            viewport = Viewport(re, im, viewport.span / 3.0)
            step++
            if (step % 20 == 0) println("step $step span=${viewport.span} maxIter=$maxIter")
        }
        println("RE=${viewport.centerRe.toPlainString()}")
        println("IM=${viewport.centerIm.toPlainString()}")
        println("SPAN=${viewport.span}  steps=$step  took=${System.currentTimeMillis() - started}ms")
        verify(viewport)
        verify(viewport.withSpan(1.0e-30))
        verify(viewport.withSpan(1.0e-60))
    }

    /** Prefers a spot with both sides of the set around it and a lot of variation. */
    private fun bestPixel(values: FloatArray, grid: Int, maxIter: Int): Pair<Int, Int>? {
        var bestScore = -1.0
        var best: Pair<Int, Int>? = null
        val margin = 4
        for (y in margin until grid - margin) {
            for (x in margin until grid - margin) {
                var count = 0
                var sum = 0.0
                var sumSq = 0.0
                for (wy in y - 3..y + 3) {
                    for (wx in x - 3..x + 3) {
                        // Interior counts as "escapes at the limit", so a window holding
                        // both sides of the set scores far above one holding either alone.
                        val raw = values[wy * grid + wx]
                        val v = if (raw.isNaN()) maxIter.toDouble() else raw.toDouble()
                        count++
                        sum += v
                        sumSq += v * v
                    }
                }
                val mean = sum / count
                val variance = (sumSq / count - mean * mean).coerceAtLeast(0.0)
                // Favour variation, then staying near the middle so the walk does not
                // wander to the frame edge and lose the structure it was following.
                val distance = kotlin.math.hypot(x - grid / 2.0, y - grid / 2.0)
                val score = Math.log1p(variance) * 100 - distance
                if (score > bestScore) {
                    bestScore = score
                    best = x to y
                }
            }
        }
        return best
    }

    private fun verify(viewport: Viewport) {
        val size = 32
        val maxIter = IterationBudget.forViewport(viewport)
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
                val v = MandelbrotEngine.iteratePerturbed(orbit, (x - size / 2.0 + 0.5) * pixelSpan, dIm, maxIter)
                if (v.isNaN()) interior++ else { escaped++; distinct += v.toInt() }
            }
        }
        println("  span=${viewport.span} maxIter=$maxIter interior=$interior escaped=$escaped distinct=${distinct.size} orbitEscaped=${orbit.escaped}")
    }
}
