package info.piepgras.mandelbrotviewer.fractal

import kotlin.math.pow

/**
 * What a render will cost, in units that are proportional to time on any one device.
 *
 * There are two currencies here, frame work and orbit work, and they are never added
 * together: each is turned into milliseconds by its own measured rate, because a
 * `BigDecimal` iteration at a hundred digits and a `double` iteration have no ratio
 * anyone could derive on paper. Within a currency only proportions matter.
 *
 * Counting frames, which is what the estimate used to do, is wrong in three separate
 * ways, and a zoom into the set is exactly the case where all three bite at once:
 *
 *  - **The iteration cap grows with depth.** [IterationBudget] spends
 *    `256 + 96 * e^1.35` iterations at magnification `10^e`, so the last frame of a
 *    hundred-decade zoom is allowed nearly two hundred times the work of the first.
 *  - **An iteration is not one price.** Above [MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT]
 *    a pixel runs `iterateDirect`, which is three multiplications; below it,
 *    `iteratePerturbed`, which is about ten floating-point operations, two array reads
 *    and a branch. A zoom crosses that line partway through, so a rate measured on the
 *    shallow frames underestimates every frame after it.
 *  - **The reference orbit is not free**, and it is the term that really grows. See
 *    [orbitWork].
 */
object RenderCost {

    /**
     * How much dearer one perturbed iteration is than one direct iteration.
     *
     * The kernels are `iterateDirect` (three multiplies, two adds) and
     * `iteratePerturbed` (six multiplies, several adds, two array reads and the rebase
     * test), which the project's own notes summarise as the direct one being "roughly
     * twice as fast". This is the starting guess only: [ExportEstimate] replaces it
     * with the measured ratio as soon as it has seen a frame of each kind.
     */
    const val PERTURBED_FACTOR = 2.0

    /**
     * How the reference orbit's cost grows with the number of digits it is carried at.
     *
     * The orbit is the one piece of arbitrary-precision arithmetic in the renderer:
     * `maxIter` iterations, each a handful of `BigDecimal` multiplications at
     * `digits` digits. Schoolbook multiplication is quadratic in the digits and Java
     * switches to Karatsuba and Toom-Cook above a few hundred, so the true exponent
     * sits between 1.5 and 2 across the range this app reaches; 1.8 splits it.
     *
     * The consequence is worth stating, because it is the whole reason a deep export
     * surprises people. Digits grow linearly with the zoom exponent and `maxIter` as
     * `e^1.35`, so the orbit grows as about `e^3.2` while the frames grow as `e^1.35`.
     * Deep enough, and computing the single orbit costs more than rendering every
     * frame that uses it.
     */
    const val ORBIT_DIGIT_EXPONENT = 1.8

    /** True when this frame will be drawn by the perturbed kernel rather than the direct one. */
    fun usesPerturbation(viewport: Viewport, width: Int, height: Int): Boolean =
        viewport.pixelSpan(width, height) < MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT

    /**
     * What one frame costs: every pixel, at the iteration cap this depth asks for, at
     * the price of the kernel that depth will use.
     *
     * The cap is an upper bound — most pixels escape long before it — but the share
     * that runs to the cap rises with depth too, and in the same direction, so the cap
     * is a usable proxy for the shape. The constant of proportionality is what
     * [ExportEstimate] measures.
     */
    fun frameWork(
        viewport: Viewport,
        width: Int,
        height: Int,
        detail: Float,
        perturbedFactor: Double = PERTURBED_FACTOR,
    ): Double {
        val pixels = width.toDouble() * height
        val iterations = IterationBudget.forViewport(viewport, detail).toDouble()
        val factor = if (usesPerturbation(viewport, width, height)) perturbedFactor else 1.0
        return pixels * iterations * factor
    }

    /**
     * What the shared reference orbit costs, or zero when the export never needs one.
     *
     * An animation computes exactly one, at the deepest frame's precision and length,
     * and every frame is then rendered against it — so this is paid once, up front,
     * before a single frame appears. It used to be paid in silence.
     */
    fun orbitWork(kind: FractalKind, reference: Viewport, width: Int, height: Int, detail: Float): Double {
        if (!usesPerturbation(reference, width, height)) return 0.0
        val digits = FractalKind.orbitDigits(kind, reference).toDouble()
        val iterations = IterationBudget.forViewport(reference, detail).toDouble()
        // A Julia frame carries two orbits - the centre's and the critical one - and
        // pays for both. See OrbitSet.
        val orbits = if (kind is FractalKind.Julia) 2 else 1
        return orbits * iterations * digits.pow(ORBIT_DIGIT_EXPONENT)
    }
}
