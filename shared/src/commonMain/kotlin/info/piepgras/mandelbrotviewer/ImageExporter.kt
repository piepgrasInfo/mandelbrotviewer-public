package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.FractalRenderer
import info.piepgras.mandelbrotviewer.fractal.IterationBudget
import info.piepgras.mandelbrotviewer.fractal.OrbitCache
import info.piepgras.mandelbrotviewer.fractal.Palette
import info.piepgras.mandelbrotviewer.fractal.RenderRequest
import info.piepgras.mandelbrotviewer.fractal.Viewport
import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

/**
 * Where a picture's rows go as they are rendered, and how they become a PNG.
 *
 * Rows arrive in order, top to bottom, each exactly once: the whole frame in one call
 * for an ordinary export, a band at a time for a large one. What a writer does with
 * them is the platform's business - Android fills a Bitmap and compresses it at the
 * end, as it always did; the iPhone streams them through [PngStreamWriter] and never
 * holds the picture whole.
 */
interface ImageWriter {
    /** The next [rows] rows of the picture: ARGB, width per row, from the start of [pixels]. */
    fun writeRows(pixels: IntArray, rows: Int)

    /** Completes the file. Every row has been written by now. */
    fun finish()

    /** Frees whatever the writer holds, finished or not. Deletes nothing. */
    fun close()
}

/** Opens an [ImageWriter] for a [width] x [height] picture written to [path]. */
fun interface ImageWriterFactory {
    fun open(width: Int, height: Int, path: String): ImageWriter
}

/**
 * Renders the current view at a chosen resolution and writes it out as a PNG.
 *
 * The viewport is resolution-independent — [Viewport.span] measures the shorter edge
 * of the frame in complex units, not in pixels — so exporting at four times the
 * screen size reframes nothing; it resolves the same region more finely.
 *
 * Frames larger than [WHOLE_FRAME_PIXELS] are rendered in horizontal bands: a
 * 16K picture holds its bitmap and nothing else — the escape values and the
 * colours exist one band at a time, and a band is a few rows. Without that, a
 * 15360x8640 export would need a third of a gigabyte of escape values before it
 * drew a pixel, and would end as an OutOfMemoryError on every phone that dared
 * to try. All bands share one reference orbit, computed about the frame's centre —
 * the same economy the zoom animation makes.
 *
 * The file is written under its `.part` name and renamed when it is whole, as a
 * video is: a process killed halfway through writing leaves nothing the Exports
 * screen would list as a picture.
 */
