package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode
import kotlin.math.max

/**
 * Which fractal a frame is a picture of.
 *
 * Both families iterate the same map, z -> z^2 + c; they differ only in what is held
 * fixed. The Mandelbrot set fixes the starting point at zero and lets c be the pixel;
 * a Julia set fixes c and lets the *pixel* be the starting point. That one difference
 * is enough to reuse every part of the renderer — the same escape values, the same
 * palettes, the same perturbation machinery — by parameterising the two kernels on a
 * starting offset and a c offset instead of hard-coding zero for one of them.
 */
sealed interface FractalKind {

    /** The view this fractal opens on. */
    val home: Viewport

    /** Stable identifier for preferences and saved places. */
    val id: String

    data object Mandelbrot : FractalKind {
        override val home: Viewport get() = Viewport.HOME
        override val id: String get() = "mandelbrot"
    }

    /**
     * The filled Julia set of one parameter c.
     *
     * c is a [BigDecimal] for the same reason a viewport centre is: it can be picked
     * off a point a hundred digits deep in the Mandelbrot set, and the Julia set of
     * that c is a different picture from the Julia set of its first sixteen digits.
     */
    class Julia(cRe: BigDecimal, cIm: BigDecimal) : FractalKind {

        val cRe: BigDecimal = cRe
        val cIm: BigDecimal = cIm

        override val home: Viewport get() = Viewport.JULIA_HOME
        override val id: String get() = "julia"

        /** Digits c is worth carrying, i.e. the digits it was actually specified to. */
        val decimalDigits: Int
            get() = max(cRe.stripTrailingZeros().precision(), cIm.stripTrailingZeros().precision())

        /** c, trimmed to the digits that distinguish it from its neighbours on screen. */
        fun format(digits: Int = DISPLAY_DIGITS): String {
            val re = trim(cRe, digits)
            val im = trim(cIm, digits)
            val sign = if (cIm.signum() < 0) "−" else "+"
            return "$re $sign ${im.removePrefix("-")}i"
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Julia) return false
            // Scale-sensitive BigDecimal equality would call 0.3 and 0.30 different
            // parameters and re-render the identical Julia set.
            return cRe.compareTo(other.cRe) == 0 && cIm.compareTo(other.cIm) == 0
        }

        override fun hashCode(): Int =
            31 * cRe.stripTrailingZeros().hashCode() + cIm.stripTrailingZeros().hashCode()

        override fun toString(): String = "Julia(${format()})"

        private fun trim(value: BigDecimal, digits: Int): String =
            value.setScale(digits, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()

        companion object {
            private const val DISPLAY_DIGITS = 6

            fun of(cRe: String, cIm: String): Julia = Julia(BigDecimal(cRe), BigDecimal(cIm))
        }
    }

    companion object {
        /**
         * Digits the reference orbits must be carried at.
         *
         * For a Julia set this is not simply the viewport's precision: an error in c
         * feeds into every iteration, so a c specified to a hundred digits stays worth
         * a hundred digits even in a view that only needs thirty.
         */
        fun orbitDigits(kind: FractalKind, viewport: Viewport): Int = when (kind) {
            is Mandelbrot -> viewport.decimalDigits
            is Julia -> max(viewport.decimalDigits, kind.decimalDigits + GUARD_DIGITS)
        }

        private const val GUARD_DIGITS = 8
    }
}

/**
 * Julia parameters worth opening with.
 *
 * All of them sit on or just inside the boundary of the Mandelbrot set, which is
 * where Julia sets are interesting: well inside, they are plain loops; well outside,
 * they are dust. The names are the ones these shapes are known by.
 */
object JuliaPresets {

    class Preset(val id: String, val nameRes: String, val kind: FractalKind.Julia)

    private fun preset(id: String, nameRes: String, re: String, im: String) =
        Preset(id, nameRes, FractalKind.Julia.of(re, im))

    val ALL = listOf(
        preset("dendrite", "julia_dendrite", "0", "1"),
        preset("douady", "julia_douady_rabbit", "-0.123", "0.745"),
        preset("siegel", "julia_siegel_disc", "-0.390541", "-0.586788"),
        preset("spiral", "julia_spiral", "-0.7269", "0.1889"),
        preset("dragon", "julia_dragon", "-0.8", "0.156"),
        preset("galaxy", "julia_galaxy", "0.285", "0.01"),
        // The three classics every account of Julia sets reaches for: the basilica
        // at c = -1, the unit circle at c = 0 — the one Julia set everyone can draw
        // from memory — and the parabolic cusp of San Marco at c = -3/4.
        preset("basilica", "julia_basilica", "-1", "0"),
        preset("circle", "julia_circle", "0", "0"),
        preset("sanmarco", "julia_san_marco", "-0.75", "0"),
    )
}
