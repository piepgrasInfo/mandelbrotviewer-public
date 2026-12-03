@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readValue
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import platform.AVFoundation.AVAssetImageGenerator
import platform.AVFoundation.AVAssetReader
import platform.AVFoundation.AVAssetReaderTrackOutput
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.naturalSize
import platform.AVFoundation.preferredTransform
import platform.AVFoundation.tracksWithMediaType
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreMedia.CMSampleBufferGetNumSamples
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.kCMTimeZero
import platform.Foundation.NSError
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.UIKit.UIImage
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The iPhone's exporters on the Simulator: what the JVM tests cannot reach because it is
 * Apple's own code - the libz behind the PNG writer, VideoToolbox's answers, and
 * AVAssetWriter with the segments, the join and the rotation. Every video is decoded
 * again and its colours checked in the corners, as the Android instrumented test does:
 * a frame written with the wrong stride or byte order still encodes, and fails here.
 */
class IosExportTest {

    private val dir = childPath(NSTemporaryDirectory(), "ios-export-test-" + randomId()).also { FileOps.mkdirs(it) }

    @AfterTest
    fun clean() {
        FileOps.delete(dir)
    }

    // ---- pictures ---------------------------------------------------------------------

    @Test
    fun aPngComesBackPixelForPixelThroughImageIO() {
        val width = 37
        val height = 23
        val pixels = IntArray(width * height) { i -> 0xFF000000.toInt() or ((i * 2654435761L).toInt() and 0xFFFFFF) }
        val path = childPath(dir, "noise.png")
        val writer = PngStreamWriter(path, width, height)
        writer.writeRows(pixels.copyOfRange(0, 5 * width), 5)
        writer.writeRows(pixels.copyOfRange(5 * width, height * width), height - 5)
        writer.finish()
        writer.close()

        val image = UIImage.imageWithContentsOfFile(path)?.CGImage ?: error("ImageIO cannot read the PNG")
        val decoded = argb(image)
        assertEquals(width, decoded.width)
        assertEquals(height, decoded.height)
        val worst = pixels.indices.maxOf { channelDistance(pixels[it], decoded.pixels[it]) }
        assertTrue(worst <= 2, "a pixel came back off by $worst")
    }

    @Test
    fun aPictureExportLeavesOnePngOfTheRightSize() = runBlocking {
        val exporter = ImageExporter({ ExportEntries.freeName(dir, "picture.$it") }, PngStreamWriter, wholeFramePixels = 0L, bandRows = 9)
        val path = exporter.export(
            kind = FractalKind.Mandelbrot,
            viewport = Viewport.HOME,
            size = ExportResolution.CUSTOM,
            aspectWidth = 64,
            aspectHeight = 48,
            detail = 0.5f,
            palette = Palettes.DEFAULT,
            colorCycle = ViewerPrefs.DEFAULT_COLOR_CYCLE,
            colorOffset = 0f,
            onProgress = {},
            customWidth = 64,
            customHeight = 48,
        )
        val image = UIImage.imageWithContentsOfFile(path)?.CGImage ?: error("not a PNG")
        assertEquals(64, CGImageGetWidth(image).toInt())
        assertEquals(48, CGImageGetHeight(image).toInt())
        assertEquals(listOf("picture.png"), FileOps.list(dir))
    }

    // ---- what the device can encode ---------------------------------------------------

    @Test
    fun videoToolboxOffersH264AtFullHdAndNeverAv1() {
        assertTrue(IosVideoCodecs.isAvailable(VideoCodec.H264, 1920, 1080))
        assertFalse(IosVideoCodecs.isAvailable(VideoCodec.AV1, 1920, 1080))
        val report = IosVideoCodecs.report(listOf(1920 to 1080))
        assertTrue(report.any { it.codec == VideoCodec.H264 && it.sizes.single().support != SizeSupport.Support.NONE })
    }

    // ---- videos -------------------------------------------------------------------------

    private fun encoder(
        codec: VideoCodec = VideoCodec.H264,
        width: Int = 320,
        height: Int = 240,
        rotated: Boolean = false,
        name: String = "video.mp4",
        foreground: MutableStateFlow<Boolean> = MutableStateFlow(true),
    ) = IosVideoEncoder(width, height, FPS, codec, rotated, childPath(dir, name), foreground, workRoot = childPath(dir, "work"))

    /** Feeds [frames] frames, calling [between] after each, and finishes; returns the file. */
    private suspend fun IosVideoEncoder.write(frames: Int, width: Int, height: Int, between: suspend (Int) -> Unit = {}): Boolean {
        var frame = 0
        while (true) {
            if (frame >= frames) {
                frame = finish() ?: break
                continue
            }
            frame = encode(splitFrame(width, height), frame)
            between(frame)
        }
        return release()
    }

