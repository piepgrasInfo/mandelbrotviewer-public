package info.piepgras.mandelbrotviewer

import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import info.piepgras.mandelbrotviewer.fractal.DeepLocations
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The video encoder, on a real device.
 *
 * Everything else in this project is checked on the JVM in seconds, and deliberately
 * so. This cannot be: it is the platform's own encoders and MP4 muxer, whose buffer
 * layout — row strides, and whether the two chroma planes are separate or two views
 * of one interleaved buffer — is decided by the device and is exactly the thing that
 * goes wrong. A frame written to the wrong strides produces a file that muxes
 * perfectly and plays as a sheared mess.
 *
 * Every check runs once per codec the device has an encoder for. H.264 is everywhere;
 * H.265 and AV1 are not, and a device without one is not a failure — the app hides
 * what it cannot do — but a device *with* one has to produce the same picture.
 */
@RunWith(AndroidJUnit4::class)
class VideoExportInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val width = 320
    private val height = 240

    /** The codecs this device can encode at the test frame; H.264 must be one of them. */
    private fun codecsOnThisDevice(): List<VideoCodec> {
        val available = VideoCodec.entries.filter { VideoCodecs.isAvailable(it, width, height) }
        val report = VideoCodec.entries.joinToString { "${it.label}=${VideoCodecs.choose(it, width, height)?.name ?: "none"}" }
        Log.i(TAG, "encoders at ${width}x$height: $report")
        assertTrue("H.264 is mandatory on every Android device: $report", VideoCodec.H264 in available)
        return available
    }

    @Test
    fun everyCodecEncodesAPlayableMp4WithEveryFrameItWasGiven() {
        for (codec in codecsOnThisDevice()) {
            val fps = 10
            val frames = 20
            val target = tempFile("encoder-test-${codec.name}.mp4")

            val encoder = VideoEncoder(width, height, fps, codec, choice(codec, width, height), target)
            try {
                repeat(frames) { encoder.encode(splitFrame(width, height)) }
                encoder.finishStream()
            } finally {
                encoder.release()
            }

            assertTrue("${codec.label}: the encoder wrote nothing", target.length() > 1_000)

            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(target.absolutePath)
                assertEquals(1, extractor.trackCount)
                val format = extractor.getTrackFormat(0)
                assertEquals(codec.mimeType, format.getString(MediaFormat.KEY_MIME))
                assertEquals(width, format.getInteger(MediaFormat.KEY_WIDTH))
                assertEquals(height, format.getInteger(MediaFormat.KEY_HEIGHT))

                extractor.selectTrack(0)
                var samples = 0
                var lastTime = -1L
                while (extractor.sampleTime >= 0) {
                    assertTrue("${codec.label}: timestamps must advance", extractor.sampleTime > lastTime)
                    lastTime = extractor.sampleTime
                    samples++
                    extractor.advance()
                }
                assertEquals("${codec.label}: every frame handed in must come back out", frames, samples)
            } finally {
                extractor.release()
            }
        }
    }

    @Test
    fun theColoursAndTheGeometrySurviveTheRoundTripInEveryCodec() {
        // Decodes the file back to a bitmap. This is what catches a plane written to
        // the wrong stride, the two chroma planes swapped, or the picture flipped:
        // all of those still encode, and all of them fail here.
        for (codec in codecsOnThisDevice()) {
            val target = tempFile("colour-test-${codec.name}.mp4")

            val encoder = VideoEncoder(width, height, 10, codec, choice(codec, width, height), target)
            try {
                repeat(10) { encoder.encode(splitFrame(width, height)) }
                encoder.finishStream()
            } finally {
                encoder.release()
            }

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(target.absolutePath)
                val frame = retriever.getFrameAtTime(0) ?: error("${codec.label}: could not decode a frame back")
                assertEquals(width, frame.width)
                assertEquals(height, frame.height)

                // Left half red, right half blue, top-left quadrant white: enough to pin
                // both axes as well as the colour.
                val left = frame.getPixel(width / 4, height * 3 / 4)
                val right = frame.getPixel(width * 3 / 4, height * 3 / 4)
                val topLeft = frame.getPixel(width / 8, height / 8)

                assertDominant("${codec.label}: left half should be red", left, red = true)
                assertDominant("${codec.label}: right half should be blue", right, red = false)
                assertTrue(
                    "${codec.label}: top-left should be near white, was ${Integer.toHexString(topLeft)}",
                    channel(topLeft, 16) > 170 && channel(topLeft, 8) > 170 && channel(topLeft, 0) > 170,
                )
                frame.recycle()
            } finally {
                retriever.release()
            }
        }
    }

    @Test
    fun aCodecTheDeviceLacksIsRefusedBeforeAnyFileIsTouched() {
        // The screen never offers such a codec, but the exporter is the last line: it
        // must say what is missing rather than fail somewhere inside configure().
        val missing = VideoCodec.entries.firstOrNull { !VideoCodecs.isAvailable(it, width, height) }
        if (missing == null) {
            Log.i(TAG, "every codec is available here; nothing to refuse")
            return
        }
        assertTrue(VideoCodecs.choose(missing, width, height) == null)
        Log.i(TAG, "${missing.label} is refused, as it should be")
    }

    @Test
    fun everyEncoderReportsWhatItCanDo() {
        // The diagnostic list on the export screen, logged so a device's answer can be
        // read off a test run. H.264 must be there; the rest is whatever the device has.
        val sizes = ExportResolution.entries.map { VideoDimensions.forSize(it, 1080, 2400) }
        val report = VideoCodecs.report(sizes)
        assertTrue("no encoder at all", report.any { it.codec == VideoCodec.H264 })
        for (encoder in report) {
            val line = encoder.sizes.joinToString(" · ") { size ->
                "${size.width}x${size.height}=${size.support}" + (size.frameRates?.let { " ${it.lower}-${it.upper}fps" } ?: "")
            }
            // Android's encoders always declare their limits; only the iPhone's report leaves them out.
            val limits = encoder.limits ?: error("${encoder.name} declared no limits")
            Log.i(TAG, "${encoder.codec.label} ${encoder.name} hw=${encoder.hardware} " +
                "${limits.widths.lower}x${limits.heights.lower}..${limits.widths.upper}x${limits.heights.upper} " +
                "align ${limits.widthAlignment}x${limits.heightAlignment} " +
                "bitrate ${limits.bitRates.lower}-${limits.bitRates.upper}: $line")
        }
    }

    @Test
    fun fullHdIsNotRefusedForBeingUnalignedAndEncodes() {
        // The bug this guards: an encoder declaring 16-pixel alignment must not be
        // taken at its word about 1920 x 1080, which it pads to 1088 internally like
        // every 1080p video in the world. So the size question is put to the platform
        // the honest way — what heights does it allow *at this width* — and every
        // encoder that says yes must be offered it, and must then take the frames.
        //
        // Asked through MediaCodecList here rather than through VideoCodecs, so that
        // this is a cross-check and not a restatement of the code under test. And
        // asked as a *combination*: "each dimension is in range" is a weaker claim
        // than "this size works". The emulator's software AV1 encoder spans 2..1920
        // in both directions and still refuses 1920 x 1080, because what limits it is
        // the area — which is a real refusal and not the alignment bug.
        val willing = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { it.isEncoder }
            .mapNotNull { info ->
                val codec = VideoCodec.entries.firstOrNull { candidate ->
                    Build.VERSION.SDK_INT >= candidate.minSdk &&
                        info.supportedTypes.any { it.equals(candidate.mimeType, ignoreCase = true) }
                } ?: return@mapNotNull null
                val video = runCatching {
                    info.getCapabilitiesForType(codec.mimeType).videoCapabilities
                }.getOrNull() ?: return@mapNotNull null
                if (!video.supportedWidths.contains(1920)) return@mapNotNull null
                val heights = runCatching { video.getSupportedHeightsFor(1920) }.getOrNull()
                    ?: return@mapNotNull null
                if (!heights.contains(1080)) return@mapNotNull null
                Log.i(TAG, "${info.name} allows ${heights.lower}..${heights.upper} high at 1920 wide")
                info.name to codec
            }
        if (willing.isEmpty()) {
            Log.i(TAG, "no encoder here takes 1920x1080 at all; nothing to check")
            return
        }

        val report = VideoCodecs.report(listOf(1920 to 1080))
        for ((name, _) in willing) {
            assertEquals(
                "$name takes 1920x1080 and must be offered it",
                SizeSupport.Support.DIRECT,
                report.firstOrNull { it.name == name }?.sizes?.single()?.support,
            )
        }

        // Saying yes is not the same as meaning it. H.264 for preference: it is on
        // every device, and a software AV1 encoder at Full HD would take all night.
        val codec = willing.firstOrNull { it.second == VideoCodec.H264 }?.second
            ?: willing.first().second
        val target = tempFile("fullhd-${codec.name}.mp4")
        val encoder = VideoEncoder(1920, 1080, 10, codec, choice(codec, 1920, 1080), target)
        try {
            repeat(3) { encoder.encode(splitFrame(1920, 1080)) }
            encoder.finishStream()
        } finally {
            encoder.release()
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(target.absolutePath)
            val format = extractor.getTrackFormat(0)
            assertEquals(1920, format.getInteger(MediaFormat.KEY_WIDTH))
            assertEquals(1080, format.getInteger(MediaFormat.KEY_HEIGHT))
        } finally {
            extractor.release()
        }
    }

    @Test
    fun aFrameTurnedOnItsSideComesBackUpright() {
        // The portrait path: the codec is given the frame as a landscape and the file
        // says to turn it back. Forced here rather than left to the device, so it is
        // checked everywhere, not only on a phone whose encoder needs it.
        val portraitWidth = 240
        val portraitHeight = 320
        val name = VideoCodecs.choose(VideoCodec.H264, portraitHeight, portraitWidth)?.name
            ?: error("no H.264 encoder for ${portraitHeight}x$portraitWidth")
        val target = tempFile("rotated.mp4")
        val encoder = VideoEncoder(
            portraitWidth, portraitHeight, 10, VideoCodec.H264,
            EncoderChoice(name, rotated = true), target,
        )
        try {
            repeat(10) { encoder.encode(splitFrame(portraitWidth, portraitHeight)) }
            encoder.finishStream()
        } finally {
            encoder.release()
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(target.absolutePath)
            assertEquals("90", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION))
            val frame = retriever.getFrameAtTime(0) ?: error("could not decode a frame back")
            // The retriever applies the rotation, so the frame is the portrait picture.
            assertEquals(portraitWidth, frame.width)
            assertEquals(portraitHeight, frame.height)
            val left = frame.getPixel(portraitWidth / 4, portraitHeight * 3 / 4)
            val right = frame.getPixel(portraitWidth * 3 / 4, portraitHeight * 3 / 4)
            val topLeft = frame.getPixel(portraitWidth / 8, portraitHeight / 8)
            assertDominant("left half should be red", left, red = true)
            assertDominant("right half should be blue", right, red = false)
            assertTrue(
                "top-left should be near white, was ${Integer.toHexString(topLeft)}",
                channel(topLeft, 16) > 170 && channel(topLeft, 8) > 170 && channel(topLeft, 0) > 170,
            )
            frame.recycle()
        } finally {
            retriever.release()
        }
    }

    @Test
    fun theWholeExportProducesAFileFromAnAnimationPlan() {
        // End to end, at the smallest size the app offers and a handful of frames:
        // the renderer, the shared reference orbit, the colouring and the encoder.
        val store = ExportStore(context)
        val plan = AnimationPlan(
            start = Viewport.HOME,
            end = DeepLocations.SEAHORSE_VALLEY,
            durationSeconds = 1,
            fps = 4,
            size = ExportResolution.HD,
        )
        val progress = mutableListOf<Int>()
        val file = File(runBlocking {
            androidVideoExporter(store).export(
                plan = plan,
                aspectWidth = 1080,
                aspectHeight = 2400,
                detail = 0.5f,
                palette = Palettes.DEFAULT,
                colorCycle = ViewerPrefs.DEFAULT_COLOR_CYCLE,
                colorOffset = 0f,
                work = ExportWorkPlan.of(plan, 1080, 2400, detail = 0.5f),
                rates = RenderRates.DEFAULT,
                onProgress = { progress += it.framesDone },
            )
        })

        assertTrue("no file was written", file.length() > 1_000)
        assertEquals("progress should reach every frame", plan.frameCount, progress.last())

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val format = extractor.getTrackFormat(0)
            val (expectedWidth, expectedHeight) = VideoDimensions.forSize(plan.size, 1080, 2400)
            assertEquals(expectedWidth, format.getInteger(MediaFormat.KEY_WIDTH))
            assertEquals(expectedHeight, format.getInteger(MediaFormat.KEY_HEIGHT))
        } finally {
            extractor.release()
        }
        file.delete()
    }

    @Test
    fun anExportHeldHalfwayThroughResumesAndStillProducesAPlayableFile() = runBlocking<Unit> {
        // A pause keeps the encoder and the muxer open across the hold, because an
        // MP4's index is written when the muxer *stops*: there is no half-file to come
        // back to, and a frame partly fed to an encoder is not a state anything could
        // resume from. So what has to be checked is not that pausing stops the work -
        // that much a unit test can see - but that the file on the far side of a hold
        // is a whole one, with every frame in it. Only a device can answer that.
        val store = ExportStore(context)
        val plan = AnimationPlan(
            start = Viewport.HOME,
            end = DeepLocations.SEAHORSE_VALLEY,
            durationSeconds = 2,
            fps = 6,
            size = ExportResolution.HD,
        )
        val pause = PauseGate()
        val latest = MutableStateFlow<VideoProgress?>(null)
        var measured: RenderRates? = null

        val startedAt = System.currentTimeMillis()
        val export = async(Dispatchers.Default) {
            androidVideoExporter(store).export(
                plan = plan,
                aspectWidth = 1080,
                aspectHeight = 2400,
                detail = 0.5f,
                palette = Palettes.DEFAULT,
                colorCycle = ViewerPrefs.DEFAULT_COLOR_CYCLE,
                colorOffset = 0f,
                work = ExportWorkPlan.of(plan, 1080, 2400, detail = 0.5f),
                rates = RenderRates.DEFAULT,
                pause = pause,
                onProgress = { latest.value = it },
                onRatesMeasured = { measured = it },
            )
        }

        withTimeout(PATIENCE) { latest.first { (it?.framesDone ?: 0) >= 2 } }
        pause.pause()

        // The hold takes effect at the next frame boundary, not in the middle of one,
        // so wait for the count to settle rather than assuming the frame in flight is
        // quick. Then hold, and check nothing moved.
        var heldAt = -1
        withTimeout(PATIENCE) {
            var previous: Int
            do {
                previous = latest.value?.framesDone ?: 0
                delay(SETTLE_MILLIS)
                heldAt = latest.value?.framesDone ?: 0
            } while (heldAt != previous)
        }
        assertTrue("the hold should have caught it mid-export", heldAt in 1 until plan.frameCount)
        delay(HOLD_MILLIS)
        assertEquals("a paused export must not render anything", heldAt, latest.value?.framesDone)
        assertTrue("it must still be an export, not a finished one", export.isActive)

        pause.resume()
        val file = File(withTimeout(PATIENCE) { export.await() })
        val wallClock = System.currentTimeMillis() - startedAt

        val finished = latest.value ?: error("the export reported nothing")
        assertEquals("every frame must be accounted for", plan.frameCount, finished.framesDone)
        // Paused time is not work. Counting it would teach the estimator that this
        // device is slower than it is, and every later export would be over-billed.
        assertTrue(
            "the hold belongs outside the job's clock: ${finished.elapsedMillis} ms " +
                "counted of $wallClock ms on the wall, held for $HOLD_MILLIS ms",
            finished.elapsedMillis < wallClock - HOLD_MILLIS / 2,
        )
        assertTrue("the device should have answered with its own rates", measured?.isUsable == true)

        // And the file. A muxer stopped after a hold writes the same index as one
        // stopped without: if it did not, this is where that shows.
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            extractor.selectTrack(0)
            var samples = 0
            while (extractor.sampleTime >= 0) {
                samples++
                extractor.advance()
            }
            assertEquals("a pause must not cost a frame", plan.frameCount, samples)
        } finally {
            extractor.release()
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val frame = retriever.getFrameAtTime(0) ?: error("the file does not decode")
            assertTrue(frame.width > 0 && frame.height > 0)
            frame.recycle()
        } finally {
            retriever.release()
        }
        file.delete()
    }

    /**
     * A writable file in the app's cache.
     *
     * The directory is created explicitly: `getCacheDir` logs and shrugs if it cannot
     * make the directory, so a missing one surfaces much later as MediaMuxer failing
     * to open a file, which reads like a codec problem and is not one.
     */
    private fun choice(codec: VideoCodec, width: Int, height: Int): EncoderChoice =
        VideoCodecs.choose(codec, width, height) ?: error("no ${codec.label} encoder for ${width}x$height")

    private fun tempFile(name: String): File {
        context.cacheDir.mkdirs()
        return File(context.cacheDir, name).apply { delete() }
    }

    /** Left half red, right half blue, top-left quadrant white. */
    private fun splitFrame(width: Int, height: Int): IntArray = IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        when {
            x < width / 2 && y < height / 2 -> 0xFFFFFFFF.toInt()
            x < width / 2 -> 0xFFFF0000.toInt()
            else -> 0xFF0000FF.toInt()
        }
    }

    private fun assertDominant(message: String, color: Int, red: Boolean) {
        val r = channel(color, 16)
        val b = channel(color, 0)
        val (strong, weak) = if (red) r to b else b to r
        assertTrue("$message, was ${Integer.toHexString(color)}", strong > 120 && strong > weak + 60)
    }

    private fun channel(color: Int, shift: Int) = (color shr shift) and 0xFF

    private companion object {
        const val TAG = "VideoExportTest"

        /** How long a frame is given to finish before the count is called settled. */
        const val SETTLE_MILLIS = 1_500L

        /** How long the export is held, and so how much time must not be counted. */
        const val HOLD_MILLIS = 4_000L

        /** An emulator renders these frames in software; be generous. */
        const val PATIENCE = 300_000L
    }
}
