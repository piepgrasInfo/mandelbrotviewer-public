package info.piepgras.mandelbrotviewer

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import info.piepgras.mandelbrotviewer.fractal.FractalRenderer
import info.piepgras.mandelbrotviewer.fractal.MandelbrotEngine
import info.piepgras.mandelbrotviewer.fractal.OrbitCache
import info.piepgras.mandelbrotviewer.fractal.Palette
import info.piepgras.mandelbrotviewer.fractal.RenderRequest
import info.piepgras.mandelbrotviewer.fractal.ZoomPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/** Which part of an export is running. */
sealed interface ExportPhase {
    /**
     * The one shared reference orbit, and how far through it is.
     *
     * A phase of its own because at depth it is not a moment but a large fraction of
     * the whole job — tens of thousands of `BigDecimal` iterations at a hundred-odd
     * digits — and it used to report nothing at all while it ran.
     */
    data class ReferenceOrbit(val fraction: Float) : ExportPhase

    /** Drawing and encoding the frames. */
    data object Frames : ExportPhase
}

/** Where a video export has got to, for a progress bar that can say something useful. */
class VideoProgress(
    val phase: ExportPhase,
    val framesDone: Int,
    val frameCount: Int,
    /** The whole job so far, the reference orbit included. */
    val elapsedMillis: Long = 0L,
    /** What the estimator makes of the rest, or null before it has anything to go on. */
    val remainingMillis: Long? = null,
    /**
     * Share of the export's *time* that is behind it — not of its frames.
     *
     * Counting frames leaves the bar at zero for as long as the reference orbit takes,
     * which at a hundred decades is minutes of watching nothing move. See
     * [ExportEstimator.fractionDone].
     */
    val fraction: Float = 0f,
) {
    val preparing: Boolean get() = phase is ExportPhase.ReferenceOrbit

    companion object {
        /** The report an export makes before it has done anything at all. */
        fun starting(frameCount: Int) =
            VideoProgress(ExportPhase.ReferenceOrbit(0f), 0, frameCount)
    }
}

/** How long is left, in the coarse steps a person reads: under a minute, minutes, hours and minutes. */
sealed interface TimeLeft {
    data object UnderAMinute : TimeLeft
    data class Minutes(val minutes: Int) : TimeLeft
    data class Hours(val hours: Int, val minutes: Int) : TimeLeft

    companion object {
        fun of(millis: Long): TimeLeft {
            if (millis < 60_000L) return UnderAMinute
            // Rounded up: "about 3 min" for 2:01 is a promise that can be kept.
            val minutes = ((millis + 59_999L) / 60_000L).toInt()
            return if (minutes < 60) Minutes(minutes) else Hours(minutes / 60, minutes % 60)
        }
    }
}

/**
 * Renders an [AnimationPlan] frame by frame and encodes it as an MP4.
 *
 * The encoder is the platform's own, through MediaCodec and MediaMuxer: no library,
 * no permission, and nothing leaves the device. Frames go in as YUV 4:2:0 buffers
 * rather than through an input Surface, because the frames are computed on the CPU
 * and pushing them through a GL context to get them back out as video would be a
 * detour with a texture upload in the middle of it.
 *
 * The expensive part is not the encoding, it is the fractal. A thousand-frame zoom to
 * 1e100 would ordinarily mean a thousand high-precision reference orbits; instead
 * every frame is rendered against the orbit of the *destination*, computed once —
 * perturbation only needs the reference to be a representable offset away from each
 * pixel, not in the middle of the frame. See [RenderRequest.reference].
 */
class VideoExporter(private val store: ExportStore) {