    @Test
    fun anH264VideoHoldsEveryFrameAndItsColours() = runBlocking {
        val encoder = encoder()
        assertTrue(encoder.write(20, 320, 240))
        val path = childPath(dir, "video.mp4")
        assertEquals(20, countFrames(path))
        assertSplitFrame(path, 320, 240)
        assertEquals(1, encoder.sealedCount)
    }

    @Test
    fun aVideoSealedTwiceIsJoinedFrameExact() = runBlocking {
        val encoder = encoder()
        // Parking seals the open segment, as the app leaving the screen does.
        assertTrue(encoder.write(20, 320, 240) { done -> if (done == 7 || done == 13) encoder.parking() })
        assertEquals(3, encoder.sealedCount)
        val path = childPath(dir, "video.mp4")
        assertEquals(20, countFrames(path))
        assertSplitFrame(path, 320, 240)
    }

    @Test
    fun framesNoWriterCouldTakeAreSpooledAndEncodedLater() = runBlocking {
        // In the background, where iOS refuses to start a writer: the frames go to the spool
        // and are encoded once the app is back.
        val foreground = MutableStateFlow(false)
        val encoder = encoder(foreground = foreground)
        encoder.refuseWriters = true
        assertTrue(
            encoder.write(20, 320, 240) { done ->
                if (done == 8) {
                    encoder.refuseWriters = false
                    foreground.value = true
                }
            },
        )
        val path = childPath(dir, "video.mp4")
        assertEquals(20, countFrames(path))
        assertSplitFrame(path, 320, 240)
    }

    @Test
    fun aPortraitFrameStoredOnItsSidePlaysUpright() = runBlocking {
        // 240 x 320 handed in, 320 x 240 stored, turned back by the track's transform.
        val encoder = encoder(width = 240, height = 320, rotated = true)
        assertTrue(encoder.write(10, 240, 320))
        val path = childPath(dir, "video.mp4")
        val track = videoTrack(path)
        track.naturalSize.useContents {
            assertEquals(320.0, width)
            assertEquals(240.0, height)
        }
        track.preferredTransform.useContents { assertTrue(a == 0.0 && d == 0.0, "the track is not turned: $a $b $c $d") }
        assertSplitFrame(path, 240, 320)
    }

    @Test
    fun aWriterRefusedOnScreenFailsTheExportInsteadOfSpooling() = runBlocking {
        val encoder = encoder()
        encoder.refuseWriters = true
        val outcome = runCatching { encoder.write(3, 320, 240) }
        assertEquals("the video encoder refused to start", outcome.exceptionOrNull()?.message)
        assertFalse(encoder.release())
        assertFalse(FileOps.exists(childPath(dir, "video.mp4")))
    }

    @Test
    fun aParkedJobOpensNoWriterAndCatchesUpWhenResumed() = runBlocking {
        val gate = PauseGate()
        val encoder = encoder()
        encoder.attachForTest(gate)
        var frame = 0
        while (frame < 6) frame = encoder.encode(splitFrame(320, 240), frame)
        gate.pause()
        encoder.parking()
        // The frame that was in flight when the job was parked: kept, not encoded.
        frame = encoder.encode(splitFrame(320, 240), frame)
        assertEquals(1, encoder.sealedCount)
        gate.resume()
        while (frame < 12) frame = encoder.encode(splitFrame(320, 240), frame)
        assertNull(encoder.finish())
        assertTrue(encoder.release())
        assertEquals(12, countFrames(childPath(dir, "video.mp4")))
    }

    @Test
    fun hevcWorksWhereTheDeviceHasIt() = runBlocking {
        if (!IosVideoCodecs.isAvailable(VideoCodec.H265, 320, 240)) return@runBlocking
        val encoder = encoder(codec = VideoCodec.H265)
        assertTrue(encoder.write(12, 320, 240) { done -> if (done == 5) encoder.parking() })
        val path = childPath(dir, "video.mp4")
        assertEquals(12, countFrames(path))
        assertSplitFrame(path, 320, 240)
    }

