@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package info.piepgras.mandelbrotviewer

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readValue
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import platform.AVFoundation.AVAssetExportPresetPassthrough
import platform.AVFoundation.AVAssetExportSession
import platform.AVFoundation.AVAssetExportSessionStatusCompleted
import platform.AVFoundation.AVAssetReader
import platform.AVFoundation.AVAssetReaderTrackOutput
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVAssetWriter
import platform.AVFoundation.AVAssetWriterInput
import platform.AVFoundation.AVAssetWriterInputPixelBufferAdaptor
import platform.AVFoundation.AVAssetWriterStatusCompleted
import platform.AVFoundation.AVAssetWriterStatusWriting
import platform.AVFoundation.AVFileTypeMPEG4
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMutableComposition
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.AVURLAssetPreferPreciseDurationAndTimingKey
import platform.AVFoundation.AVVideoAllowFrameReorderingKey
import platform.AVFoundation.AVVideoAverageBitRateKey
import platform.AVFoundation.AVVideoCodecKey
import platform.AVFoundation.AVVideoCodecTypeH264
import platform.AVFoundation.AVVideoCodecTypeHEVC
import platform.AVFoundation.AVVideoColorPrimariesKey
import platform.AVFoundation.AVVideoColorPrimaries_ITU_R_709_2
import platform.AVFoundation.AVVideoColorPropertiesKey
import platform.AVFoundation.AVVideoCompressionPropertiesKey
import platform.AVFoundation.AVVideoExpectedSourceFrameRateKey
import platform.AVFoundation.AVVideoHeightKey
import platform.AVFoundation.AVVideoMaxKeyFrameIntervalKey
import platform.AVFoundation.AVVideoProfileLevelH264HighAutoLevel
import platform.AVFoundation.AVVideoProfileLevelKey
import platform.AVFoundation.AVVideoTransferFunctionKey
import platform.AVFoundation.AVVideoTransferFunction_ITU_R_709_2
import platform.AVFoundation.AVVideoWidthKey
import platform.AVFoundation.AVVideoYCbCrMatrixKey
import platform.AVFoundation.AVVideoYCbCrMatrix_ITU_R_709_2
import platform.AVFoundation.addMutableTrackWithMediaType
import platform.AVFoundation.mediaTimeScale
import platform.AVFoundation.movieTimeScale
import platform.AVFoundation.transform
import platform.AVFoundation.preferredTransform
import platform.AVFoundation.timeRange
import platform.AVFoundation.tracksWithMediaType
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreGraphics.CGAffineTransformMakeRotation
import platform.CoreMedia.CMSampleBufferGetNumSamples
import platform.CoreMedia.CMTimeAdd
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.CMTimeRangeMake
import platform.CoreMedia.kCMPersistentTrackID_Invalid
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferPoolCreatePixelBuffer
import platform.CoreVideo.CVPixelBufferRefVar
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelBufferHeightKey
import platform.CoreVideo.kCVPixelBufferPixelFormatTypeKey
import platform.CoreVideo.kCVPixelBufferWidthKey
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.CoreVideo.kCVReturnSuccess
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fwrite
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The iPhone's encoders: AVAssetWriter, in segments; see [IosVideoEncoder]. */
object IosFrameEncoders : FrameEncoderFactory {
    override fun open(width: Int, height: Int, fps: Int, codec: VideoCodec, output: String): FrameEncoder {
        val choice = IosVideoCodecs.choose(codec, width, height)
            ?: error("this device has no ${codec.label} encoder for ${width}x$height")
        return IosVideoEncoder(width, height, fps, codec, choice.rotated, output, IosLifecycle.foreground)
    }
}

