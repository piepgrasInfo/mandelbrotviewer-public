package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.DeepLocations
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Viewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.abs

class VideoFramesTest {

    // ---- dimensions -----------------------------------------------------------

    @Test
    fun `every frame size is a whole number of chroma blocks`() {
        // CUSTOM is measured with the numbers the user typed; a choice without
        // numbers has no dimensions to round.
        for (size in ExportResolution.entries.filterNot { it.isCustom }) {
            for ((w, h) in listOf(1080 to 2340, 1440 to 3120, 2340 to 1080, 1000 to 1000, 3 to 7)) {
                val (width, height) = VideoDimensions.forSize(size, w, h)
                assertEquals("$size at ${w}x$h width", 0, width % VideoDimensions.BLOCK)
                assertEquals("$size at ${w}x$h height", 0, height % VideoDimensions.BLOCK)
                assertTrue(width > 0 && height > 0)
            }
        }
    }

    @Test
    fun `a custom frame size keeps the numbers it was given, on the block grid`() {
        assertEquals(1000 to 1000, VideoDimensions.forSize(ExportResolution.CUSTOM, 1080, 2340, 1000, 999))
        assertEquals(16 to 16, VideoDimensions.forSize(ExportResolution.CUSTOM, 1080, 2340, 16, 16))
    }

    @Test
    fun `the standard sizes come out exactly, not rounded to the macroblock grid`() {
        // Exactly 1920 x 1080, not the 1088 that rounding to sixteen would give: the
        // most ordinary video size there is must come out unrounded.
        assertEquals(1920 to 1080, VideoDimensions.forSize(ExportResolution.FULL_HD, 1080, 2400))
        assertEquals(1280 to 720, VideoDimensions.forSize(ExportResolution.HD, 1080, 2400))
        assertEquals(3840 to 2160, VideoDimensions.forSize(ExportResolution.UHD, 1080, 2400))
    }

    @Test
    fun `the screen's own size keeps its shape through the rounding`() {
        val (width, height) = VideoDimensions.forSize(ExportResolution.SCREEN, 1080, 2341)
        assertEquals(1080, width)
        // An odd edge goes to a neighbouring even one; which neighbour is not the point.
        assertTrue("$height", height == 2340 || height == 2342)
        val wanted = 1080.0 / 2341.0
        val got = width.toDouble() / height
        assertTrue("skewed the picture: $width x $height", abs(got - wanted) / wanted < 0.005)
    }

    @Test
    fun `an absurd surface size still yields something encodable`() {
        val (width, height) = VideoDimensions.forSize(ExportResolution.SCREEN, 0, 0)
        assertTrue(width >= VideoDimensions.BLOCK && height >= VideoDimensions.BLOCK)
    }

    @Test
    fun `the bit rate scales with the frame and the codec, within what an encoder will take`() {
        val small = VideoDimensions.bitRate(640, 480, 30)
        val large = VideoDimensions.bitRate(1080, 1920, 60)
        val uhd = VideoDimensions.bitRate(3840, 2160, 60)
        assertTrue(large > small)
        assertTrue(uhd > large)
        assertTrue("$small", small >= 1_000_000)
        assertTrue("$uhd", uhd <= 60_000_000)
        // The newer codecs need fewer bits for the same picture, in the order of their age.
        val h264 = VideoDimensions.bitRate(1920, 1080, 30, VideoCodec.H264)
        val h265 = VideoDimensions.bitRate(1920, 1080, 30, VideoCodec.H265)
        val av1 = VideoDimensions.bitRate(1920, 1080, 30, VideoCodec.AV1)
        assertTrue("$h264 > $h265 > $av1", h264 > h265 && h265 > av1)
    }

    // ---- colour conversion ----------------------------------------------------

    @Test
    fun `the three reference colours convert to their textbook studio-range values`() {
        // BT.601 studio range: black is 16 rather than 0 and white 235 rather than 255,
        // which is what a decoder assumes for an H.264 stream with no colour metadata.
        // Getting this wrong does not fail anywhere - it just produces washed-out video.
        assertEquals(16, lumaOf(0x000000))
        assertEquals(235, lumaOf(0xFFFFFF))
        assertEquals(128 to 128, chromaOf(0x000000))
        assertEquals(128 to 128, chromaOf(0xFFFFFF))

        // Red and blue sit at opposite corners of the chroma plane, and these are the
        // numbers the BT.601 matrix gives - not "about 240 and about 90".
        assertEquals(82, lumaOf(0xFF0000))
        assertEquals(90 to 240, chromaOf(0xFF0000))
        assertEquals(41, lumaOf(0x0000FF))
        assertEquals(240 to 110, chromaOf(0x0000FF))
    }

