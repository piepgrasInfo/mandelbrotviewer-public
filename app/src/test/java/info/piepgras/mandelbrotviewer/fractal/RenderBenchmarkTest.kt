package info.piepgras.mandelbrotviewer.fractal

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderBenchmarkTest {

    @Test
    fun `the ladder climbs from the direct kernel into the perturbed one`() {
        val rungs = RenderBenchmark.ladder()
        assertEquals(4, rungs.size)
        // The design the projection depends on: two shallow rungs on the direct
        // kernel, two deep ones on the perturbed one. If a rung drifts across the
        // boundary, the fake-timing test below stops measuring what it claims to.
        for (rung in rungs.take(2)) {
            assertFalse(RenderCost.usesPerturbation(rung.viewport, rung.patchWidth, rung.patchHeight))
        }
        for (rung in rungs.drop(2)) {
            assertTrue(RenderCost.usesPerturbation(rung.viewport, rung.patchWidth, rung.patchHeight))
        }
    }

    @Test
    fun `each kernel is priced from its own rungs, the orbit from its own`() = runTest {
        val directMillisPerUnit = 2_000_000.0
        val perturbedMillisPerUnit = 1_000_000.0
        val orbitMillisPerUnit = 4_000_000.0
        val detail = 1f

        val progress = mutableListOf<Float>()
        val rates = RenderBenchmark.measure(
            detail = detail,
            render = { _, rung, _ ->
                val units = RenderCost.frameWork(
                    rung.viewport,
                    rung.patchWidth,
                    rung.patchHeight,
                    detail,
                    perturbedFactor = 1.0,
                )
                val orbitUnits = RenderBenchmark.orbitUnits(rung.viewport, detail)
                val orbitMillis = (orbitUnits * orbitMillisPerUnit).toLong()
                RenderBenchmark.Timings(
                    // The contract: frameMillis *includes* the orbit, so the caller
                    // that timed them apart reports the sum and lets measure() split.
                    frameMillis = (
                        units *
                            (if (RenderCost.usesPerturbation(rung.viewport, rung.patchWidth, rung.patchHeight)) {
                                perturbedMillisPerUnit
                            } else {
                                directMillisPerUnit
                            })
                        ).toLong() + orbitMillis,
                    orbitMillis = orbitMillis,
                )
            },
            onProgress = { progress.add(it) },
        )

        assertEquals(directMillisPerUnit, rates.directMillisPerUnit, 1e-3)
        assertEquals(perturbedMillisPerUnit, rates.perturbedMillisPerUnit, 1e-3)
        assertEquals(orbitMillisPerUnit, rates.orbitMillisPerUnit, 1e-3)
        assertTrue(rates.isUsable)
        // Every rung reported, in order, as a share of the climb.
        assertEquals(listOf(0.25f, 0.5f, 0.75f, 1f), progress)
    }

    @Test
    fun `the orbit is priced in its own currency, growing with depth and iteration cap`() {
        val shallow = RenderBenchmark.orbitUnits(Viewport.HOME, 1f)
        val deep = RenderBenchmark.orbitUnits(Viewport.of("-0.75", "0.1", 1.0e-20), 1f)
        assertTrue("the deep orbit must cost more, got $shallow vs $deep", deep > shallow)
    }
}
