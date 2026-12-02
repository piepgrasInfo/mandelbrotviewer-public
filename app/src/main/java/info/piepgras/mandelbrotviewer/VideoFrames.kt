package info.piepgras.mandelbrotviewer

import java.nio.ByteBuffer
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

/**
 * Turning a frame on its side for an encoder that will not take it upright.
 *
 * Hardware encoders allow less height than width, so a portrait frame the size of the
 * screen is refused as it stands and accepted as its own landscape. The frame is
 * stored rotated a quarter turn anticlockwise and the file carries a 90-degree
 * rotation hint, which every player applies clockwise on playback and which brings
 * the picture back upright. This is exactly how a phone camera records portrait video.
 */
object FrameRotation {

    /** The rotation hint that goes with [rotateForUpright]: what the player applies, clockwise. */
    const val ORIENTATION_HINT_DEGREES = 90

    /**
     * Writes the [width] x [height] frame [source] into [target] as a [height] x [width]
     * frame rotated a quarter turn anticlockwise, so that a clockwise quarter turn on
     * playback restores it.
     */
    fun rotateForUpright(source: IntArray, width: Int, height: Int, target: IntArray) {
        require(target.size >= width * height) { "target holds ${target.size} pixels, frame needs ${width * height}" }
        // Stored pixel (x', y') in the height-wide frame is source (width - 1 - y', x').
        for (yy in 0 until width) {
            val sourceColumn = width - 1 - yy
            val row = yy * height
            for (xx in 0 until height) {
                target[row + xx] = source[xx * width + sourceColumn]
            }
        }
    }
}

/**
 * ARGB pixels into the YUV 4:2:0 planes a video encoder wants.
 *
 * The planes are addressed through the strides the codec reports rather than assumed
 * to be tightly packed, because they are not: encoders pad rows, and the two chroma
 * planes are often two views of one interleaved buffer (NV12), where consecutive
 * samples are two bytes apart. Writing through [rowStride] and [pixelStride] covers
 * every layout without asking which one it is.
 *
 * The coefficients are BT.601 studio range — 16..235 for luma, 16..240 for chroma —
 * which is what an H.264 stream without explicit colour metadata is interpreted as.
 */
object YuvPlanes {

    fun writeLuma(
        argb: IntArray,
        width: Int,
        height: Int,
        out: ByteBuffer,
        rowStride: Int,
        pixelStride: Int,
    ) {
        for (y in 0 until height) {
            val row = y * width
            val base = y * rowStride
            for (x in 0 until width) {
                val color = argb[row + x]
                out.put(base + x * pixelStride, luma(red(color), green(color), blue(color)))
            }
        }
    }

    /**
     * Chroma is written at half resolution in both directions, from the average of
     * each 2x2 block of pixels. Averaging the colours before converting rather than
     * sampling one corner of the block matters here: a fractal's colour can reverse
     * between neighbouring pixels, and point sampling turns that into speckle.
     */
    fun writeChroma(
        argb: IntArray,
        width: Int,
        height: Int,
        u: ByteBuffer,
        uRowStride: Int,
        uPixelStride: Int,
        v: ByteBuffer,
        vRowStride: Int,
        vPixelStride: Int,
    ) {
        val chromaWidth = (width + 1) / 2
        val chromaHeight = (height + 1) / 2
        for (cy in 0 until chromaHeight) {
            val y0 = cy * 2
            val y1 = minOf(y0 + 1, height - 1)
            val topRow = y0 * width
            val bottomRow = y1 * width
            for (cx in 0 until chromaWidth) {
                val x0 = cx * 2
                val x1 = minOf(x0 + 1, width - 1)
                val topLeft = argb[topRow + x0]
                val topRight = argb[topRow + x1]
                val bottomLeft = argb[bottomRow + x0]
                val bottomRight = argb[bottomRow + x1]
                val r = (red(topLeft) + red(topRight) + red(bottomLeft) + red(bottomRight)) shr 2
                val g = (green(topLeft) + green(topRight) + green(bottomLeft) + green(bottomRight)) shr 2
                val b = (blue(topLeft) + blue(topRight) + blue(bottomLeft) + blue(bottomRight)) shr 2
                u.put(cy * uRowStride + cx * uPixelStride, chromaU(r, g, b))
                v.put(cy * vRowStride + cx * vPixelStride, chromaV(r, g, b))
            }
        }
    }

    /** Tightly packed I420, for a codec that will not hand out a strided image. */
    fun writeI420(argb: IntArray, width: Int, height: Int, out: ByteBuffer): Int {
        val lumaSize = width * height
        val chromaWidth = (width + 1) / 2
        val chromaHeight = (height + 1) / 2
        val chromaSize = chromaWidth * chromaHeight
        writeLuma(argb, width, height, out, rowStride = width, pixelStride = 1)
        writeChroma(
            argb, width, height,
            sliceAt(out, lumaSize), chromaWidth, 1,
            sliceAt(out, lumaSize + chromaSize), chromaWidth, 1,
        )
        return lumaSize + 2 * chromaSize
    }

    /**
     * A view of [buffer] starting at [offset].
     *
     * Spelled out over three statements because `Buffer.position(int)` only gained its
     * covariant `ByteBuffer` return type in Java 9, and the platform this runs on
     * still declares the Java 8 signature.
     */
    private fun sliceAt(buffer: ByteBuffer, offset: Int): ByteBuffer {
        val view = buffer.duplicate()
        view.position(offset)
        return view.slice()
    }

    private fun red(color: Int) = (color shr 16) and 0xFF

    private fun green(color: Int) = (color shr 8) and 0xFF

    private fun blue(color: Int) = color and 0xFF

    private fun luma(r: Int, g: Int, b: Int): Byte =
        clamp(((66 * r + 129 * g + 25 * b + 128) shr 8) + 16)

    private fun chromaU(r: Int, g: Int, b: Int): Byte =
        clamp(((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128)

    private fun chromaV(r: Int, g: Int, b: Int): Byte =
        clamp(((112 * r - 94 * g - 18 * b + 128) shr 8) + 128)

    private fun clamp(value: Int): Byte = value.coerceIn(0, 255).toByte()
}