/**
 * One video, written through AVAssetWriter as a run of segments and joined at the end.
 *
 * **Why segments.** iOS takes the hardware encoder away from an app that leaves the
 * screen: an AVAssetWriter that is writing when the app goes to the background fails
 * (AVAssetWriter.h, -startWriting), whether or not a frame is being appended at that
 * moment, and a failed writer cannot be picked up again - its file has no index and
 * no way to get one. Android's MediaMuxer has no such rule, which is why its
 * encoder simply stays open across a pause. So here every stretch of uninterrupted
 * encoding is its own small MP4 - a *segment* - and a segment is closed ("sealed"):
 *
 * - when the app goes to the background ([IosLifecycle] asks for it, under a
 *   UIKit background task so the seal has time to finish);
 * - when the job parks ([parking]): a parked job then holds no encoder, so the job
 *   that takes over is the only one with a hardware session (two concurrent HEVC
 *   sessions have panicked an iPhone, FB23045975);
 * - after ten minutes of encoding (two in the background), so that whatever does go
 *   wrong costs at most that much rendering;
 * - and at the end, after which the segments are joined into one MP4 without being
 *   re-encoded (AVMutableComposition through AVAssetExportSession's passthrough).
 *
 * **What a lost segment costs.** If a segment fails anyway - an append refused, a seal
 * that does not complete - its frames are gone, and [encode] or [finish] answers with
 * the segment's first frame: the render loop draws them again ([FrameEncoder]).
 *
 * **When no writer can be opened.** Under iOS 26's continued-processing task an export
 * keeps rendering in the background, but a writer may not *start* there (CoreMedia
 * refuses with -11800/-16980). Frames are then spooled to disk as they are rendered and
 * encoded once a writer opens again, at the latest when the app comes back. When the
 * spool is full (2 GB, or a quarter of the free space), the export waits for the app.
 *
 * Frames go in as BGRA - a little-endian ARGB Int is exactly that byte order - and the
 * encoder converts them to YUV itself, tagged BT.709, so every player knows which
 * matrix to undo. Frame reordering is off, so each segment is a plain run of frames
 * whose decode order is their display order, which is what makes the seams exact.
 */
