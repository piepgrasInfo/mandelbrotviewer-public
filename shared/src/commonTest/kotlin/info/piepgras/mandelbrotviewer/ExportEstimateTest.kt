package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.RenderCost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExportEstimateTest {

    /** Ten frames of one unit each, the first five shallow and the last five deep. */
    private fun crossingWork(orbit: Double = 0.0) = ExportWorkPlan(
        orbitWork = orbit,
        frameWork = DoubleArray(10) { 1.0 },
        framePerturbed = BooleanArray(10) { it >= 5 },
        frameIterations = IntArray(10) { 256 },
    )

    private val flatRates = RenderRates(
        directMillisPerUnit = 1.0,
        perturbedMillisPerUnit = 1.0,
        orbitMillisPerUnit = 1.0,
    )

    @Test
    fun `the predicted total is the orbit plus every frame at its own price`() {
        val work = crossingWork(orbit = 100.0)
        val rates = RenderRates(
            directMillisPerUnit = 2.0,
            perturbedMillisPerUnit = 10.0,
            orbitMillisPerUnit = 3.0,
        )
        // 100 * 3 orbit, five frames at 2, five at 10.
        assertEquals(300L + 10L + 50L, work.predictedMillis(rates))
    }

    @Test
    fun `there is no estimate before anything has been measured`() {
        val estimator = ExportEstimator(crossingWork(), flatRates)
        assertNull(estimator.remainingMillis())
    }

    @Test
    fun `a zoom that has only rendered its shallow frames still prices the deep ones higher`() {
        // The failure this whole class exists to prevent. Five cheap frames took 100 ms
        // each; the five still to come run the perturbed kernel. Predicting them at the
        // shallow rate promises 500 ms for work that will take about twice that.
        val estimator = ExportEstimator(crossingWork(), flatRates)
        repeat(5) { estimator.frameFinished(it, 100L) }

        val remaining = assertNotNull(estimator.remainingMillis())
        assertEquals(5 * 100L * RenderCost.PERTURBED_FACTOR, remaining.toDouble(), absoluteTolerance = 1.0)
        assertTrue(remaining > 500L, "a naive average would have said 500")
    }

    @Test
    fun `a real measurement of the deep kernel replaces the assumed one`() {
        // The factor is a starting guess. Once a perturbed frame has actually been
        // timed - here at five times the shallow rate, not twice - the rest of the
        // export is priced from that.
        val estimator = ExportEstimator(crossingWork(), flatRates)
        repeat(5) { estimator.frameFinished(it, 100L) }
        estimator.frameFinished(5, 500L)

        assertEquals(500.0, estimator.rates().perturbedMillisPerUnit, absoluteTolerance = 1e-9)
        assertEquals(4 * 500L, assertNotNull(estimator.remainingMillis()))
    }

    @Test
    fun `the orbit is counted until it is done and not after`() {
        val work = crossingWork(orbit = 50.0)
        val estimator = ExportEstimator(work, flatRates)
        // One frame in, the orbit is still outstanding and still in the estimate.
        estimator.frameFinished(0, 10L)
        val withOrbit = assertNotNull(estimator.remainingMillis())

        val afterOrbit = ExportEstimator(work, flatRates).apply {
            orbitFinished(500L)
            frameFinished(0, 10L)
        }
        val without = assertNotNull(afterOrbit.remainingMillis())
        assertTrue(withOrbit > without, "an outstanding orbit should add to the estimate")
    }

    @Test
    fun `the orbit is measured on its own rate - not the frames'`() {
        // A hundred-decade orbit and a handful of cheap frames have nothing to say
        // about each other's speed; mixing them is what made the preparing phase
        // vanish from the estimate entirely.
        val estimator = ExportEstimator(crossingWork(orbit = 100.0), flatRates)
        estimator.orbitFinished(4_000L)
        assertEquals(40.0, estimator.rates().orbitMillisPerUnit, absoluteTolerance = 1e-9)
        assertEquals(1.0, estimator.rates().directMillisPerUnit, absoluteTolerance = 1e-9)
    }

    @Test
    fun `a kernel with no samples borrows from the one that has them`() {
        val estimator = ExportEstimator(crossingWork(), flatRates)
        estimator.frameFinished(0, 200L)
        val rates = estimator.rates()
        assertEquals(200.0, rates.directMillisPerUnit, absoluteTolerance = 1e-9)
        assertEquals(200.0 * RenderCost.PERTURBED_FACTOR, rates.perturbedMillisPerUnit, absoluteTolerance = 1e-9)

        // And the other way round, for an export that is deep from its first frame.
        val deepOnly = ExportEstimator(
            ExportWorkPlan(0.0, DoubleArray(4) { 1.0 }, BooleanArray(4) { true }, IntArray(4) { 256 }),
            flatRates,
        )
        deepOnly.frameFinished(0, 600L)
        assertEquals(600.0 / RenderCost.PERTURBED_FACTOR, deepOnly.rates().directMillisPerUnit, absoluteTolerance = 1e-9)
    }

    @Test
    fun `a work plan knows whether it goes deep at all`() {
        assertTrue(crossingWork().usesPerturbation)
        assertFalse(
            ExportWorkPlan(0.0, doubleArrayOf(1.0), booleanArrayOf(false), intArrayOf(256)).usesPerturbation
        )
    }

    @Test
    fun `a frame and a kernel are needed for every frame`() {
        val error = runCatching {
            ExportWorkPlan(0.0, DoubleArray(3), BooleanArray(2), IntArray(3))
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException, "expected a clear failure, got $error")
    }

    // ---- what the estimate turned out to be worth -----------------------------

    @Test
    fun `an overrun is reported as the fraction it overran by`() {
        val accuracy = EstimateAccuracy(predictedMillis = 60_000, actualMillis = 90_000)
        assertEquals(0.5, accuracy.relativeError, absoluteTolerance = 1e-9)
        assertEquals(50, accuracy.percent)
        assertTrue(accuracy.overran)
        assertFalse(accuracy.isClose)
    }

    @Test
    fun `beating the estimate is reported as a negative error`() {
        val accuracy = EstimateAccuracy(predictedMillis = 100_000, actualMillis = 80_000)
        assertEquals(-20, accuracy.percent)
        assertFalse(accuracy.overran)
        // Twenty per cent either way is as close as a model of this workload can claim.
        assertTrue(accuracy.isClose)
    }

    @Test
    fun `a job with no prediction reports no error rather than dividing by zero`() {
        val accuracy = EstimateAccuracy(predictedMillis = 0, actualMillis = 5_000)
        assertEquals(0.0, accuracy.relativeError, absoluteTolerance = 0.0)
        assertEquals(0, accuracy.percent)
    }

    private fun assertNotNull(value: Long?): Long {
        return kotlin.test.assertNotNull(value, "expected an estimate")
    }
}
