package info.piepgras.mandelbrotviewer

import java.nio.ByteBuffer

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