class IosVideoEncoder internal constructor(
    frameWidth: Int,
    frameHeight: Int,
    private val fps: Int,
    private val codec: VideoCodec,
    private val rotated: Boolean,
    private val output: String,
    private val foreground: StateFlow<Boolean>,
    workRoot: String = WORK_ROOT,
) : FrameEncoder {

    private val frameWidth = frameWidth
    private val frameHeight = frameHeight

    /** What the encoder sees: the frame, or the frame on its side. */
    private val width = if (rotated) frameHeight else frameWidth
    private val height = if (rotated) frameWidth else frameHeight
    private val turned: IntArray? = if (rotated) IntArray(frameWidth * frameHeight) else null

    /** Ticks per second for every timestamp: a whole number of ticks per frame. */
    private val timescale = if (600 % fps == 0) 600 else fps * 100
    private val ticksPerFrame = (timescale / fps).toLong()
    private val bitRate = VideoDimensions.bitRate(width, height, fps, codec)

    private val workDir = childPath(workRoot, randomId()).also { FileOps.mkdirs(it) }
    private val spool = FrameSpool(childPath(workDir, "spool"), width * height)
    private var scratch: IntArray? = null

    private val mutex = Mutex()
    private val sealed = mutableListOf<SealedSegment>()
    private var open: OpenSegment? = null
    private var lostFrom: Int? = null
    private var segments = 0
    private var completed = false
    private var released = false

    /** The export's pause gate (see [attach]); while it is closed no writer is opened. */
    private var gate: PauseGate? = null
    private var watcher: CoroutineScope? = null

    /** Rewinds to the same frame in a row: a failure that keeps coming back is reported, not retried forever. */
    private var lastLoss = -1
    private var lossStreak = 0

    /** For the tests: refuse to start writers, as iOS does for an app in the background. */
    internal var refuseWriters = false

    /** For the tests: how many segments were sealed. */
    internal val sealedCount: Int get() = sealed.size

    init {
        // Holds the output's name from the start, as a render in progress must:
        // ExportEntries.freeName treats a name as free while neither it nor its .part exists.
        FileOps.writeText(output, "")
        IosLifecycle.register(this)
    }

    override suspend fun encode(pixels: IntArray, index: Int): Int = mutex.withLock {
        takeLoss()?.let { return@withLock it }
        deliver(oriented(pixels), index)
    }

    /**
     * Seals the open segment the moment the job is parked, from the main thread: the render
     * may be minutes from its next frame boundary, and the job that took over is about to
     * open an encoder of its own (two hardware sessions at once is what FB23045975 is about).
     */
    override fun attach(pause: PauseGate) {
        gate = pause
        val scope = MainScope()
        watcher = scope
        scope.launch {
            pause.paused.collect { paused -> if (paused) parking() }
        }
    }

    /** For the tests: the gate, without the main-thread watcher (a test's runBlocking never runs main). */
    internal fun attachForTest(pause: PauseGate) {
        gate = pause
    }

    /** Seals the open segment now. */
    internal suspend fun parking() {
        mutex.withLock { if (!released) sealOpen()?.let(::recordLoss) }
    }

    override suspend fun finish(): Int? = mutex.withLock {
        takeLoss()?.let { return@withLock it }
        // Whatever was spooled goes in first; if no writer opens, wait for whatever is in the way.
        var refusals = 0
        while (true) {
            when (val drained = drainSpool()) {
                is Outcome.Lost -> return@withLock drained.from
                Outcome.Appended -> break
                Outcome.NoWriter -> when {
                    parked -> waitUntilResumed()
                    foreground.value -> {
                        if (++refusals > FOREGROUND_REFUSALS) error("the video encoder refused to start")
                        delay(REFUSAL_PAUSE_MILLIS)
                    }
                    else -> waitForForeground()
                }
            }
        }
        sealOpen()?.let { return@withLock it }
        join()
        completed = true
        null
    }

    override fun release(): Boolean {
        if (released) return completed
        released = true
        watcher?.cancel()
        watcher = null
        IosLifecycle.unregister(this)
        open?.cancel()
        open = null
        spool.clear()
        FileOps.delete(workDir)
        if (!completed) FileOps.delete(output)
        return completed
    }

    /** Seals the open segment soon, without waiting: the app is leaving the screen. */
    internal fun sealSoon(scope: CoroutineScope): Job = scope.launch {
        mutex.withLock { if (!released) sealOpen()?.let(::recordLoss) }
    }

    // ---- frames in ------------------------------------------------------------------

    private fun oriented(pixels: IntArray): IntArray {
        val target = turned ?: return pixels
        FrameRotation.rotateForUpright(pixels, frameWidth, frameHeight, target)
        return target
    }

    /** Into a segment if a writer will take it, onto the spool if not; returns the next frame wanted. */
    private suspend fun deliver(frame: IntArray, index: Int): Int {
        var refusals = 0
        while (true) {
            val outcome = when (val drained = drainSpool()) {
                Outcome.Appended -> append(frame, index)
                else -> drained
            }
            when (outcome) {
                Outcome.Appended -> return index + 1
                is Outcome.Lost -> return outcome.from
                Outcome.NoWriter -> {
                    // On screen and not parked, a writer that will not start is not the
                    // background's doing: a few tries, then the job fails and says so -
                    // rather than spooling gigabytes before anyone finds out.
                    if (foreground.value && !parked) {
                        if (++refusals > FOREGROUND_REFUSALS) error("the video encoder refused to start")
                        delay(REFUSAL_PAUSE_MILLIS)
                        continue
                    }
                    if (spool.hasRoom()) {
                        spool.add(frame, index)
                        return index + 1
                    }
                    if (parked) waitUntilResumed() else waitForForeground()
                }
            }
        }
    }

    private suspend fun waitUntilResumed() {
        gate?.paused?.first { !it }
    }

    /** While the job is parked no writer is opened: the job that took over may be using the encoder. */
    private val parked: Boolean get() = gate?.isPaused == true

    /** Encodes the spooled frames, oldest first; Appended once the spool is empty. */
    private suspend fun drainSpool(): Outcome {
        while (true) {
            val index = spool.first() ?: return Outcome.Appended
            val buffer = scratch ?: IntArray(width * height).also { scratch = it }
            spool.read(index, buffer)
            when (val outcome = append(buffer, index)) {
                Outcome.Appended -> spool.remove(index)
                else -> return outcome
            }
        }
    }

    private suspend fun append(frame: IntArray, index: Int): Outcome {
        if (open == null && parked) return Outcome.NoWriter
        val segment = open ?: (openSegment(index) ?: return Outcome.NoWriter).also { open = it }
        check(index == segment.end) { "frame $index arrived where ${segment.end} was due" }
        if (!segment.append(frame, index)) {
            open = null
            segment.cancel()
            // A writer that failed before taking a frame lost nothing: the frame is still in hand.
            return if (segment.end == segment.first) Outcome.NoWriter else Outcome.Lost(lose(segment.first))
        }
        segment.end = index + 1
        if (segment.dueForRotation(foreground.value)) sealOpen()?.let { return Outcome.Lost(it) }
        return Outcome.Appended
    }

    /**
     * Blocks the export until the app is on screen, where a writer can open. Only ever
     * reached when the spool is full or the end has come with frames still spooled.
     */
    private suspend fun waitForForeground() {
        if (foreground.value) return
        IosBackgroundExports.encoderBlocked()
        foreground.first { it }
    }

    // ---- segments -------------------------------------------------------------------

    private fun openSegment(first: Int): OpenSegment? {
        if (refuseWriters) return null
        val path = childPath(workDir, "s${segments++}.mp4")
        FileOps.delete(path)
        val writer = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            AVAssetWriter(uRL = NSURL.fileURLWithPath(path), fileType = AVFileTypeMPEG4!!, error = error.ptr)
        } ?: return null
        writer.movieTimeScale = timescale
        val settings = outputSettings()
        // A size or codec the encoder will not take is a refusal in any state of the app.
        check(writer.canApplyOutputSettings(settings, forMediaType = AVMediaTypeVideo!!)) {
            "the ${codec.label} encoder will not take ${width}x$height"
        }
        val input = AVAssetWriterInput(mediaType = AVMediaTypeVideo!!, outputSettings = settings)
        input.expectsMediaDataInRealTime = false
        input.mediaTimeScale = timescale
        // Stored on its side and turned back on playback, as Android's orientation hint does:
        // a quarter turn clockwise undoes FrameRotation's anticlockwise one.
        if (rotated) input.transform = CGAffineTransformMakeRotation(PI / 2)
        val adaptor = AVAssetWriterInputPixelBufferAdaptor(
            assetWriterInput = input,
            sourcePixelBufferAttributes = mapOf<Any?, Any?>(
                cfKey(kCVPixelBufferPixelFormatTypeKey) to NSNumber(unsignedInt = kCVPixelFormatType_32BGRA),
                cfKey(kCVPixelBufferWidthKey) to NSNumber(int = width),
                cfKey(kCVPixelBufferHeightKey) to NSNumber(int = height),
            ),
        )
        check(writer.canAddInput(input)) { "the writer will not take a video input" }
        writer.addInput(input)
        if (!writer.startWriting()) {
            logWarning(TAG, "no writer for frame $first: ${writer.error?.localizedDescription}")
            FileOps.delete(path)
            return null
        }
        writer.startSessionAtSourceTime(CMTimeMake(0, timescale))
        return OpenSegment(first, path, writer, input, adaptor, inBackground = !foreground.value)
    }

    private fun outputSettings(): Map<Any?, Any?> {
        val compression = mutableMapOf<Any?, Any?>(
            AVVideoAverageBitRateKey to NSNumber(int = bitRate),
            AVVideoExpectedSourceFrameRateKey to NSNumber(int = fps),
            // A keyframe a second, as on Android: scrubbing stays quick.
            AVVideoMaxKeyFrameIntervalKey to NSNumber(int = fps),
            AVVideoAllowFrameReorderingKey to NSNumber(bool = false),
        )
        if (codec == VideoCodec.H264) compression[AVVideoProfileLevelKey] = AVVideoProfileLevelH264HighAutoLevel
        return mapOf(
            AVVideoCodecKey to if (codec == VideoCodec.H265) AVVideoCodecTypeHEVC else AVVideoCodecTypeH264,
            AVVideoWidthKey to NSNumber(int = width),
            AVVideoHeightKey to NSNumber(int = height),
            AVVideoColorPropertiesKey to mapOf<Any?, Any?>(
                AVVideoColorPrimariesKey to AVVideoColorPrimaries_ITU_R_709_2,
                AVVideoTransferFunctionKey to AVVideoTransferFunction_ITU_R_709_2,
                AVVideoYCbCrMatrixKey to AVVideoYCbCrMatrix_ITU_R_709_2,
            ),
            AVVideoCompressionPropertiesKey to compression,
        )
    }

    /** Seals the open segment. Returns null if it is safely on disk, or the first frame lost with it. */
    private suspend fun sealOpen(): Int? {
        val segment = open ?: return null
        open = null
        if (segment.end == segment.first) {
            segment.cancel()
            return null
        }
        if (segment.seal()) {
            sealed += SealedSegment(segment.path, segment.first, segment.end - segment.first)
            lossStreak = 0
            return null
        }
        logWarning(TAG, "segment from frame ${segment.first} did not seal: ${segment.writer.error?.localizedDescription}")
        // Not in [sealed] and no longer [open]: nothing else would ever delete its file.
        segment.discard()
        return lose(segment.first)
    }

    /** Forgets everything from frame [from] on - open segment, later segments, spool - and returns it. */
    private fun lose(from: Int): Int {
        lossStreak = if (from == lastLoss) lossStreak + 1 else 1
        lastLoss = from
        check(lossStreak <= MAX_LOSSES_IN_A_ROW) { "the video encoder keeps failing at frame $from" }
        open?.cancel()
        open = null
        sealed.removeAll { segment -> (segment.first >= from).also { if (it) FileOps.delete(segment.path) } }
        spool.clear()
        return from
    }

    private fun recordLoss(from: Int) {
        lostFrom = minOf(lostFrom ?: from, from)
    }

    private fun takeLoss(): Int? {
        val from = lostFrom ?: return null
        lostFrom = null
        return lose(from)
    }

    private inner class OpenSegment(
        val first: Int,
        val path: String,
        val writer: AVAssetWriter,
        val input: AVAssetWriterInput,
        val adaptor: AVAssetWriterInputPixelBufferAdaptor,
        private val inBackground: Boolean,
    ) {
        var end = first
        private val openedAt = TimeSource.Monotonic.markNow()

        fun dueForRotation(onScreen: Boolean): Boolean =
            openedAt.elapsedNow() >= if (onScreen && !inBackground) FOREGROUND_ROTATION else BACKGROUND_ROTATION

        suspend fun append(frame: IntArray, index: Int): Boolean {
            val waitingSince = TimeSource.Monotonic.markNow()
            // Appending to an input that is not ready is an Objective-C exception, and
            // those end the process from Kotlin: so every append is preceded by both checks.
            while (!input.readyForMoreMediaData) {
                if (writer.status != AVAssetWriterStatusWriting) return false
                if (waitingSince.elapsedNow() > READY_TIMEOUT) return false
                delay(2)
            }
            if (writer.status != AVAssetWriterStatusWriting) return false
            return autoreleasepool { fillAndAppend(frame, index) }
        }

        private fun fillAndAppend(frame: IntArray, index: Int): Boolean {
            val pool = adaptor.pixelBufferPool ?: return false
            val buffer = memScoped {
                val created = alloc<CVPixelBufferRefVar>()
                if (CVPixelBufferPoolCreatePixelBuffer(null, pool, created.ptr) != kCVReturnSuccess) return false
                created.value
            } ?: return false
            try {
                if (CVPixelBufferLockBaseAddress(buffer, 0uL) != kCVReturnSuccess) return false
                try {
                    val base = CVPixelBufferGetBaseAddress(buffer)?.reinterpret<ByteVar>() ?: return false
                    val stride = CVPixelBufferGetBytesPerRow(buffer).toLong()
                    val rowBytes = width * 4L
                    frame.usePinned { pinned ->
                        if (stride == rowBytes) {
                            memcpy(base, pinned.addressOf(0), (rowBytes * height).toULong())
                        } else {
                            for (y in 0 until height) {
                                memcpy(base + y * stride, pinned.addressOf(y * width), rowBytes.toULong())
                            }
                        }
                    }
                } finally {
                    CVPixelBufferUnlockBaseAddress(buffer, 0uL)
                }
                val time = CMTimeMake((index - first) * ticksPerFrame, timescale)
                return adaptor.appendPixelBuffer(buffer, withPresentationTime = time)
            } finally {
                CVPixelBufferRelease(buffer)
            }
        }

        suspend fun seal(): Boolean {
            if (writer.status != AVAssetWriterStatusWriting) return false
            input.markAsFinished()
            // The edit ends exactly after the last frame, so the joined video has no gap
            // and no overlap at the seam.
            writer.endSessionAtSourceTime(CMTimeMake((end - first) * ticksPerFrame, timescale))
            val finished = withTimeoutOrNull(SEAL_TIMEOUT) {
                suspendCancellableCoroutine { done -> writer.finishWritingWithCompletionHandler { done.resume(Unit) } }
            }
            return finished != null && writer.status == AVAssetWriterStatusCompleted
        }

        fun cancel() {
            if (writer.status == AVAssetWriterStatusWriting) writer.cancelWriting()
            FileOps.delete(path)
        }

        /**
         * After a seal that failed or timed out. A writer still finishing is left to finish -
         * cancelling one mid-finish is not something AVAssetWriter promises to survive - and
         * the file goes either way.
         */
        fun discard() {
            if (writer.status == AVAssetWriterStatusWriting) {
                runCatching { writer.cancelWriting() }
            }
            FileOps.delete(path)
        }
    }

    private class SealedSegment(val path: String, val first: Int, val frames: Int)

    private sealed interface Outcome {
        data object Appended : Outcome
        data object NoWriter : Outcome
        class Lost(val from: Int) : Outcome
    }

    // ---- the end ----------------------------------------------------------------------

    /**
     * The sealed segments into [output]: the one segment as it is, or several joined without
     * re-encoding - read back and checked either way, then moved into place.
     *
     * Checked under a `.mp4` name in the working directory, never at [output]: that is the
     * export's `.part` name, and AVFoundation picks the container's parser by the extension -
     * a perfectly good MP4 called `.part` opens with no tracks at all.
     */
    private suspend fun join() {
        val frames = sealed.sumOf { it.frames }
        check(sealed.isNotEmpty() && frames > 0) { "the encoder produced no output" }
        val joined = if (sealed.size == 1) sealed.single().path else childPath(workDir, "joined.mp4")
        var attempts = 0
        while (true) {
            val failure = runCatching {
                if (sealed.size > 1) {
                    FileOps.delete(joined)
                    compose(joined)
                }
                verify(joined, frames)
                FileOps.delete(output)
                check(FileOps.rename(joined, output)) { "the video could not be moved into place" }
            }.exceptionOrNull() ?: return
            if (failure is CancellationException) throw failure
            attempts++
            logWarning(TAG, "joining ${sealed.size} segments failed (attempt $attempts)", failure)
            // AVAssetExportSession may not run in the background on older iOS; the segments
            // are untouched, so the join is simply tried again once the app is back.
            if (!foreground.value) {
                IosBackgroundExports.encoderBlocked()
                foreground.first { it }
            } else if (attempts >= JOIN_ATTEMPTS || sealed.size == 1) {
                throw failure
            }
        }
    }

    private suspend fun compose(target: String) {
        val composition = AVMutableComposition.composition()
        val track = composition.addMutableTrackWithMediaType(AVMediaTypeVideo!!, kCMPersistentTrackID_Invalid)
            ?: error("no composition track")
        track.naturalTimeScale = timescale
        var cursor = CMTimeMake(0, timescale)
        for ((i, segment) in sealed.withIndex()) {
            val asset = AVURLAsset(
                uRL = NSURL.fileURLWithPath(segment.path),
                options = mapOf<Any?, Any?>(AVURLAssetPreferPreciseDurationAndTimingKey to NSNumber(bool = true)),
            )
            @Suppress("DEPRECATION")
            val source = asset.tracksWithMediaType(AVMediaTypeVideo!!).firstOrNull() as? AVAssetTrack
                ?: error("segment ${i + 1} has no video")
            // Exactly the frames the segment holds, from its first: the seams are frame-exact
            // whatever the writer rounded the segment's own edit to.
            val start = source.timeRange.useContents { start.readValue() }
            val duration = CMTimeMake(segment.frames * ticksPerFrame, timescale)
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                val inserted = track.insertTimeRange(CMTimeRangeMake(start, duration), ofTrack = source, atTime = cursor, error = error.ptr)
                check(inserted) { "segment ${i + 1} could not be joined: ${error.value?.localizedDescription}" }
            }
            if (i == 0) track.preferredTransform = source.preferredTransform
            cursor = CMTimeAdd(cursor, duration)
        }
        val session = AVAssetExportSession(asset = composition, presetName = AVAssetExportPresetPassthrough!!)
        session.outputURL = NSURL.fileURLWithPath(target)
        session.outputFileType = AVFileTypeMPEG4
        suspendCancellableCoroutine { done ->
            done.invokeOnCancellation { session.cancelExport() }
            session.exportAsynchronouslyWithCompletionHandler { done.resume(Unit) }
        }
        check(session.status == AVAssetExportSessionStatusCompleted) {
            "the segments could not be joined: ${session.error?.localizedDescription}"
        }
    }

    /** Reads a finished file back: one video track, every frame in it, nothing missing. */
    private fun verify(path: String, frames: Int) {
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null)
        @Suppress("DEPRECATION")
        val tracks = asset.tracksWithMediaType(AVMediaTypeVideo!!)
        check(tracks.size == 1) { "the video has ${tracks.size} video tracks" }
        val track = tracks.single() as AVAssetTrack
        val counted = countSamples(asset, track)
        check(counted == frames) { "the video holds $counted of $frames frames" }
        val seconds = track.timeRange.useContents { CMTimeGetSeconds(duration.readValue()) }
        val expected = frames.toDouble() / fps
        check(kotlin.math.abs(seconds - expected) < 0.5 / fps) { "the video lasts $seconds s, not $expected s" }
    }

    private fun countSamples(asset: AVURLAsset, track: AVAssetTrack): Int = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        val reader = AVAssetReader(asset = asset, error = error.ptr) ?: error("the video cannot be read: ${error.value?.localizedDescription}")
        val output = AVAssetReaderTrackOutput(track = track, outputSettings = null)
        output.alwaysCopiesSampleData = false
        check(reader.canAddOutput(output)) { "the video cannot be read" }
        reader.addOutput(output)
        check(reader.startReading()) { "the video cannot be read: ${reader.error?.localizedDescription}" }
        var samples = 0
        while (true) {
            val buffer = autoreleasepool { output.copyNextSampleBuffer() } ?: break
            samples += CMSampleBufferGetNumSamples(buffer).toInt()
            CFRelease(buffer)
        }
        samples
    }

    internal companion object {
        private const val TAG = "IosVideoEncoder"

        /** Where segments and spooled frames live while a video is being made: tmp, never backed up. */
        private val WORK_ROOT: String = childPath(NSTemporaryDirectory(), "video-export")

        /** The same, for the sweep at launch. */
        val WORK_ROOT_PATH: String get() = WORK_ROOT

        private val FOREGROUND_ROTATION = 10.minutes
        private val BACKGROUND_ROTATION = 2.minutes
        private val READY_TIMEOUT = 30.seconds
        private val SEAL_TIMEOUT = 20.seconds
        private const val JOIN_ATTEMPTS = 2
        private const val MAX_LOSSES_IN_A_ROW = 4
        private const val FOREGROUND_REFUSALS = 3
        private const val REFUSAL_PAUSE_MILLIS = 500L

        /** A Core Foundation key as the NSString AVFoundation looks it up by. */
        private fun cfKey(key: platform.CoreFoundation.CFStringRef?): Any? = CFBridgingRelease(CFRetain(key))
    }
}

