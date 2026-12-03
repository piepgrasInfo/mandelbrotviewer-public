package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.IterationBudget
import info.piepgras.mandelbrotviewer.fractal.RenderCost
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * How long a unit of work takes on this device, measured rather than assumed.
 *
 * Three rates, because there are three prices: a direct-kernel iteration, a perturbed
 * one, and the arbitrary-precision arithmetic of a reference orbit. They are kept
 * apart so that a zoom crossing from one kernel into the other does not have its
 * remainder predicted from the cheap half — which is most of why the old estimate
 * promised ten minutes and took two hours.
 *
 * The defaults are a mid-range phone's, and exist only so that the very first estimate,
 * before this device has rendered anything, is the right order of magnitude. They are
 * replaced by measurement within a frame or two and then persisted, so the *next*
 * export's opening estimate is this device's own.
 */
data class RenderRates(
    val directMillisPerUnit: Double = DEFAULT_DIRECT,
    val perturbedMillisPerUnit: Double = DEFAULT_PERTURBED,
    val orbitMillisPerUnit: Double = DEFAULT_ORBIT,
) {
    val isUsable: Boolean
        get() = directMillisPerUnit > 0.0 && perturbedMillisPerUnit > 0.0 && orbitMillisPerUnit > 0.0

    fun frameRate(perturbed: Boolean): Double =
        if (perturbed) perturbedMillisPerUnit else directMillisPerUnit

    companion object {
        /**
         * About 1.3 s for a 1920x1080 frame at the 256-iteration floor, which is what a
         * mid-range phone manages across its cores.
         */
        const val DEFAULT_DIRECT = 2.5e-6
        const val DEFAULT_PERTURBED = DEFAULT_DIRECT * RenderCost.PERTURBED_FACTOR

        /** About two seconds for the hundred-decade orbit, which is the order it takes. */
        const val DEFAULT_ORBIT = 7.0e-6

        val DEFAULT = RenderRates()
    }
}

/**
 * Everything an export will have to compute, worked out before it starts.
 *
 * Built once from the plan, then used for two things: the estimate shown on the
 * animation screen and in the queue *before* the job runs, and the running estimate
 * once it does.
 */
class ExportWorkPlan(
    /** Cost of the one shared reference orbit; zero for an export shallow enough not to need one. */
    val orbitWork: Double,
    /** Cost of each frame, in order. */
    val frameWork: DoubleArray,
    /** Which kernel each frame will use, in the same order. */
    val framePerturbed: BooleanArray,
    /**
     * The iteration cap each frame will be rendered at.
     *
     * Carried here rather than recomputed in the render loop so that the cost model
     * and the renderer cannot drift apart: an estimate of work nobody is doing is
     * worse than no estimate.
     */
    val frameIterations: IntArray,
) {
    init {
        require(frameWork.size == framePerturbed.size && frameWork.size == frameIterations.size) {
            "each frame needs a cost, a kernel and a cap, got " +
                "${frameWork.size}, ${framePerturbed.size} and ${frameIterations.size}"
        }
    }

    val frameCount: Int get() = frameWork.size

    /** True when any frame of this export goes deep enough to need perturbation. */
    val usesPerturbation: Boolean get() = framePerturbed.any { it }

    /** What this export should take, at [rates]. The number shown before anything has run. */
    fun predictedMillis(rates: RenderRates): Long {
        var total = orbitWork * rates.orbitMillisPerUnit
        for (i in frameWork.indices) {
            total += frameWork[i] * rates.frameRate(framePerturbed[i])
        }
        return total.roundToLong().coerceAtLeast(0L)
    }

    companion object {
        /**
         * The work an animation will do, frame by frame.
         *
         * Walks the whole zoom path, which is a few `BigDecimal` operations per frame
         * and up to a few thousand frames — cheap, but not free, so callers on a
         * composition should remember it rather than rebuild it on every frame of a
         * progress bar.
         */
        fun of(
            plan: AnimationPlan,
            surfaceWidth: Int,
            surfaceHeight: Int,
            detail: Float,
        ): ExportWorkPlan {
            val (width, height) = VideoDimensions.forSize(plan.size, surfaceWidth, surfaceHeight, plan.customWidth, plan.customHeight)
            val path = plan.path()
            val count = path.frameCount
            val work = DoubleArray(count)
            val perturbed = BooleanArray(count)
            val iterations = IntArray(count)
            for (i in 0 until count) {
                val viewport = path.viewportAt(i)
                work[i] = RenderCost.frameWork(viewport, width, height, detail)
                perturbed[i] = RenderCost.usesPerturbation(viewport, width, height)
                iterations[i] = IterationBudget.forViewport(viewport, detail)
            }
            return ExportWorkPlan(
                orbitWork = RenderCost.orbitWork(plan.kind, path.reference, width, height, detail),
                frameWork = work,
                framePerturbed = perturbed,
                frameIterations = iterations,
            )
        }

        /** The work a single still costs: one frame, and the orbit it needs. */
        fun ofStill(
            kind: FractalKind,
            viewport: Viewport,
            width: Int,
            height: Int,
            detail: Float,
        ): ExportWorkPlan = ExportWorkPlan(
            orbitWork = RenderCost.orbitWork(kind, viewport, width, height, detail),
            frameWork = doubleArrayOf(RenderCost.frameWork(viewport, width, height, detail)),
            framePerturbed = booleanArrayOf(RenderCost.usesPerturbation(viewport, width, height)),
            frameIterations = intArrayOf(IterationBudget.forViewport(viewport, detail)),
        )
    }
}

/**
 * What an export is expected to cost, before it starts.
 *
 * The number the animation screen shows, the number a queued job carries, and the
 * number a finished job is held to — one prediction, made once, so that the promise
 * and the reckoning are about the same thing.
 */
