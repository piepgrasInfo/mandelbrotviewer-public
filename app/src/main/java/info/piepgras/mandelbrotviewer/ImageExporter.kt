package info.piepgras.mandelbrotviewer

import android.graphics.Bitmap
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.FractalRenderer
import info.piepgras.mandelbrotviewer.fractal.IterationBudget
import info.piepgras.mandelbrotviewer.fractal.OrbitCache
import info.piepgras.mandelbrotviewer.fractal.Palette
import info.piepgras.mandelbrotviewer.fractal.RenderRequest
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders the current view at a chosen resolution and writes it out as a PNG.
 *
 * The viewport is resolution-independent — [Viewport.span] measures the shorter edge
 * of the frame in complex units, not in pixels — so exporting at four times the
 * screen size reframes nothing; it resolves the same region more finely.
 */
class ImageExporter(private val store: ExportStore) {

    suspend fun export(
        kind: FractalKind,
        viewport: Viewport,
        size: ExportResolution,
        aspectWidth: Int,
        aspectHeight: Int,
        detail: Float,
        palette: Palette,
        colorCycle: Float,
        colorOffset: Float,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.Default) {
        val (width, height) = dimensionsFor(size, aspectWidth, aspectHeight)
        val maxIter = IterationBudget.forViewport(viewport, detail)
        val values = FloatArray(width * height)
        val renderer = FractalRenderer()
        val outcome = renderer.render(
            RenderRequest(viewport, width, height, maxIter, kind),
            values,
            OrbitCache(),
            onOrbitProgress = { onProgress(it * ORBIT_SHARE) },
            onPass = { pass ->
                // Passes go 8, 4, 2, 1; treat each as a quarter of the remaining bar.
                val done = 1f - (pass.step / (FractalRenderer.INITIAL_STEP * 2f))
                onProgress(ORBIT_SHARE + done * (1f - ORBIT_SHARE))
            },
        ) ?: throw ExportCancelledException()

        val pixels = IntArray(width * height)
        palette.colorize(outcome.values, pixels, colorCycle, colorOffset)
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        try {
            val target = store.newFile(EXTENSION)
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            onProgress(1f)
            target
        } finally {
            bitmap.recycle()
        }
    }

    fun dimensionsFor(size: ExportResolution, aspectWidth: Int, aspectHeight: Int): Pair<Int, Int> =
        ExportDimensions.forSize(size, aspectWidth, aspectHeight)

    companion object {
        const val MIME_TYPE = "image/png"
        const val EXTENSION = "png"

        /** Share of the progress bar given to the reference orbit before pixels start. */
        private const val ORBIT_SHARE = 0.25f
    }
}

class ExportCancelledException : Exception("export was cancelled")