    @Test
    fun theWholeVideoExportProducesAPlayableFile() = runBlocking {
        val plan = AnimationPlan(
            start = Viewport.HOME,
            end = Viewport.HOME.withSpan(0.5),
            durationSeconds = 1,
            fps = 6,
            size = ExportResolution.CUSTOM,
            customWidth = 96,
            customHeight = 64,
        )
        val exporter = VideoExporter({ ExportEntries.freeName(dir, "zoom.$it") }, IosFrameEncoders)
        val path = exporter.export(
            plan = plan,
            aspectWidth = 96,
            aspectHeight = 64,
            detail = 0.5f,
            palette = Palettes.DEFAULT,
            colorCycle = ViewerPrefs.DEFAULT_COLOR_CYCLE,
            colorOffset = 0f,
            work = ExportWorkPlan.of(plan, 96, 64, 0.5f),
            rates = RenderRates.DEFAULT,
            onProgress = {},
        )
        assertEquals(plan.frameCount, countFrames(path))
        assertNull(FileOps.list(dir)?.firstOrNull { it.endsWith(ExportEntries.PARTIAL_SUFFIX) })
    }

    // ---- reading videos back ------------------------------------------------------------

    private fun videoTrack(path: String): AVAssetTrack {
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null)
        @Suppress("DEPRECATION")
        return asset.tracksWithMediaType(AVMediaTypeVideo!!).single() as AVAssetTrack
    }

    private fun countFrames(path: String): Int = memScoped {
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null)
        @Suppress("DEPRECATION")
        val track = asset.tracksWithMediaType(AVMediaTypeVideo!!).single() as AVAssetTrack
        val error = alloc<ObjCObjectVar<NSError?>>()
        val reader = AVAssetReader(asset = asset, error = error.ptr) ?: error("unreadable: ${error.value}")
        val output = AVAssetReaderTrackOutput(track = track, outputSettings = null)
        reader.addOutput(output)
        check(reader.startReading())
        var samples = 0
        while (true) {
            val buffer = autoreleasepool { output.copyNextSampleBuffer() } ?: break
            samples += CMSampleBufferGetNumSamples(buffer).toInt()
            CFRelease(buffer)
        }
        samples
    }

    /** The first frame, decoded upright: left half red, right half blue, top-left quadrant white. */
    private fun assertSplitFrame(path: String, width: Int, height: Int) {
        val generator = AVAssetImageGenerator(AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null))
        generator.appliesPreferredTrackTransform = true
        generator.requestedTimeToleranceBefore = kCMTimeZero.readValue()
        generator.requestedTimeToleranceAfter = kCMTimeZero.readValue()
        @Suppress("DEPRECATION")
        val image = generator.copyCGImageAtTime(CMTimeMake(0, FPS), null, null) ?: error("the video does not decode")
        val frame = argb(image)
        assertEquals(width, frame.width, "decoded width")
        assertEquals(height, frame.height, "decoded height")
        val topLeft = frame.at(width / 8, height / 8)
        val left = frame.at(width / 4, height * 3 / 4)
        val right = frame.at(width * 3 / 4, height * 3 / 4)
        assertTrue(red(topLeft) > 170 && green(topLeft) > 170 && blue(topLeft) > 170, "top-left should be white: ${hex(topLeft)}")
        assertTrue(red(left) > 120 && red(left) > blue(left) + 60, "left should be red: ${hex(left)}")
        assertTrue(blue(right) > 120 && blue(right) > red(right) + 60, "right should be blue: ${hex(right)}")
    }

    private class Argb(val width: Int, val height: Int, val pixels: IntArray) {
        fun at(x: Int, y: Int) = pixels[y * width + x]
    }

    /** Draws a Core Graphics image into ARGB ints (BGRA bytes, little-endian). */
    private fun argb(image: CGImageRef): Argb {
        val width = CGImageGetWidth(image).toInt()
        val height = CGImageGetHeight(image).toInt()
        val pixels = IntArray(width * height)
        pixels.usePinned { pinned ->
            val context = CGBitmapContextCreate(
                pinned.addressOf(0), width.toULong(), height.toULong(), 8u, (width * 4).toULong(),
                CGColorSpaceCreateDeviceRGB(),
                CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little,
            )
            CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
        }
        return Argb(width, height, pixels)
    }

    private fun splitFrame(width: Int, height: Int): IntArray = IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        when {
            x < width / 2 && y < height / 2 -> 0xFFFFFFFF.toInt()
            x < width / 2 -> 0xFFFF0000.toInt()
            else -> 0xFF0000FF.toInt()
        }
    }

    private fun red(c: Int) = (c shr 16) and 0xFF
    private fun green(c: Int) = (c shr 8) and 0xFF
    private fun blue(c: Int) = c and 0xFF
    private fun hex(c: Int) = c.toUInt().toString(16)
    private fun channelDistance(a: Int, b: Int) =
        maxOf(kotlin.math.abs(red(a) - red(b)), kotlin.math.abs(green(a) - green(b)), kotlin.math.abs(blue(a) - blue(b)))

    private companion object {
        const val FPS = 10
    }
}
