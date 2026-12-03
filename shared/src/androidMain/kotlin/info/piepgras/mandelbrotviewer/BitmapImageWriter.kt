package info.piepgras.mandelbrotviewer

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import java.io.File

/**
 * Android's [ImageWriter]: the picture is filled into a Bitmap a band at a time and
 * compressed to PNG at the end, which is what the image export always did here. The
 * bitmap is the one thing that exists whole - see [ExportBudget] for what that costs.
 */
class BitmapImageWriter(private val width: Int, height: Int, private val path: String) : ImageWriter {

    private val bitmap: Bitmap = createBitmap(width, height)
    private var nextRow = 0

    init {
        // Holds the name from the start, as a render in progress must: ExportEntries.freeName
        // treats a name as free while neither the file nor its .part exists.
        File(path).createNewFile()
    }

    override fun writeRows(pixels: IntArray, rows: Int) {
        bitmap.setPixels(pixels, 0, width, 0, nextRow, width, rows)
        nextRow += rows
    }

    override fun finish() {
        File(path).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    override fun close() {
        bitmap.recycle()
    }

    companion object : ImageWriterFactory {
        override fun open(width: Int, height: Int, path: String): ImageWriter = BitmapImageWriter(width, height, path)
    }
}
