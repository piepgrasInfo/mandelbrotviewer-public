package info.piepgras.mandelbrotviewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportDimensionsTest {

    @Test
    fun `screen size exports exactly what is on screen, in its own orientation`() {
        assertEquals(1080 to 2400, ExportDimensions.forSize(ExportResolution.SCREEN, 1080, 2400))
        assertEquals(2400 to 1080, ExportDimensions.forSize(ExportResolution.SCREEN, 2400, 1080))
    }

    @Test
    fun `the standard sizes are exact whatever the screen looks like`() {
        for ((w, h) in listOf(1080 to 2400, 2400 to 1080, 1000 to 1000, 0 to 0)) {
            assertEquals(1280 to 720, ExportDimensions.forSize(ExportResolution.HD, w, h))
            assertEquals(1920 to 1080, ExportDimensions.forSize(ExportResolution.FULL_HD, w, h))
            assertEquals(3840 to 2160, ExportDimensions.forSize(ExportResolution.UHD, w, h))
            assertEquals(7680 to 4320, ExportDimensions.forSize(ExportResolution.UHD_8K, w, h))
            assertEquals(15360 to 8640, ExportDimensions.forSize(ExportResolution.UHD_16K, w, h))
        }
    }

    @Test
    fun `16K fits the pixel cap, so it is never shrunk`() {
        assertTrue(15360L * 8640 <= ExportDimensions.MAX_PIXELS)
    }

    @Test
    fun `a custom size is the numbers that were typed, within the bounds`() {
        assertEquals(4000 to 3000, ExportDimensions.forSize(ExportResolution.CUSTOM, 1080, 2400, 4000, 3000))
        // A portrait or a square is a legitimate wish; the bounds only refuse the
        // frames no bitmap could hold.
        assertEquals(1000 to 7000, ExportDimensions.forSize(ExportResolution.CUSTOM, 1080, 2400, 1000, 7000))
        // Out-of-bounds numbers are clamped, not refused: the user typed a wish, and
        // the nearest legal frame is a better answer than a blank.
        assertEquals(32768 to 1, ExportDimensions.forSize(ExportResolution.CUSTOM, 1080, 2400, 99999, 1))
    }

    @Test
    fun `4K is under the pixel cap, so it is never shrunk`() {
        assertTrue(3840L * 2160 <= ExportDimensions.MAX_PIXELS)
        assertEquals(3840 to 2160, ExportDimensions.forSize(ExportResolution.UHD, 1080, 2400))
    }

    @Test
    fun `a screen-size export is capped, keeping its shape`() {
        // A very large surface would otherwise be tens of megapixels, and the export
        // would die as an OutOfMemoryError instead of producing an image.
        val (width, height) = ExportDimensions.forSize(ExportResolution.SCREEN, 8000, 2000)
        assertTrue(width.toLong() * height <= ExportDimensions.MAX_PIXELS)
        val aspect = width.toDouble() / height
        assertTrue("aspect ratio drifted to $aspect", kotlin.math.abs(aspect - 4.0) / 4.0 < 0.01)
    }

    @Test
    fun `a degenerate surface still yields a usable image`() {
        for (size in ExportResolution.entries) {
            val (width, height) = ExportDimensions.forSize(size, 0, 0)
            assertTrue("$size gave ${width}x$height", width >= 1 && height >= 1)
        }
    }
}
