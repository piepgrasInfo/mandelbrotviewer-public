package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.Viewport
import info.piepgras.mandelbrotviewer.fractal.ZoomEasing
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal

/**
 * A view, in a form that survives being written down.
 *
 * Coordinates as decimal *strings* for the reason they are strings everywhere else in
 * this app: a deep one carries a hundred and twenty significant digits and there is no
 * JSON number that survives the round trip. The span is a double because it is one —
 * a magnitude, not a position.
 */
@Serializable
data class ViewportSpec(
    val centerRe: String,
    val centerIm: String,
    val span: Double,
) {
    fun toViewport(): Viewport = Viewport(BigDecimal(centerRe), BigDecimal(centerIm), span)

    companion object {
        fun of(viewport: Viewport) = ViewportSpec(
            centerRe = viewport.centerRe.toPlainString(),
            centerIm = viewport.centerIm.toPlainString(),
            span = viewport.span,
        )
    }
}

/** How a render is to be coloured, which is not part of where it is. */
@Serializable
data class AppearanceSpec(
    val paletteId: String = Palettes.DEFAULT.id,
    val colorCycle: Float = ViewerPrefs.DEFAULT_COLOR_CYCLE,
    val colorOffset: Float = 0f,
    val detail: Float = 1f,
)

/**
 * Everything needed to reproduce one export, and nothing about where or when it runs.
 *
 * Kept separate from [ExportJob] deliberately: the job is this device's bookkeeping —
 * its place in the queue, how long it has been running, what became of it — while the
 * spec is the render itself, and is the thing that can be written to a file, handed to
 * another machine, and rendered there to the same pixels. See `docs/job-format.md`.
 */
@Serializable
sealed interface JobSpec {

    val appearance: AppearanceSpec

    /** The Julia parameter, or null for the Mandelbrot set. */
    val juliaRe: String?
    val juliaIm: String?

    val resolution: ExportResolution

    /**
     * The screen as it was when the job was made, in pixels.
     *
     * Only [ExportResolution.SCREEN] uses it, but every spec carries it, because
     * "the screen" has to mean the screen the user was looking at — not whatever
     * device picks the job up an hour later, or on the other side of a handoff.
     */
    val screenWidth: Int
    val screenHeight: Int

    @Serializable
    @SerialName("video")
    data class Video(
        val start: ViewportSpec,
        val end: ViewportSpec,
        val durationSeconds: Int = AnimationPlan.DEFAULT_DURATION,
        val fps: Int = AnimationPlan.DEFAULT_FPS,
        override val resolution: ExportResolution = ExportResolution.FULL_HD,
        val codec: VideoCodec = VideoCodec.H264,
        val easing: ZoomEasing = ZoomEasing.SMOOTH,
        /** The pixels of [ExportResolution.CUSTOM]; zero for every other size. */
        val customWidth: Int = 0,
        val customHeight: Int = 0,
        override val juliaRe: String? = null,
        override val juliaIm: String? = null,
        override val appearance: AppearanceSpec = AppearanceSpec(),
        override val screenWidth: Int = DEFAULT_SCREEN_WIDTH,
        override val screenHeight: Int = DEFAULT_SCREEN_HEIGHT,
    ) : JobSpec

    @Serializable
    @SerialName("image")
    data class Image(
        val viewport: ViewportSpec,
        override val resolution: ExportResolution = ExportResolution.FULL_HD,
        /** The pixels of [ExportResolution.CUSTOM]; zero for every other size. */
        val customWidth: Int = 0,
        val customHeight: Int = 0,
        override val juliaRe: String? = null,
        override val juliaIm: String? = null,
        override val appearance: AppearanceSpec = AppearanceSpec(),
        override val screenWidth: Int = DEFAULT_SCREEN_WIDTH,
        override val screenHeight: Int = DEFAULT_SCREEN_HEIGHT,
    ) : JobSpec

    val kind: FractalKind
        get() {
            val re = juliaRe
            val im = juliaIm
            return if (re != null && im != null) {
                FractalKind.Julia(BigDecimal(re), BigDecimal(im))
            } else {
                FractalKind.Mandelbrot
            }
        }

    companion object {
        /** A phone, for a spec that arrived without one. */
        const val DEFAULT_SCREEN_WIDTH = 1080
        const val DEFAULT_SCREEN_HEIGHT = 1920

        fun of(
            plan: AnimationPlan,
            appearance: AppearanceSpec,
            screenWidth: Int,
            screenHeight: Int,
        ): Video {
            val julia = plan.kind as? FractalKind.Julia
            return Video(
                start = ViewportSpec.of(plan.start),
                end = ViewportSpec.of(plan.end),
                durationSeconds = plan.durationSeconds,
                fps = plan.fps,
                resolution = plan.size,
                customWidth = plan.customWidth,
                customHeight = plan.customHeight,
                codec = plan.codec,
                easing = plan.easing,
                juliaRe = julia?.cRe?.toPlainString(),
                juliaIm = julia?.cIm?.toPlainString(),
                appearance = appearance,
                screenWidth = screenWidth.coerceAtLeast(1),
                screenHeight = screenHeight.coerceAtLeast(1),
            )
        }

        fun of(
            kind: FractalKind,
            viewport: Viewport,
            resolution: ExportResolution,
            appearance: AppearanceSpec,
            screenWidth: Int,
            screenHeight: Int,
            customWidth: Int = 0,
            customHeight: Int = 0,
        ): Image {
            val julia = kind as? FractalKind.Julia
            return Image(
                viewport = ViewportSpec.of(viewport),
                resolution = resolution,
                customWidth = customWidth,
                customHeight = customHeight,
                juliaRe = julia?.cRe?.toPlainString(),
                juliaIm = julia?.cIm?.toPlainString(),
                appearance = appearance,
                screenWidth = screenWidth.coerceAtLeast(1),
                screenHeight = screenHeight.coerceAtLeast(1),
            )
        }
    }
}

/** The animation plan a video spec describes. */
fun JobSpec.Video.toPlan(): AnimationPlan = AnimationPlan(
    kind = kind,
    start = start.toViewport(),
    end = end.toViewport(),
    durationSeconds = durationSeconds,
    fps = fps,
    size = resolution,
    customWidth = customWidth,
    customHeight = customHeight,
    codec = codec,
    easing = easing,
)
