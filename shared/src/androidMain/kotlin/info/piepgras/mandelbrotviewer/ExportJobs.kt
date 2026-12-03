package info.piepgras.mandelbrotviewer

import android.app.ActivityManager
import android.content.Context

/**
 * The largest export this device is allowed to attempt, from its actual memory.
 *
 * The picture is the only thing that exists whole - the escape values and the
 * colours are one band at a time - so the budget is about the bitmap: four bytes
 * a pixel, out of a total memory that has a system to run as well. A device is
 * never promised more than [ExportDimensions.MAX_PIXELS], whatever it has.
 *
 * Shared between the queue, which enforces it, and the chooser, which tells the
 * user before a job is queued that would only fail once it ran.
 */
object ExportBudget {

    fun maxPixels(context: Context): Long {
        val info = ActivityManager.MemoryInfo()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        manager.getMemoryInfo(info)
        val budget = (info.totalMem / BYTES_PER_EXPORTED_PIXEL).coerceAtLeast(MIN_EXPORT_PIXELS)
        return minOf(budget, ExportDimensions.MAX_PIXELS)
    }

    private const val BYTES_PER_EXPORTED_PIXEL = 24L

    /** Even a small phone can hold an 8K picture, whose bitmap is 132 MB. */
    private const val MIN_EXPORT_PIXELS = 40_000_000L
}