class ExportForecast(val predictedMillis: Long, val usesPerturbation: Boolean)

/**
 * The running estimate: what is left, from what has been measured so far.
 *
 * Each completed piece of work contributes its real duration to the rate for its own
 * kind, so the estimate stops being a guess about this device as soon as the device
 * has answered. Until a perturbed frame has actually been timed, the perturbed rate is
 * carried from the direct one through [RenderCost.PERTURBED_FACTOR] rather than being
 * assumed equal to it — that assumption is what made a deep zoom's remainder collapse.
 */
class ExportEstimator(
    private val work: ExportWorkPlan,
    initial: RenderRates = RenderRates.DEFAULT,
) {
    private val start = if (initial.isUsable) initial else RenderRates.DEFAULT

    private var orbitUnits = 0.0
    private var orbitMillis = 0L
    private var directUnits = 0.0
    private var directMillis = 0L
    private var perturbedUnits = 0.0
    private var perturbedMillis = 0L

    private var framesDone = 0
    private var orbitDone = work.orbitWork <= 0.0

    /** Records the reference orbit, once it has been computed. */
    fun orbitFinished(millis: Long) {
        orbitDone = true
        if (work.orbitWork > 0.0 && millis > 0L) {
            orbitUnits += work.orbitWork
            orbitMillis += millis
        }
    }

    /**
     * The encoder handed frames back from [frame] on (the iPhone's segments, see
     * FrameEncoder): they count as not done again, so what is left includes them.
     */
    fun rewound(frame: Int) {
        framesDone = minOf(framesDone, frame.coerceAtLeast(0))
    }

    /** Records one finished frame and how long it took. */
    fun frameFinished(index: Int, millis: Long) {
        framesDone = maxOf(framesDone, index + 1)
        if (index !in work.frameWork.indices || millis <= 0L) return
        if (work.framePerturbed[index]) {
            perturbedUnits += work.frameWork[index]
            perturbedMillis += millis
        } else {
            directUnits += work.frameWork[index]
            directMillis += millis
        }
    }

    /**
     * The rates as they now stand, for the estimate and for persisting.
     *
     * A kind with no samples of its own borrows from the other through the kernel
     * factor rather than falling back to the stale default, because one measurement on
     * this device says more about the other kernel than a constant from another phone.
     */
    fun rates(): RenderRates {
        val direct = mean(directMillis, directUnits)
        val perturbed = mean(perturbedMillis, perturbedUnits)
        val orbit = mean(orbitMillis, orbitUnits)
        return RenderRates(
            directMillisPerUnit = direct
                ?: perturbed?.div(RenderCost.PERTURBED_FACTOR)
                ?: start.directMillisPerUnit,
            perturbedMillisPerUnit = perturbed
                ?: direct?.times(RenderCost.PERTURBED_FACTOR)
                ?: start.perturbedMillisPerUnit,
            orbitMillisPerUnit = orbit ?: start.orbitMillisPerUnit,
        )
    }

    /**
     * How long the rest should take, or null before anything has been measured — a
     * number with nothing behind it is worse than no number.
     */
    fun remainingMillis(): Long? {
        val measuredAnything = orbitUnits > 0.0 || directUnits > 0.0 || perturbedUnits > 0.0
        if (!measuredAnything) return null
        val rates = rates()
        var total = if (orbitDone) 0.0 else work.orbitWork * rates.orbitMillisPerUnit
        for (i in framesDone until work.frameCount) {
            total += work.frameWork[i] * rates.frameRate(work.framePerturbed[i])
        }
        return total.roundToLong().coerceAtLeast(0L)
    }

    /**
     * How much of the export is behind us, measured in *predicted time* rather than in
     * frames.
     *
     * Frames are the wrong unit for a bar that has a reference orbit in front of it:
     * counting them leaves the bar at zero for however long the orbit takes, which at
     * a hundred decades is minutes of looking at nothing moving. Time is the one
     * currency the orbit and the frames share.
     */
    fun fractionDone(orbitFraction: Float, framesDone: Int): Float {
        val rates = rates()
        val total = work.predictedMillis(rates).toDouble()
        if (total <= 0.0) return 0f
        var done = work.orbitWork * rates.orbitMillisPerUnit * orbitFraction.coerceIn(0f, 1f)
        for (i in 0 until framesDone.coerceIn(0, work.frameCount)) {
            done += work.frameWork[i] * rates.frameRate(work.framePerturbed[i])
        }
        return (done / total).coerceIn(0.0, 1.0).toFloat()
    }

    private fun mean(millis: Long, units: Double): Double? =
        if (units > 0.0 && millis > 0L) millis / units else null
}

/**
 * How far out the estimate turned out to be, kept on a finished job.
 *
 * An estimator nobody checks drifts, and this one is a model of a chaotic workload
 * fitted from two constants; recording what it promised against what it took is the
 * cheapest way to keep it answerable, and it is information the user is entitled to
 * after waiting two hours for something billed at forty minutes.
 */
class EstimateAccuracy(val predictedMillis: Long, val actualMillis: Long) {

    /** Signed fraction: +0.5 means it took half as long again as promised, -0.2 that it beat it. */
    val relativeError: Double
        get() = if (predictedMillis <= 0L) 0.0 else (actualMillis - predictedMillis).toDouble() / predictedMillis

    val percent: Int get() = (relativeError * 100).roundToLong().toInt()

    val overran: Boolean get() = actualMillis > predictedMillis

    /** Within a fifth either way is as close as a model of this workload can honestly claim to be. */
    val isClose: Boolean get() = abs(relativeError) <= CLOSE

    companion object {
        const val CLOSE = 0.2
    }
}