/**
 * Frames rendered while no encoder could take them, kept on disk in order.
 *
 * Raw: a frame is its pixels and nothing else, written and read back in one call each.
 * The cap is two gigabytes or a quarter of the free space, whichever is less - about
 * 240 frames at 1080p, which at the pace of a deep zoom is hours of rendering.
 */
private class FrameSpool(private val directory: String, private val pixels: Int) {
    private val frames = ArrayDeque<Int>()
    private var limitBytes = -1L

    fun first(): Int? = frames.firstOrNull()

    fun hasRoom(): Boolean {
        if (limitBytes < 0) {
            FileOps.mkdirs(directory)
            val free = (NSFileManager.defaultManager.attributesOfFileSystemForPath(directory, null)
                ?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue ?: 0L
            limitBytes = minOf(MAX_BYTES, free / 4)
        }
        return (frames.size + 1L) * pixels * 4L <= limitBytes
    }

    fun add(frame: IntArray, index: Int) {
        FileOps.mkdirs(directory)
        val file = fopen(path(index), "wb") ?: error("cannot spool frame $index")
        try {
            val written = frame.usePinned { fwrite(it.addressOf(0), 4u, pixels.toULong(), file) }
            check(written == pixels.toULong()) { "frame $index did not fit on the disk" }
        } finally {
            fclose(file)
        }
        frames.addLast(index)
    }

    fun read(index: Int, into: IntArray) {
        val file = fopen(path(index), "rb") ?: error("spooled frame $index is gone")
        try {
            val read = into.usePinned { fread(it.addressOf(0), 4u, pixels.toULong(), file) }
            check(read == pixels.toULong()) { "spooled frame $index is short" }
        } finally {
            fclose(file)
        }
    }

    fun remove(index: Int) {
        frames.remove(index)
        FileOps.delete(path(index))
    }

    fun clear() {
        frames.clear()
        FileOps.delete(directory)
    }

    private fun path(index: Int) = childPath(directory, "$index.argb")

    private companion object {
        const val MAX_BYTES = 2L * 1024 * 1024 * 1024
    }
}
