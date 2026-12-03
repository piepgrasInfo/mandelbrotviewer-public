package info.piepgras.mandelbrotviewer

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
import kotlin.coroutines.coroutineContext
import kotlin.time.TimeSource

/**
 * One video being written: rendered frames in, a finished MP4 out.
 *
 * The platform's own encoder behind it - MediaCodec and MediaMuxer on Android
 * (`VideoEncoder`), AVAssetWriter on the iPhone (`IosVideoEncoder`). The render loop
 * in [VideoExporter] is the same for both.
 *
 * **An encoder may hand frames back.** The iPhone writes a video in segments, because
 * iOS takes the hardware encoder away from an app that leaves the screen, and a
 * segment that was open at that moment can be lost with every frame in it. Such an
 * encoder answers [encode] or [finish] with the first frame it no longer has, and the
 * loop renders from there again. Android's never does.
 */
interface FrameEncoder {
    /**
     * Encodes frame [index]: ARGB pixels, the frame's width per row. Returns the index of
     * the next frame wanted - [index] + 1, or an earlier one if frames already accepted
     * were lost and have to be rendered again.
     */
    suspend fun encode(pixels: IntArray, index: Int): Int

    /**
     * Ends the stream after the last frame. Returns null when the video is complete, or
     * the first frame that was lost and has to be rendered and encoded again before it
     * can be.
     */
    suspend fun finish(): Int?

    /**
     * The gate this export is held at. The iPhone's encoder watches it and closes its open
     * segment the moment the job is parked - not at the next frame boundary, which at depth
     * is minutes away while the job that took over is already opening an encoder of its
     * own - and opens no new one while parked. Android's keeps everything open across a
     * pause, which is how its parking always worked.
     */
    fun attach(pause: PauseGate) {}

    /**
     * Stops and frees everything. Returns true only if the file was completed - for an
     * MP4, the index written - because without that it is not a video, however many
     * frames went into it.
     */
    fun release(): Boolean
}

/** Opens a [FrameEncoder] for [width] x [height] frames at [fps], writing [output]. */
fun interface FrameEncoderFactory {
    fun open(width: Int, height: Int, fps: Int, codec: VideoCodec, output: String): FrameEncoder
}

/**
 * Renders an [AnimationPlan] frame by frame and encodes it as an MP4.
 *
 * The encoder is the platform's own: no library, no permission, and nothing leaves the
 * device. The expensive part is not the encoding, it is the fractal. A thousand-frame
 * zoom to 1e100 would ordinarily mean a thousand high-precision reference orbits;
 * instead every frame is rendered against the orbit of the *destination*, computed once
 * — perturbation only needs the reference to be a representable offset away from each
 * pixel, not in the middle of the frame. See [RenderRequest.reference].
 */
class VideoExporter(
    /** A free path in the exports directory for a new file with this extension. */
    private val newFile: (extension: String) -> String,
    private val encoders: FrameEncoderFactory,
) {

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
    ): String = withContext(Dispatchers.Default) {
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
        val startedAt = TimeSource.Monotonic.markNow()
        // Paused stretches are subtracted: they are not work, and counting them would
        // teach the estimator that this device is slower than it is.
        var pausedNanos = 0L
        fun elapsed() = (startedAt.elapsedNow().inWholeNanoseconds - pausedNanos) / 1_000_000L

        onProgress(VideoProgress.starting(frameCount))
        val orbitGeneration = pause.generation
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
        // An orbit computed across a pause - on the iPhone, while the app was away and the
        // process suspended - is not a measurement of this device; it still counts as done.
        estimator.orbitFinished(if (pause.generation == orbitGeneration) elapsed() else 0L)

        // No sweep of stale partials here. There used to be one, on the reasoning that
        // only one export ran at a time and so any `.part` lying about was a leftover
        // — but a parked render is holding an open `.part` of its own, and sweeping it
        // deleted the file out from under a job the user meant to come back to. The
        // muxer then had nothing to rename and the resumed render failed at the very
        // end, with 150 of 240 frames already in it. Leftovers are swept once at
        // process start, where nothing is in flight to be caught by it.
        val target = newFile(EXTENSION)
        val partial = ExportEntries.partialOf(target)
        var encoded = false
        var written = false
        val encoder = encoders.open(width, height, plan.fps, plan.codec, partial)
        try {
            encoder.attach(pause)
            var frame = 0
            while (true) {
                coroutineContext.ensureActive()
                // The only place an export can be held. On Android whatever the encoder has
                // open stays open across it - an MP4's index is written when the muxer stops,
                // so there is no half-file to come back to otherwise - and a frame partly fed
                // to an encoder is not a state anything could resume from.
                if (pause.isPaused) {
                    val heldFrom = TimeSource.Monotonic.markNow()
                    pause.await()
                    pausedNanos += heldFrom.elapsedNow().inWholeNanoseconds
                    coroutineContext.ensureActive()
                }
                if (frame >= frameCount) {
                    // The end of the stream is where a segmented encoder closes its last
                    // segment, and where it can still find one lost.
                    frame = encoder.finish() ?: break
                    estimator.rewound(frame)
                    continue
                }
                val frameGeneration = pause.generation
                val frameStartedAt = TimeSource.Monotonic.markNow()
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
                val next = encoder.encode(pixels, frame)
                // A frame the export was asked to hold during is not a clean sample of
                // this device's speed. On the iPhone the request comes as the app leaves
                // the screen, and the frame in flight then sits in a suspended process
                // for as long as the user is away: timing it would bill the next export
                // for the user's lunch break. The frame still counts as done.
                val held = pause.isPaused || pause.generation != frameGeneration
                estimator.frameFinished(frame, if (held) 0L else frameStartedAt.elapsedNow().inWholeMilliseconds)
                if (next <= frame) estimator.rewound(next)
                frame = next
                onProgress(
                    VideoProgress(
                        phase = ExportPhase.Frames,
                        framesDone = frame,
                        frameCount = frameCount,
                        elapsedMillis = elapsed(),
                        remainingMillis = estimator.remainingMillis(),
                        fraction = estimator.fractionDone(1f, frame),
                    )
                )
            }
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
            written = encoded && muxed && FileOps.rename(partial, target)
            if (!written) FileOps.delete(partial)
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
        const val MIME_TYPE = ExportFormats.VIDEO_MIME_TYPE
        const val EXTENSION = ExportFormats.VIDEO_EXTENSION
    }
}
