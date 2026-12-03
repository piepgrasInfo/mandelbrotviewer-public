package info.piepgras.mandelbrotviewer

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/** The Android exporters, writing into [store]: a Bitmap for a picture, MediaCodec for a video. */
fun androidImageExporter(store: ExportStore): ImageExporter =
    ImageExporter(newFile = { store.newFile(it).path }, writers = BitmapImageWriter)

fun androidVideoExporter(store: ExportStore): VideoExporter =
    VideoExporter(newFile = { store.newFile(it).path }, encoders = AndroidFrameEncoders)

/**
 * Android's encoders, through MediaCodec and MediaMuxer: no library, no permission.
 * Frames go in as YUV 4:2:0 buffers rather than through an input Surface, because the
 * frames are computed on the CPU and pushing them through a GL context to get them
 * back out as video would be a detour with a texture upload in the middle of it.
 */
object AndroidFrameEncoders : FrameEncoderFactory {
    override fun open(width: Int, height: Int, fps: Int, codec: VideoCodec, output: String): FrameEncoder {
        val choice = VideoCodecs.choose(codec, width, height)
            ?: error("this device has no ${codec.label} encoder for ${width}x$height")
        return VideoEncoder(width, height, fps, codec, choice, File(output))
    }
}

/**
 * One video stream being written into an MP4 container.
 *
 * Plain synchronous MediaCodec: hand it a frame, drain whatever it has finished, and
 * the muxer cannot be started until the encoder has produced its format, which it
 * only does once it has seen real input.
 *
 * Public rather than private so that an instrumented test can drive it directly; it
 * was internal until the split into :shared, and internal does not cross into :app.
 * There is no honest way to check this on the JVM — the whole of it is the device's
 * own encoder — and it is the one part of the app a unit test cannot reach at all.
 */
class VideoEncoder(
    /** The frame as rendered. What the codec sees is this turned on its side if [choice] says so. */
    private val frameWidth: Int,
    private val frameHeight: Int,
    private val fps: Int,
    videoCodec: VideoCodec,
    private val choice: EncoderChoice,
    output: File,
) : FrameEncoder {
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

    /** Encodes one frame; Android's encoder never gives one back. */
    override suspend fun encode(pixels: IntArray, index: Int): Int {
        encode(pixels)
        return index + 1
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

    override suspend fun finish(): Int? {
        finishStream()
        return null
    }

    fun finishStream() {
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
    override fun release(): Boolean {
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
