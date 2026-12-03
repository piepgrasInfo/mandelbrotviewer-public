package info.piepgras.mandelbrotviewer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VideoCodecTest {

    @Test
    fun `H264 is the one every supported device can write - and the default`() {
        assertTrue(VideoCodec.H264.minSdk <= 26)
        assertTrue(VideoCodec.H265.minSdk <= 26)
        assertEquals(VideoCodec.H264, AnimationPlan().codec)
    }

    @Test
    fun `AV1 needs the first Android whose muxer can write it`() {
        // Checked against AOSP: MPEG4Writer learned "av01" in Android 14 (API 34), the
        // same release that shipped a software AV1 encoder. Offering it earlier would
        // mean an encoder that runs and a muxer that throws at addTrack.
        assertEquals(34, VideoCodec.AV1.minSdk)
    }

    @Test
    fun `the MIME types are the ones MediaCodec knows`() {
        assertEquals("video/avc", VideoCodec.H264.mimeType)
        assertEquals("video/hevc", VideoCodec.H265.mimeType)
        assertEquals("video/av01", VideoCodec.AV1.mimeType)
    }

    @Test
    fun `newer codecs are asked for fewer bits - never more`() {
        assertEquals(1.0, VideoCodec.H264.bitRateFactor, absoluteTolerance = 0.0)
        assertTrue(VideoCodec.H265.bitRateFactor < VideoCodec.H264.bitRateFactor)
        assertTrue(VideoCodec.AV1.bitRateFactor < VideoCodec.H265.bitRateFactor)
        assertTrue(VideoCodec.AV1.bitRateFactor > 0.0)
    }
}
