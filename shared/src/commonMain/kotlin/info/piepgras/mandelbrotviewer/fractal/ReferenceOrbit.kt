package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.BigDecimalZero
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode
import kotlin.concurrent.Volatile

/**
 * The orbit of one high-precision point, stored as doubles.
 *
 * Only the *coordinate* needs hundreds of digits; the orbit values themselves never
 * leave the disc of radius two, where a double has plenty of precision. So the
 * expensive arithmetic happens once per frame here, and the per-pixel kernel reads
 * plain double arrays.
 */
class ReferenceOrbit(
    val re: DoubleArray,
    val im: DoubleArray,
    /** Valid entries are `0 until length`; index 0 is the orbit's starting point. */
    val length: Int,
    /** True when the reference point itself left the set, which cuts the orbit short. */
    val escaped: Boolean,
) {
    init {
        require(length >= 2) { "a reference orbit needs at least Z_0 and Z_1, got $length" }
    }

    /** Iterations the orbit covers, i.e. the largest usable reference index. */
    val iterations: Int get() = length - 1
}

/**
 * The orbits one frame is rendered against.
 *
 * [primary] is the orbit of the reference point, the one pixels start out as small
 * offsets from. [rebase] is the orbit starting at zero, which is where a pixel goes
 * when its offset outgrows the value it is describing — see
 * [MandelbrotEngine.iteratePerturbed]. For the Mandelbrot set those are the same
 * orbit, because a Mandelbrot reference orbit already starts at zero; for a Julia set
 * the second one is the critical orbit of the same c.
 */
class OrbitSet(val primary: ReferenceOrbit, val rebase: ReferenceOrbit) {
    /** Iterations both orbits are guaranteed to cover. */
    val iterations: Int get() = minOf(primary.iterations, rebase.iterations)
}

/** Progress callback: fraction in 0..1, and false to abort. */
typealias OrbitProgress = (Float) -> Boolean

object ReferenceOrbitComputer {

    private val TWO = BigDecimal(2)

    /** How often to report progress and check for cancellation. */
    private const val CHECK_INTERVAL = 2048

    /**
     * Iterates Z -> Z^2 + C from [z0Re] + [z0Im]i at [mathContext] precision, recording
     * each value as a double. Returns null if [onProgress] asked to stop.
     *
     * This is the only arbitrary-precision arithmetic in the renderer, and at extreme
     * zoom it is the slowest single step of a frame — a few hundred thousand
     * iterations at three hundred digits — which is why the caller reports it to the
     * user separately and why [OrbitCache] exists.
     *
     * The starting point is a parameter rather than a hard-coded zero because that is
     * the only difference between the two fractals' reference orbits: a Mandelbrot
     * reference starts at zero with C at the centre of the view, a Julia reference
     * starts at the centre of the view with C the fixed parameter.
     */
    fun compute(
        z0Re: BigDecimal,
        z0Im: BigDecimal,
        cRe: BigDecimal,
        cIm: BigDecimal,
        maxIter: Int,
        mathContext: MathContext,
        onProgress: OrbitProgress = { true },
    ): ReferenceOrbit? {
        val iterations = maxIter.coerceAtLeast(2)
        val re = DoubleArray(iterations + 1)
        val im = DoubleArray(iterations + 1)
        var zRe = z0Re.round(mathContext)
        var zIm = z0Im.round(mathContext)
        re[0] = zRe.toDouble()
        im[0] = zIm.toDouble()
        var n = 0
        while (n < iterations) {
            // (zRe + i*zIm)^2 + c, evaluated before either component is overwritten.
            val zReSq = zRe.multiply(zRe, mathContext)
            val zImSq = zIm.multiply(zIm, mathContext)
            val nextIm = zRe.multiply(zIm, mathContext).multiply(TWO, mathContext).add(cIm, mathContext)
            val nextRe = zReSq.subtract(zImSq, mathContext).add(cRe, mathContext)
            zRe = nextRe
            zIm = nextIm
            n++
            val dRe = zRe.toDouble()
            val dIm = zIm.toDouble()
            re[n] = dRe
            im[n] = dIm
            if (dRe * dRe + dIm * dIm > MandelbrotEngine.REFERENCE_ESCAPE_RADIUS_SQ) {
                return ReferenceOrbit(re, im, n + 1, escaped = true)
            }
            if (n % CHECK_INTERVAL == 0 && !onProgress(n.toFloat() / iterations)) return null
        }
        return ReferenceOrbit(re, im, iterations + 1, escaped = false)
    }

    /** The Mandelbrot reference orbit: starts at zero, with C at the reference point. */
    fun compute(
        cRe: BigDecimal,
        cIm: BigDecimal,
        maxIter: Int,
        mathContext: MathContext,
        onProgress: OrbitProgress = { true },
    ): ReferenceOrbit? =
        compute(BigDecimalZero, BigDecimalZero, cRe, cIm, maxIter, mathContext, onProgress)
}

/**
 * Keeps the last reference orbits, because the common interactions — pressing the
 * zoom buttons, changing the palette, exporting the view that is already on screen,
 * rendering the next frame of an animation — either keep the reference point or keep
 * the whole viewport, and recomputing three hundred thousand BigDecimal squarings for
 * those would be conspicuous.
 *
 * Two single entries rather than one: a Julia set's critical orbit depends only on c,
 * so panning around a Julia set recomputes the orbit of the new centre and keeps the
 * other. A deeper history would not be hit anyway, since panning moves the centre.
 */