    suspend fun export(
        plan: AnimationPlan,
        aspectWidth: Int,
        aspectHeight: Int,
        detail: Float,
        palette: Palette,
        colorCycle: Float,
        colorOffset: Float,
        work: ExportWorkPlan,
        rates: RenderRates,
        pause: PauseGate = PauseGate(),
        onProgress: (VideoProgress) -> Unit,
        onRatesMeasured: (RenderRates) -> Unit = {},
    ): File = withContext(Dispatchers.Default) {
        val (width, height) = VideoDimensions.forSize(plan.size, aspectWidth, aspectHeight, plan.customWidth, plan.customHeight)
        val path = plan.path()
        val frameCount = path.frameCount
        // One pass per frame, not the progressive eight-four-two-one: nobody is
        // watching an offline render sharpen, and the coarse passes only add writes.
        val renderer = FractalRenderer(initialStep = 1)
        val orbitCache = OrbitCache()
        val values = FloatArray(width * height)
        val pixels = IntArray(width * height)

        val estimator = ExportEstimator(work, rates)
        val startedAt = System.nanoTime()
        // Paused stretches are subtracted: they are not work, and counting them would
        // teach the estimator that this device is slower than it is.
        var pausedNanos = 0L
        fun elapsed() = (System.nanoTime() - startedAt - pausedNanos) / 1_000_000L

        onProgress(VideoProgress.starting(frameCount))
        warmReferenceOrbit(plan, path, orbitCache, width, height, detail) { fraction ->
            onProgress(
                VideoProgress(
                    phase = ExportPhase.ReferenceOrbit(fraction),
                    framesDone = 0,
                    frameCount = frameCount,
                    elapsedMillis = elapsed(),
                    remainingMillis = estimator.remainingMillis(),
                    fraction = estimator.fractionDone(fraction, 0),
                )
            )
        }
        estimator.orbitFinished(elapsed())

        // No sweep of stale partials here. There used to be one, on the reasoning that
        // only one export ran at a time and so any `.part` lying about was a leftover
        // — but a parked render is holding an open `.part` of its own, and sweeping it
        // deleted the file out from under a job the user meant to come back to. The
        // muxer then had nothing to rename and the resumed render failed at the very
        // end, with 150 of 240 frames already in it. Leftovers are swept once at
        // process start, where nothing is in flight to be caught by it.
        val target = store.newFile(EXTENSION)
        val partial = ExportEntries.partialOf(target)
        var encoded = false
        var written = false
        val choice = VideoCodecs.choose(plan.codec, width, height)
            ?: error("this device has no ${plan.codec.label} encoder for ${width}x$height")
        val encoder = VideoEncoder(width, height, plan.fps, plan.codec, choice, partial)
        try {
            for (frame in 0 until frameCount) {
                coroutineContext.ensureActive()
                // The only place an export can be held. The encoder and the muxer stay
                // open across it - an MP4's index is written when the muxer stops, so
                // there is no half-file to come back to otherwise - and a frame partly
                // fed to an encoder is not a state anything could resume from.
                if (pause.isPaused) {
                    val heldFrom = System.nanoTime()
                    pause.await()
                    pausedNanos += System.nanoTime() - heldFrom
                }
                coroutineContext.ensureActive()
                val frameStartedAt = System.nanoTime()
                val viewport = path.viewportAt(frame)
                renderer.render(
                    request = RenderRequest(
                        viewport = viewport,
                        width = width,
                        height = height,
                        maxIter = work.frameIterations[frame],
                        kind = plan.kind,
                        reference = path.reference,
                    ),
                    target = values,
                    orbitCache = orbitCache,
                ) ?: throw ExportCancelledException()
                palette.colorize(values, pixels, colorCycle, colorOffset)
                encoder.encode(pixels)
                estimator.frameFinished(frame, (System.nanoTime() - frameStartedAt) / 1_000_000L)
                onProgress(
                    VideoProgress(
                        phase = ExportPhase.Frames,
                        framesDone = frame + 1,
                        frameCount = frameCount,
                        elapsedMillis = elapsed(),
                        remainingMillis = estimator.remainingMillis(),
                        fraction = estimator.fractionDone(1f, frame + 1),
                    )
                )
            }
            encoder.finish()
            encoded = true
            // What this device actually managed, for the next export's opening estimate.
            onRatesMeasured(estimator.rates())
        } finally {
            // Stopping the muxer is what writes the index, and an MP4 without one
            // will not open anywhere. So the file is written under a name the Exports
            // screen does not list, and takes its real name only once release() has
            // reported the index written. Anything short of that is deleted, so a
            // cancelled or failed export leaves nothing that looks like a result.
            val muxed = encoder.release()
            written = encoded && muxed && partial.renameTo(target)
            if (!written) partial.delete()
        }
        check(written) { "the muxer did not finish the file" }
        target
    }

