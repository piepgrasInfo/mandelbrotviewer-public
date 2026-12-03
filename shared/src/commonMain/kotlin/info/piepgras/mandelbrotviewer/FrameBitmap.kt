package info.piepgras.mandelbrotviewer

import androidx.compose.ui.graphics.ImageBitmap

/**
 * The picture the viewer draws: a bitmap the size of the canvas that each refinement pass
 * is written into. Android keeps one android.graphics.Bitmap and overwrites it in place, as
 * it always did; iOS makes a Skia raster image of each pass. Read [image] after
 * [setPixels]: on iOS it is a new image every time.
 */
expect class FrameBitmap(width: Int, height: Int) {
    val width: Int
    val height: Int
    val image: ImageBitmap

    /** Overwrites the whole bitmap with [pixels]: ARGB, row by row, [width] per row. */
    fun setPixels(pixels: IntArray)

    fun recycle()
}
