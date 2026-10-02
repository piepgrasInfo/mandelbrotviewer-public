package info.piepgras.mandelbrotviewer.fractal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {

    @Test
    fun `every shipped palette is opaque and seamless`() {
        for (palette in Palettes.ALL) {
            assertEquals("${palette.id} interior must be opaque", 0xFF, palette.interiorColor ushr 24)
            for (t in listOf(0f, 0.25f, 0.5f, 0.75f, 0.999f)) {
                assertEquals("${palette.id} at $t must be opaque", 0xFF, palette.colorAt(t) ushr 24)
            }
            // The cycle wraps, so the two ends have to meet or every cycle shows a seam.
            val start = palette.colorAt(0f)
            val end = palette.colorAt(0.9995f)
            assertTrue(
                "${palette.id} has a seam: ${start.toString(16)} vs ${end.toString(16)}",
                channelDistance(start, end) < 24,
            )
        }
    }

    @Test
    fun `palette ids are unique and resolvable`() {
        assertEquals(Palettes.ALL.size, Palettes.ALL.map { it.id }.toSet().size)
        for (palette in Palettes.ALL) {
            assertEquals(palette, Palettes.byId(palette.id))
        }
        assertEquals(Palettes.DEFAULT, Palettes.byId("no such palette"))
        assertEquals(Palettes.DEFAULT, Palettes.byId(null))
    }

    @Test
    fun `positions outside 0 to 1 wrap instead of clamping`() {
        val palette = Palettes.CLASSIC
        assertEquals(palette.colorAt(0.3f), palette.colorAt(3.3f))
        assertEquals(palette.colorAt(0.3f), palette.colorAt(-2.7f))
    }

    @Test
    fun `colorize paints the interior and cycles the exterior`() {
        val palette = Palettes.EMBER
        val values = floatArrayOf(Float.NaN, 0f, 16f, 32f, 48f)
        val out = IntArray(values.size)
        palette.colorize(values, out, cycleLength = 64f, offset = 0f)

        assertEquals(palette.interiorColor, out[0])
        assertEquals("a whole cycle later must repeat", out[1], palette.colorAt(1f))
        assertNotEquals(out[1], out[2])
        assertNotEquals(out[2], out[3])
    }

    @Test
    fun `the colour offset shifts the whole cycle`() {
        val palette = Palettes.ICE
        val values = floatArrayOf(10f, 20f, 30f)
        val plain = IntArray(3).also { palette.colorize(values, it, 64f, 0f) }
        val shifted = IntArray(3).also { palette.colorize(values, it, 64f, 0.5f) }
        assertTrue(plain.indices.any { plain[it] != shifted[it] })

        // Shifting by a whole cycle is a no-op.
        val wrapped = IntArray(3).also { palette.colorize(values, it, 64f, 1f) }
        assertTrue(plain.contentEquals(wrapped))
    }

    @Test
    fun `colorize can repaint a slice without touching the rest`() {
        val palette = Palettes.RAINBOW
        val values = FloatArray(8) { it * 7f }
        val out = IntArray(8) { 0x12345678 }
        palette.colorize(values, out, 64f, 0f, from = 2, to = 5)
        assertEquals(0x12345678, out[1])
        assertNotEquals(0x12345678, out[2])
        assertNotEquals(0x12345678, out[4])
        assertEquals(0x12345678, out[5])
    }

    @Test
    fun `a tiny cycle length does not divide by zero`() {
        val out = IntArray(1)
        Palettes.MONOCHROME.colorize(floatArrayOf(5f), out, cycleLength = 0f, offset = 0f)
        assertEquals(0xFF, out[0] ushr 24)
    }

    private fun channelDistance(a: Int, b: Int): Int =
        listOf(16, 8, 0).sumOf { shift ->
            kotlin.math.abs((a shr shift and 0xFF) - (b shr shift and 0xFF))
        }
}