class ImageExporter(
    /** A free path in the exports directory for a new file with this extension. */
    private val newFile: (extension: String) -> String,
    private val writers: ImageWriterFactory,
    /** Beyond this many pixels the picture is rendered in bands; a parameter so a test can reach it. */
    private val wholeFramePixels: Long = WHOLE_FRAME_PIXELS,
    private val bandRows: Int = BAND_ROWS,
) {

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
        customWidth: Int = 0,
        customHeight: Int = 0,
        maxPixels: Long = ExportDimensions.MAX_PIXELS,
    ): String = withContext(Dispatchers.Default) {
        val (width, height) = dimensionsFor(size, aspectWidth, aspectHeight, customWidth, customHeight)
        val pixels = width.toLong() * height
        require(pixels <= maxPixels) { "this device cannot hold a $width x $height image" }
        val maxIter = IterationBudget.forViewport(viewport, detail)
        val target = newFile(EXTENSION)
        val partial = ExportEntries.partialOf(target)
        val writer = writers.open(width, height, partial)
        var written = false
        try {
            if (pixels > wholeFramePixels) {
                renderInBands(kind, viewport, width, height, maxIter, palette, colorCycle, colorOffset, writer, onProgress)
            } else {
                renderWhole(kind, viewport, width, height, maxIter, palette, colorCycle, colorOffset, writer, onProgress)
            }
            writer.finish()
            written = FileOps.rename(partial, target)
            check(written) { "the picture could not be saved" }
            onProgress(1f)
            target
        } finally {
            writer.close()
            if (!written) FileOps.delete(partial)
        }
    }

    private suspend fun renderWhole(
        kind: FractalKind,
        viewport: Viewport,
        width: Int,
        height: Int,
        maxIter: Int,
        palette: Palette,
        colorCycle: Float,
        colorOffset: Float,
        writer: ImageWriter,
        onProgress: (Float) -> Unit,
    ) {
        val values = FloatArray(width * height)
        val renderer = FractalRenderer()
        val outcome = renderer.render(
            RenderRequest(viewport, width, height, maxIter, kind),
            values,
            OrbitCache(),
            onOrbitProgress = { onProgress(it * ORBIT_SHARE) },
            onPass = { pass ->
                val done = 1f - (pass.step / (FractalRenderer.INITIAL_STEP * 2f))
                onProgress(ORBIT_SHARE + done * (1f - ORBIT_SHARE))
            },
        ) ?: throw ExportCancelledException()
        val pixels = IntArray(width * height)
        palette.colorize(outcome.values, pixels, colorCycle, colorOffset)
        writer.writeRows(pixels, height)
    }

    /**
     * One band at a time, into the writer: the band's buffers are reused, so the
     * memory beyond what the writer keeps is one band, whatever the picture's size.
     */
    private suspend fun renderInBands(
        kind: FractalKind,
        viewport: Viewport,
        width: Int,
        height: Int,
        maxIter: Int,
        palette: Palette,
        colorCycle: Float,
        colorOffset: Float,
        writer: ImageWriter,
        onProgress: (Float) -> Unit,
    ) {
        val renderer = FractalRenderer()
        // One orbit for the whole picture: every band's request names the frame's
        // own centre as its reference, and the cache answers the second band from
        // memory. It is the animation's economy, borrowed for a still.
        val orbits = OrbitCache()
        val bandHeight = bandRows
        val bands = ceil(height / bandHeight.toDouble()).toInt()
        val values = FloatArray(width * bandHeight)
        val pixels = IntArray(width * bandHeight)
        var orbitDone = false
        for (band in 0 until bands) {
            val y0 = band * bandHeight
            val y1 = minOf(y0 + bandHeight, height)
            val rows = y1 - y0
            val bandTop = bandViewport(viewport, y0, y1, width, height)
            val outcome = renderer.render(
                RenderRequest(bandTop, width, rows, maxIter, kind, reference = viewport),
                values,
                orbits,
                onOrbitProgress = { done ->
                    if (!orbitDone) onProgress(done * ORBIT_SHARE)
                },
            ) ?: throw ExportCancelledException()
            orbitDone = true
            palette.colorize(
                outcome.values,
                pixels,
                colorCycle,
                colorOffset,
                from = 0,
                to = width * rows,
            )
            writer.writeRows(pixels, rows)
            val share = 1f - ORBIT_SHARE
            onProgress(ORBIT_SHARE + (band + 1).toFloat() / bands * share)
        }
    }

    /**
     * The viewport whose frame is the rows [y0, y1) of the full picture: the same
     * per-pixel distance in the plane, re-centred on the band.
     *
     * A band is a frame of [frameWidth] x rows whose pixel span must equal the full
     * frame's, so that the band lands on the same pixels the whole picture would
     * have. Its span is therefore rows * pixelSpan — unless the band is taller than
     * the frame is wide, when the shorter edge is the width.
     */
    internal fun bandViewport(
        frame: Viewport,
        y0: Int,
        y1: Int,
        frameWidth: Int,
        frameHeight: Int,
    ): Viewport {
        val pixelSpan = frame.pixelSpan(frameWidth, frameHeight)
        val rows = y1 - y0
        val bandSpan = minOf(rows, frameWidth) * pixelSpan
        require(bandSpan >= Viewport.MIN_SPAN) {
            "the view is too deep for a picture this large; export at a smaller size"
        }
        // Row y's centre sits at Im = centre + (frameHeight/2 - y - 0.5) * pixelSpan,
        // so the band's centre is the frame's centre shifted by its centre row.
        val centreRowOffset = frameHeight / 2.0 - (y0 + y1 - 1) / 2.0 - 0.5
        // java.math's BigDecimal(double, MathContext), spelled as the exact conversion
        // rounded afterwards - the same value, and the form both platforms declare.
        val shift = BigDecimal(centreRowOffset * pixelSpan).round(MathContext(40, RoundingMode.HALF_EVEN))
        // The addition happens at the frame's own precision plus room for the shift,
        // so re-centring never moves a pixel; the Viewport's own rounding then keeps
        // more digits than the frame had, never fewer.
        val context = MathContext(frame.decimalDigits + 12, RoundingMode.HALF_EVEN)
        return Viewport(frame.centerRe, frame.centerIm.add(shift, context), bandSpan)
    }

    fun dimensionsFor(
        size: ExportResolution,
        aspectWidth: Int,
        aspectHeight: Int,
        customWidth: Int = 0,
        customHeight: Int = 0,
    ): Pair<Int, Int> =
        ExportDimensions.forSizeCapped(size, aspectWidth, aspectHeight, customWidth, customHeight)

    companion object {
        const val MIME_TYPE = ExportFormats.IMAGE_MIME_TYPE
        const val EXTENSION = ExportFormats.IMAGE_EXTENSION

        /** Share of the progress bar given to the reference orbit before pixels start. */
        const val ORBIT_SHARE = 0.25f

        /** Beyond this, the escape values and colours are held a band at a time. */
        const val WHOLE_FRAME_PIXELS = 16_000_000L

        /** Rows per band: small enough to be a few tens of megabytes at 16K wide. */
        const val BAND_ROWS = 256
    }
}