    /**
     * Computes the shared reference orbit before the first frame, at the largest
     * iteration count any frame will ask for, so that every later frame finds it in
     * the cache instead of computing a shorter one and being asked for a longer one
     * two frames later.
     */
    private suspend fun warmReferenceOrbit(
        plan: AnimationPlan,
        path: ZoomPath,
        orbitCache: OrbitCache,
        width: Int,
        height: Int,
        detail: Float,
        onProgress: (Float) -> Unit,
    ) {
        val deepest = path.reference
        if (deepest.pixelSpan(width, height) >= MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT) return
        // Captured rather than read inside the callback: the callback is a plain
        // function, and only a suspend body can ask for its own context.
        val context = coroutineContext
        orbitCache.obtain(plan.kind, deepest, path.maxIterations(detail)) { fraction ->
            // The fraction used to be dropped on the floor here, which is why a deep
            // export spent its first minutes on a screen that said only "computing".
            onProgress(fraction)
            context.isActive
        } ?: throw ExportCancelledException()
    }

    companion object {
        const val MIME_TYPE = "video/mp4"
        const val EXTENSION = "mp4"
    }
}

/**
 * One video stream being written into an MP4 container.
 *
 * Plain synchronous MediaCodec: hand it a frame, drain whatever it has finished, and
 * the muxer cannot be started until the encoder has produced its format, which it
 * only does once it has seen real input.
 *
 * Internal rather than private so that an instrumented test can drive it directly.
 * There is no honest way to check this on the JVM — the whole of it is the device's
 * own encoder — and it is the one part of the app a unit test cannot reach at all.
 */