class OrbitCache {

    private class Entry(
        val key: Any,
        val centerRe: BigDecimal,
        val centerIm: BigDecimal,
        val maxIter: Int,
        val digits: Int,
        val orbit: ReferenceOrbit,
    ) {
        /**
         * A longer orbit computed at higher precision answers a shorter, coarser
         * request too: the extra entries simply go unread.
         */
        fun answers(key: Any, centerRe: BigDecimal, centerIm: BigDecimal, maxIter: Int, digits: Int): Boolean =
            this.key == key &&
                this.maxIter >= maxIter &&
                this.digits >= digits &&
                this.centerRe.compareTo(centerRe) == 0 &&
                this.centerIm.compareTo(centerIm) == 0
    }

    // Volatile rather than synchronized (which common Kotlin has not got): each slot is one
    // reference to an immutable entry, read or replaced whole, and a hit is validated against
    // the request by answers(), so no interleaving can hand out a wrong orbit.
    @Volatile private var primary: Entry? = null
    @Volatile private var rebase: Entry? = null

    /**
     * The orbits for one frame of [kind] rendered about [reference].
     *
     * [reference] is a viewport rather than a bare point because it carries the
     * precision the orbit has to be computed at. It is usually the viewport being
     * rendered, but an animation passes the same reference for every frame so that a
     * thousand-frame zoom computes one orbit instead of a thousand.
     */
    fun obtain(
        kind: FractalKind,
        reference: Viewport,
        maxIter: Int,
        onProgress: OrbitProgress = { true },
    ): OrbitSet? {
        val digits = FractalKind.orbitDigits(kind, reference)
        val mathContext = MathContext(digits, RoundingMode.HALF_EVEN)
        return when (kind) {
            is FractalKind.Mandelbrot -> {
                val orbit = orbitOf(
                    slot = Slot.PRIMARY,
                    key = kind.id,
                    z0Re = BigDecimalZero,
                    z0Im = BigDecimalZero,
                    cRe = reference.centerRe,
                    cIm = reference.centerIm,
                    centerRe = reference.centerRe,
                    centerIm = reference.centerIm,
                    maxIter = maxIter,
                    digits = digits,
                    mathContext = mathContext,
                    onProgress = onProgress,
                ) ?: return null
                OrbitSet(orbit, orbit)
            }

            is FractalKind.Julia -> {
                val centre = orbitOf(
                    slot = Slot.PRIMARY,
                    key = kind,
                    z0Re = reference.centerRe,
                    z0Im = reference.centerIm,
                    cRe = kind.cRe,
                    cIm = kind.cIm,
                    centerRe = reference.centerRe,
                    centerIm = reference.centerIm,
                    maxIter = maxIter,
                    digits = digits,
                    mathContext = mathContext,
                    // Two orbits to compute, so each reports half the bar.
                    onProgress = { onProgress(it * JULIA_PRIMARY_SHARE) },
                ) ?: return null
                val critical = orbitOf(
                    slot = Slot.REBASE,
                    key = kind,
                    z0Re = BigDecimalZero,
                    z0Im = BigDecimalZero,
                    cRe = kind.cRe,
                    cIm = kind.cIm,
                    centerRe = BigDecimalZero,
                    centerIm = BigDecimalZero,
                    maxIter = maxIter,
                    digits = digits,
                    mathContext = mathContext,
                    onProgress = {
                        onProgress(JULIA_PRIMARY_SHARE + it * (1f - JULIA_PRIMARY_SHARE))
                    },
                ) ?: return null
                OrbitSet(centre, critical)
            }
        }
    }

    private fun orbitOf(
        slot: Slot,
        key: Any,
        z0Re: BigDecimal,
        z0Im: BigDecimal,
        cRe: BigDecimal,
        cIm: BigDecimal,
        centerRe: BigDecimal,
        centerIm: BigDecimal,
        maxIter: Int,
        digits: Int,
        mathContext: MathContext,
        onProgress: OrbitProgress,
    ): ReferenceOrbit? {
        hit(slot, key, centerRe, centerIm, maxIter, digits)?.let { return it }
        val orbit = ReferenceOrbitComputer.compute(
            z0Re, z0Im, cRe, cIm, maxIter, mathContext, onProgress,
        ) ?: return null
        store(slot, Entry(key, centerRe, centerIm, maxIter, digits, orbit))
        return orbit
    }

    private fun hit(
        slot: Slot,
        key: Any,
        centerRe: BigDecimal,
        centerIm: BigDecimal,
        maxIter: Int,
        digits: Int,
    ): ReferenceOrbit? {
        val entry = when (slot) {
            Slot.PRIMARY -> primary
            Slot.REBASE -> rebase
        } ?: return null
        return if (entry.answers(key, centerRe, centerIm, maxIter, digits)) entry.orbit else null
    }

    private fun store(slot: Slot, entry: Entry) {
        when (slot) {
            Slot.PRIMARY -> primary = entry
            Slot.REBASE -> rebase = entry
        }
    }

    fun clear() {
        primary = null
        rebase = null
    }

    private enum class Slot { PRIMARY, REBASE }

    private companion object {
        /** Share of the orbit progress bar the Julia centre orbit gets before the critical one. */
        const val JULIA_PRIMARY_SHARE = 0.5f
    }
}
