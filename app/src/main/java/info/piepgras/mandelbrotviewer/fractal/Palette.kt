package info.piepgras.mandelbrotviewer.fractal

import kotlin.math.floor

/**
 * A cyclic colour gradient, sampled into a lookup table once and then read per pixel.
 *
 * Gradients are cyclic — the stop at 1.0 repeats the stop at 0.0 — because the escape
 * value is mapped modulo a cycle length. A gradient whose ends did not match would
 * show a hard seam every cycle, which on a fractal means a hard seam everywhere.
 */
class Palette(
    val id: String,
    /** Colour of the inside of the set, where the orbit never escapes. */
    val interiorColor: Int,
    stops: List<Stop>,
) {
    data class Stop(val position: Float, val color: Int)

    private val lut = IntArray(LUT_SIZE)

    init {
        require(stops.size >= 2) { "palette $id needs at least two stops" }
        val sorted = stops.sortedBy { it.position }
        require(sorted.first().position == 0f && sorted.last().position == 1f) {
            "palette $id must span 0..1 so the cycle closes"
        }
        require(sorted.first().color == sorted.last().color) {
            "palette $id must start and end on the same colour so the cycle is seamless"
        }
        for (i in 0 until LUT_SIZE) {
            lut[i] = sample(sorted, i.toFloat() / LUT_SIZE)
        }
    }

    /** The colour for a position in the cycle; [t] is wrapped into 0..1. */
    fun colorAt(t: Float): Int {
        val wrapped = t - floor(t)
        val index = (wrapped * LUT_SIZE).toInt().coerceIn(0, LUT_SIZE - 1)
        return lut[index]
    }

    /**
     * Maps smooth escape values to ARGB pixels.
     *
     * Kept separate from the iteration kernels so that changing palette, colour
     * density or offset repaints from the stored escape values instead of
     * recomputing the fractal — which at deep zoom is the difference between
     * instant and half a minute.
     */
    fun colorize(
        values: FloatArray,
        out: IntArray,
        cycleLength: Float,
        offset: Float,
        from: Int = 0,
        to: Int = values.size,
    ) {
        val inverseCycle = 1f / cycleLength.coerceAtLeast(1f)
        for (i in from until to) {
            val v = values[i]
            out[i] = if (v.isNaN()) {
                interiorColor
            } else {
                val t = v * inverseCycle + offset
                val wrapped = t - floor(t)
                lut[(wrapped * LUT_SIZE).toInt().coerceIn(0, LUT_SIZE - 1)]
            }
        }
    }

    private fun sample(stops: List<Stop>, t: Float): Int {
        var upper = 1
        while (upper < stops.size - 1 && stops[upper].position < t) upper++
        val a = stops[upper - 1]
        val b = stops[upper]
        val extent = b.position - a.position
        val f = if (extent <= 0f) 0f else ((t - a.position) / extent).coerceIn(0f, 1f)
        return lerpColor(a.color, b.color, f)
    }

    companion object {
        private const val LUT_SIZE = 2048

        private fun lerpColor(from: Int, to: Int, f: Float): Int {
            val r = lerpChannel(from shr 16 and 0xFF, to shr 16 and 0xFF, f)
            val g = lerpChannel(from shr 8 and 0xFF, to shr 8 and 0xFF, f)
            val b = lerpChannel(from and 0xFF, to and 0xFF, f)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        private fun lerpChannel(from: Int, to: Int, f: Float): Int =
            (from + (to - from) * f).toInt().coerceIn(0, 255)
    }
}

/** The palettes the app ships with. [Palettes.DEFAULT] matches the app's own orange. */
object Palettes {

    private fun stops(vararg pairs: Pair<Float, Int>) =
        pairs.map { Palette.Stop(it.first, it.second or (0xFF shl 24)) }

    val EMBER = Palette(
        id = "ember",
        interiorColor = 0xFF07050A.toInt(),
        stops = stops(
            0.00f to 0x07050A,
            0.12f to 0x4A0D0B,
            0.28f to 0xB03A05,
            0.44f to 0xEF6C00,
            0.58f to 0xFFC24B,
            0.68f to 0xFFF3D0,
            0.80f to 0xEF6C00,
            0.91f to 0x4A0D0B,
            1.00f to 0x07050A,
        ),
    )

    /** The blue-and-gold gradient most people picture when they picture the set. */
    val CLASSIC = Palette(
        id = "classic",
        interiorColor = 0xFF000000.toInt(),
        stops = stops(
            0.00f to 0x000000,
            0.16f to 0x00072B,
            0.42f to 0x1A6BCB,
            0.64f to 0xEDFFFF,
            0.86f to 0xFFAA00,
            1.00f to 0x000000,
        ),
    )

    val ICE = Palette(
        id = "ice",
        interiorColor = 0xFF03060F.toInt(),
        stops = stops(
            0.00f to 0x03060F,
            0.22f to 0x0B3A6B,
            0.46f to 0x2E9BC9,
            0.64f to 0x9FE8F5,
            0.76f to 0xFFFFFF,
            1.00f to 0x03060F,
        ),
    )

    val RAINBOW = Palette(
        id = "rainbow",
        interiorColor = 0xFF0A0A0A.toInt(),
        stops = stops(
            0.000f to 0xFF2B2B,
            0.167f to 0xFFD23B,
            0.333f to 0x5BE86B,
            0.500f to 0x2BD6D6,
            0.667f to 0x3B6BFF,
            0.833f to 0xC44BFF,
            1.000f to 0xFF2B2B,
        ),
    )

    val MONOCHROME = Palette(
        id = "mono",
        interiorColor = 0xFF000000.toInt(),
        stops = stops(
            0.00f to 0x000000,
            0.50f to 0xFFFFFF,
            1.00f to 0x000000,
        ),
    )

    val TWILIGHT = Palette(
        id = "twilight",
        interiorColor = 0xFF07040E.toInt(),
        stops = stops(
            0.00f to 0x07040E,
            0.20f to 0x3B1C5E,
            0.38f to 0x8B4A9C,
            0.54f to 0xE8A0A8,
            0.68f to 0xFFF0D9,
            0.84f to 0x2E7F8B,
            1.00f to 0x07040E,
        ),
    )

    val ALL = listOf(EMBER, CLASSIC, ICE, RAINBOW, MONOCHROME, TWILIGHT)

    val DEFAULT = EMBER

    fun byId(id: String?): Palette = ALL.firstOrNull { it.id == id } ?: DEFAULT
}