    @Test
    fun `luma is written through the stride the codec asked for`() {
        // Encoders pad their rows. Writing width bytes per row into a buffer whose
        // rows are rowStride apart produces a picture sheared across the frame.
        val width = 4
        val height = 3
        val rowStride = 7
        val pixels = IntArray(width * height) { 0xFF000000.toInt() or (it * 0x010101) }
        val buffer = ByteBuffer.allocate(rowStride * height)
        YuvPlanes.writeLuma(pixels, width, height, buffer, rowStride, pixelStride = 1)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val expected = luma(pixels[y * width + x])
                assertEquals("($x,$y)", expected, buffer.get(y * rowStride + x).toInt() and 0xFF)
            }
            // The padding at the end of each row is nobody's business but the codec's.
            for (x in width until rowStride) {
                assertEquals("padding at ($x,$y)", 0, buffer.get(y * rowStride + x).toInt())
            }
        }
    }

    @Test
    fun `an interleaved chroma plane is filled without the two samples overwriting each other`() {
        // NV12: one buffer, U and V two bytes apart, handed out as two Image planes
        // that are views of the same memory. Writing them as if they were separate
        // tightly packed planes puts V where the next U belongs.
        val width = 4
        val height = 4
        val chromaWidth = width / 2
        val chromaHeight = height / 2
        val pixels = IntArray(width * height) { 0xFF000000.toInt() or 0xFF0000 }
        val shared = ByteBuffer.allocate(chromaWidth * chromaHeight * 2)
        val u = shared.duplicate()
        val v = shared.duplicate().also { it.position(1) }.slice()

        YuvPlanes.writeChroma(
            pixels, width, height,
            u, chromaWidth * 2, 2,
            v, chromaWidth * 2, 2,
        )

        val (expectedU, expectedV) = chromaOf(0xFF0000)
        for (i in 0 until chromaWidth * chromaHeight) {
            assertEquals("U sample $i", expectedU, shared.get(i * 2).toInt() and 0xFF)
            assertEquals("V sample $i", expectedV, shared.get(i * 2 + 1).toInt() and 0xFF)
        }
    }

    @Test
    fun `chroma averages its block rather than sampling a corner of it`() {
        // A fractal's colour can reverse between neighbouring pixels. Point sampling
        // turns that into speckle that the encoder then spends its bit rate on.
        val pixels = intArrayOf(
            0xFFFF0000.toInt(), 0xFF0000FF.toInt(),
            0xFF0000FF.toInt(), 0xFFFF0000.toInt(),
        )
        val u = ByteBuffer.allocate(1)
        val v = ByteBuffer.allocate(1)
        YuvPlanes.writeChroma(pixels, 2, 2, u, 1, 1, v, 1, 1)

        val (midU, midV) = chromaOf(0x7F007F)
        assertEquals(midU, u.get(0).toInt() and 0xFF)
        assertEquals(midV, v.get(0).toInt() and 0xFF)
    }

    @Test
    fun `packed I420 reports the size it filled and lays the planes out in order`() {
        val width = 16
        val height = 16
        val pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        val buffer = ByteBuffer.allocate(width * height * 3 / 2)

        val size = YuvPlanes.writeI420(pixels, width, height, buffer)

        assertEquals(width * height * 3 / 2, size)
        for (i in 0 until width * height) {
            assertEquals("luma $i", 235, buffer.get(i).toInt() and 0xFF)
        }
        for (i in width * height until size) {
            assertEquals("chroma $i", 128, buffer.get(i).toInt() and 0xFF)
        }
    }

    // ---- the plan -------------------------------------------------------------

    @Test
    fun `the frame count follows the length and the rate, within what a phone can finish`() {
        val plan = AnimationPlan(durationSeconds = 10, fps = 30)
        assertEquals(300, plan.frameCount)
        assertEquals(AnimationPlan.MAX_FRAMES, plan.copy(durationSeconds = 10_000, fps = 60).frameCount)
        assertEquals(AnimationPlan.MIN_FRAMES, plan.copy(durationSeconds = 0, fps = 0).frameCount)
    }

    @Test
    fun `an animation between two identical views is refused rather than rendered`() {
        assertTrue(AnimationPlan().isDegenerate)
        assertFalse(
            AnimationPlan(start = Viewport.HOME, end = DeepLocations.SEAHORSE_VALLEY).isDegenerate
        )
    }

    @Test
    fun `the default plan is never degenerate, even opened from the whole-set view`() {
        // Opening the animation screen from the whole-set view is the likeliest first
        // thing anyone does, and the obvious default - home to here - makes both ends
        // the same view and greets them with an error.
        for (kind in listOf(FractalKind.Mandelbrot, FractalKind.Julia.of("-0.123", "0.745"))) {
            val atHome = kind.home
            val plan = AnimationPlan(
                kind = kind,
                start = AnimationPlan.defaultStart(kind, atHome),
                end = atHome,
            )
            assertFalse("$kind opened on a degenerate plan", plan.isDegenerate)
            assertTrue("$kind should zoom in, not out", plan.path().magnificationRatio > 1.0)
        }
    }

    @Test
    fun `a default plan from a zoomed-in view starts at the whole set`() {
        val end = DeepLocations.SEAHORSE_VALLEY
        assertEquals(Viewport.HOME, AnimationPlan.defaultStart(FractalKind.Mandelbrot, end))
    }

    private fun lumaOf(rgb: Int): Int {
        val buffer = ByteBuffer.allocate(1)
        YuvPlanes.writeLuma(intArrayOf(0xFF000000.toInt() or rgb), 1, 1, buffer, 1, 1)
        return buffer.get(0).toInt() and 0xFF
    }

    private fun chromaOf(rgb: Int): Pair<Int, Int> {
        val u = ByteBuffer.allocate(1)
        val v = ByteBuffer.allocate(1)
        YuvPlanes.writeChroma(intArrayOf(0xFF000000.toInt() or rgb), 1, 1, u, 1, 1, v, 1, 1)
        return (u.get(0).toInt() and 0xFF) to (v.get(0).toInt() and 0xFF)
    }

    private fun luma(argb: Int): Int = lumaOf(argb and 0xFFFFFF)
}