internal class VideoEncoder(
    /** The frame as rendered. What the codec sees is this turned on its side if [choice] says so. */
    private val frameWidth: Int,
    private val frameHeight: Int,
    private val fps: Int,
    videoCodec: VideoCodec,
    private val choice: EncoderChoice,
    output: File,
) {
    private val width = if (choice.rotated) frameHeight else frameWidth
    private val height = if (choice.rotated) frameWidth else frameHeight
    private val rotated: IntArray? = if (choice.rotated) IntArray(frameWidth * frameHeight) else null

    // By name, not by type: the encoder is the one that said it can take this frame.
    private val codec: MediaCodec = MediaCodec.createByCodecName(choice.name)
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()
    private var trackIndex = -1
    private var muxerStarted = false
    private var frameIndex = 0L
    private var released = false

    init {
        // Asking for more than the encoder's range is, on some encoders, a failed
        // configure rather than a clamp; so the clamp happens here.
        val wanted = VideoDimensions.bitRate(width, height, fps, videoCodec)
        val bitRate = runCatching {
            codec.codecInfo.getCapabilitiesForType(videoCodec.mimeType).videoCapabilities?.bitrateRange
        }.getOrNull()?.clamp(wanted) ?: wanted
        val format = MediaFormat.createVideoFormat(videoCodec.mimeType, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            // A keyframe a second: large enough not to bloat the file, close enough
            // that scrubbing the result does not stall.
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        // A codec that will not take this format throws out of the constructor, and
        // the caller is then left with no object to release it through.
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (choice.rotated) muxer.setOrientationHint(FrameRotation.ORIENTATION_HINT_DEGREES)
        } catch (e: Exception) {
            runCatching { codec.release() }
            throw e
        }
    }

    fun encode(pixels: IntArray) {
        val frame = rotated?.also { FrameRotation.rotateForUpright(pixels, frameWidth, frameHeight, it) } ?: pixels
        drain(endOfStream = false)
        var index = codec.dequeueInputBuffer(TIMEOUT_US)
        while (index < 0) {
            // Every input buffer is in the encoder's hands; draining gives one back.
            drain(endOfStream = false)
            index = codec.dequeueInputBuffer(TIMEOUT_US)
        }
        val size = fill(index, frame)
        codec.queueInputBuffer(index, 0, size, presentationTimeUs(frameIndex), 0)
        frameIndex++
    }

    fun finish() {
        var index = codec.dequeueInputBuffer(TIMEOUT_US)
        while (index < 0) {
            drain(endOfStream = false)
            index = codec.dequeueInputBuffer(TIMEOUT_US)
        }
        codec.queueInputBuffer(
            index,
            0,
            0,
            presentationTimeUs(frameIndex),
            MediaCodec.BUFFER_FLAG_END_OF_STREAM,
        )
        drain(endOfStream = true)
        // Without a track the muxer writes a container with nothing in it, which is a
        // file that looks like a video and is not one.
        check(muxerStarted) { "the encoder produced no output" }
    }

    /**
     * Stops and frees everything. Returns true only if the muxer stopped cleanly,
     * which is when it writes the container's index; without that the file is not a
     * video, however many frames went into it.
     */
    fun release(): Boolean {
        if (released) return false
        released = true
        runCatching { codec.stop() }
        runCatching { codec.release() }
        val muxed = muxerStarted && runCatching { muxer.stop() }.isSuccess
        runCatching { muxer.release() }
        return muxed
    }

    /** Writes one frame into the codec's input buffer, returning the bytes it occupies. */
    private fun fill(index: Int, pixels: IntArray): Int {
        val image = codec.getInputImage(index)
        if (image != null) {
            val planes = image.planes
            YuvPlanes.writeLuma(
                pixels, width, height,
                planes[0].buffer, planes[0].rowStride, planes[0].pixelStride,
            )
            YuvPlanes.writeChroma(
                pixels, width, height,
                planes[1].buffer, planes[1].rowStride, planes[1].pixelStride,
                planes[2].buffer, planes[2].rowStride, planes[2].pixelStride,
            )
            // The buffer the codec allocated holds exactly one frame in its own
            // layout, padding included, which is the size to hand back to it.
            val capacity = codec.getInputBuffer(index)?.capacity() ?: 0
            return if (capacity >= packedSize()) capacity else packedSize()
        }
        // No flexible image view: fall back to tightly packed I420.
        val buffer = codec.getInputBuffer(index) ?: error("the encoder gave out no input buffer")
        buffer.clear()
        return YuvPlanes.writeI420(pixels, width, height, buffer)
    }

    private fun packedSize(): Int = width * height * 3 / 2

    private fun presentationTimeUs(frame: Long): Long = frame * 1_000_000L / fps

    private fun drain(endOfStream: Boolean) {
        val deadline = System.currentTimeMillis() + DRAIN_TIMEOUT_MS
        while (true) {
            when (val index = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    // Waiting for the end-of-stream marker, which has to arrive; if it
                    // never does, give up rather than spin for the rest of the day.
                    if (System.currentTimeMillis() > deadline) {
                        error("the encoder did not finish within ${DRAIN_TIMEOUT_MS}ms")
                    }
                }

                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    // Only the first one can be acted on - a muxer takes its track
                    // format once - and in practice there is only ever one.
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }

                else -> {
                    if (index < 0) continue
                    val buffer = codec.getOutputBuffer(index)
                    // Codec-config bytes belong in the track format, which the muxer
                    // already took from the output format, not in the sample stream.
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size > 0 && muxerStarted && buffer != null) {
                        buffer.position(bufferInfo.offset)
                        buffer.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, buffer, bufferInfo)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val DRAIN_TIMEOUT_MS = 10_000L
    }
}
