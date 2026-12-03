package info.piepgras.mandelbrotviewer

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

actual class FrameBitmap actual constructor(actual val width: Int, actual val height: Int) {
    private val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
    private val bytes = ByteArray(width * height * 4)
    private var current: ImageBitmap = ImageBitmap(width, height)

    actual val image: ImageBitmap get() = current

    actual fun setPixels(pixels: IntArray) {
        // An ARGB int laid out little-endian is B, G, R, A: Skia's BGRA_8888.
        argbToBgra(pixels, bytes)
        current = Image.makeRaster(info, bytes, width * 4).toComposeImageBitmap()
    }

    actual fun recycle() {}
}

/** ARGB ints to BGRA bytes, the layout Skia's BGRA_8888 and Core Graphics' little-endian ARGB share. */
fun argbToBgra(pixels: IntArray, bytes: ByteArray) {
    var j = 0
    for (p in pixels) {
        bytes[j] = p.toByte()
        bytes[j + 1] = (p shr 8).toByte()
        bytes[j + 2] = (p shr 16).toByte()
        bytes[j + 3] = (p shr 24).toByte()
        j += 4
    }
}
