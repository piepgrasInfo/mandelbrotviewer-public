package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Viewport
import info.piepgras.mandelbrotviewer.fractal.ZoomEasing
import info.piepgras.mandelbrotviewer.fractal.ZoomPath

/**
 * Everything the user chose about an animation: where it starts, where it ends, and
 * how long it takes to get there.
 *
 * The two ends are viewports of the same [kind] — you cannot animate from the
 * Mandelbrot set into a Julia set, because they are not the same plane, and a path
 * between them would not mean anything.
 */
data class AnimationPlan(
    val kind: FractalKind = FractalKind.Mandelbrot,
    val start: Viewport = Viewport.HOME,
    val end: Viewport = Viewport.HOME,
    val durationSeconds: Int = DEFAULT_DURATION,
    val fps: Int = DEFAULT_FPS,
    val size: ExportResolution = ExportResolution.FULL_HD,
    /** The pixels of [ExportResolution.CUSTOM]; zero for every other size. */
    val customWidth: Int = 0,
    val customHeight: Int = 0,
    val codec: VideoCodec = VideoCodec.H264,
    val easing: ZoomEasing = ZoomEasing.SMOOTH,
) {
    val frameCount: Int get() = (durationSeconds * fps).coerceIn(MIN_FRAMES, MAX_FRAMES)

    fun path(): ZoomPath = ZoomPath(start, end, frameCount, easing)

    /** True when the two ends frame the same thing, which would make a still, not a zoom. */
    val isDegenerate: Boolean get() = start == end

    companion object {
        /**
         * Where an animation ending at [viewport] should begin, by default.
         *
         * Normally the fractal's whole-set view, so the default plan is "dive from the
         * top down to here". But opening the animation screen straight from the
         * whole-set view — which is where the app starts, and where a Julia set always
         * opens — would make both ends the same view and greet the user with an error
         * on a screen they have just asked for. Pulling the start back to the furthest
         * the viewer zooms out gives them a real zoom onto what they are looking at
         * instead, and is never degenerate because [Viewport.MAX_SPAN] is strictly
         * wider than any fractal's home view.
         */
        fun defaultStart(kind: FractalKind, viewport: Viewport): Viewport {
            val home = kind.home
            return if (home == viewport) viewport.withSpan(Viewport.MAX_SPAN) else home
        }

        val DURATIONS = listOf(5, 10, 20, 30)
        val FRAME_RATES = listOf(24, 30, 60)

        const val DEFAULT_DURATION = 10
        const val DEFAULT_FPS = 30

        /** What a custom length may ask for: a second, to half an hour. */
        const val MIN_DURATION = 1
        const val MAX_DURATION = 1800

        /** What a custom frame rate may ask for: film's 24 to twice a screen's refresh. */
        const val MIN_FPS = 5
        const val MAX_FPS = 120

        /** A two-frame animation is the shortest thing that is still a movement. */
        const val MIN_FRAMES = 2

        /**
         * Half an hour at the fastest frame rate a plan may name. The limit exists
         * so the frame array in the cost model has a ceiling, not to talk the user
         * out of a long zoom they asked for by name.
         */
        const val MAX_FRAMES = MAX_DURATION * MAX_FPS
    }
}
