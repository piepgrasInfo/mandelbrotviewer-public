package info.piepgras.mandelbrotviewer

import kotlin.math.roundToInt

/**
 * Works out the pixel dimensions of a video.
 *
 * Kept apart from the encoder, like [ExportDimensions], because it is arithmetic with
 * a rule in it and the encoder needs a device.
 */
object VideoDimensions {

    /**
     * Both edges are rounded to an even number of pixels, because 4:2:0 chroma is
     * sampled in 2x2 blocks and half a block is not a thing a codec can be handed.
     *
     * Not sixteen, tempting though the macroblock is: 1080 is not a multiple of
     * sixteen, so rounding to one would turn a perfectly ordinary Full HD frame into
     * 1088 pixels tall. Encoders already pad to the macroblock grid internally and
     * emit a crop rectangle saying what the real size was — that is exactly how every
     * 1920x1080 video in the world is stored.
     */
    const val BLOCK = 2

    /** The frame for a resolution: the standard sizes as they are, the screen rounded to even. */
    fun forSize(
        size: ExportResolution,
        surfaceWidth: Int,
        surfaceHeight: Int,
        customWidth: Int = 0,
        customHeight: Int = 0,
    ): Pair<Int, Int> {
        val (width, height) = ExportDimensions.forSizeCapped(size, surfaceWidth, surfaceHeight, customWidth, customHeight)
        return round(width) to round(height)
    }

    /**
     * Bits per second for a frame size, rate and codec, generous because fractals are
     * all detail. The newer codecs get proportionally fewer bits for the same picture;
     * that is the point of choosing one.
     */
    fun bitRate(width: Int, height: Int, fps: Int, codec: VideoCodec = VideoCodec.H264): Int {
        val bits = width.toDouble() * height * fps * BITS_PER_PIXEL * codec.bitRateFactor
        return bits.coerceIn(MIN_BIT_RATE.toDouble(), MAX_BIT_RATE.toDouble()).toInt()
    }

    private fun round(value: Int): Int {
        val blocks = (value.toDouble() / BLOCK).roundToInt().coerceAtLeast(1)
        return blocks * BLOCK
    }

    /**
     * A flat photograph compresses at around 0.05 bits per pixel per frame. A zoom
     * into the boundary of the Mandelbrot set is filaments at the pixel scale in
     * every frame, all of it moving, and at that rate it turns to mush.
     */
    private const val BITS_PER_PIXEL = 0.15
    private const val MIN_BIT_RATE = 1_000_000
    private const val MAX_BIT_RATE = 60_000_000
}
