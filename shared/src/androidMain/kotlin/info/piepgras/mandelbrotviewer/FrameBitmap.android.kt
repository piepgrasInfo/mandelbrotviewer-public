package info.piepgras.mandelbrotviewer

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap

actual class FrameBitmap actual constructor(actual val width: Int, actual val height: Int) {
    private val bitmap = createBitmap(width, height)
    actual val image: ImageBitmap = bitmap.asImageBitmap()

    actual fun setPixels(pixels: IntArray) = bitmap.setPixels(pixels, 0, width, 0, 0, width, height)

    actual fun recycle() = bitmap.recycle()
}
