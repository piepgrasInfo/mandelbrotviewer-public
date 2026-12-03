package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.imageio.ImageIO

/**
 * The shared render loops of the two exporters, with the platform's writers replaced:
 * a real PNG writer for pictures (the iPhone's, which the JVM can read back), and a
 * scripted encoder for videos, so the loop's bargain with an encoder that hands
 * frames back - the iPhone's segments - is checked without a device.
 */
class ExportersTest {

    @get:Rule
    val folder = TemporaryFolder()

    private var counter = 0
    private fun newFile(extension: String): String =
        ExportEntries.freeName(folder.root.path, "export-${counter++}.$extension")

    private fun exportPicture(exporter: ImageExporter, width: Int, height: Int, viewport: Viewport = Viewport.HOME): String =
        runBlocking {
            exporter.export(
                kind = FractalKind.Mandelbrot,
                viewport = viewport,
                size = ExportResolution.CUSTOM,
                aspectWidth = width,
                aspectHeight = height,
                detail = 0.5f,
                palette = Palettes.DEFAULT,
                colorCycle = ViewerPrefs.DEFAULT_COLOR_CYCLE,
                colorOffset = 0f,
                onProgress = {},
                customWidth = width,
                customHeight = height,
            )
        }

    private fun pixels(path: String): IntArray {
        val image = ImageIO.read(File(path))
        return IntArray(image.width * image.height) { image.getRGB(it % image.width, it / image.width) }
    }

    @Test
    fun `a picture rendered in bands is the picture rendered whole`() {
        val width = 96
        val height = 61 // not a multiple of the band height, so the last band is short
        val view = Viewport.HOME.withSpan(0.8)
        val whole = exportPicture(ImageExporter(::newFile, PngStreamWriter), width, height, view)
        val banded = exportPicture(
            ImageExporter(::newFile, PngStreamWriter, wholeFramePixels = 0L, bandRows = 7),
            width, height, view,
        )

        val a = pixels(whole)
        val b = pixels(banded)
        assertEquals(a.size, b.size)
        // Re-centring a band moves no pixel; allow for the last bit of a double.
        val differing = a.indices.count { a[it] != b[it] }
        assertTrue("$differing of ${a.size} pixels differ", differing <= a.size / 200)
    }

    @Test
    fun `a finished picture is listed under its own name and nothing else is left`() {
        val path = exportPicture(ImageExporter(::newFile, PngStreamWriter), 40, 30)

        assertEquals(listOf(fileName(path)), folder.root.list()!!.toList())
        assertEquals(1, ExportEntries.of(folder.root.path).size)
    }

    @Test
    fun `a picture that fails to write leaves nothing behind`() {
        val failing = ImageWriterFactory { width, height, path ->
            val real = PngStreamWriter(path, width, height)
            object : ImageWriter by real {
                override fun finish() = error("disk full")
            }
        }

        val outcome = runCatching { exportPicture(ImageExporter(::newFile, failing), 40, 30) }

        assertEquals("disk full", outcome.exceptionOrNull()?.message)
        assertTrue(folder.root.list()!!.isEmpty())
    }

    // ---- videos -----------------------------------------------------------------

    /** Records what it was given; [lose] says which frames to hand back, and when. */
    private class ScriptedEncoder(
        private val output: String,
        private val loseAt: Map<Int, Int> = emptyMap(),
        private var loseAtFinish: Int? = null,
    ) : FrameEncoder {
        val encoded = mutableListOf<Int>()
        private val lost = mutableSetOf<Int>()
        var finished = 0

        init {
            File(output).writeText("")
        }

        override suspend fun encode(pixels: IntArray, index: Int): Int {
            encoded += index
            val rewind = loseAt[index]
            if (rewind != null && lost.add(index)) return rewind
            return index + 1
        }

        override suspend fun finish(): Int? {
            finished++
            return loseAtFinish.also { loseAtFinish = null }
        }

        override fun release(): Boolean = true
    }

    private fun plan() = AnimationPlan(
        start = Viewport.HOME,
        end = Viewport.HOME.withSpan(0.5),
        durationSeconds = 1,
        fps = 6,
        size = ExportResolution.CUSTOM,
        customWidth = 32,
        customHeight = 24,
    )

    private fun exportVideo(encoder: (String) -> ScriptedEncoder, progress: MutableList<VideoProgress> = mutableListOf()): String {
        val plan = plan()
        val exporter = VideoExporter(::newFile) { _, _, _, _, output -> encoder(output) }
        return runBlocking {
            exporter.export(
                plan = plan,
                aspectWidth = 32,
                aspectHeight = 24,
                detail = 0.5f,
                palette = Palettes.DEFAULT,
                colorCycle = ViewerPrefs.DEFAULT_COLOR_CYCLE,
                colorOffset = 0f,
                work = ExportWorkPlan.of(plan, 32, 24, 0.5f),
                rates = RenderRates.DEFAULT,
                onProgress = { progress += it },
            )
        }
    }

    @Test
    fun `every frame goes to the encoder once, in order, when nothing is lost`() {
        lateinit var encoder: ScriptedEncoder
        val path = exportVideo({ ScriptedEncoder(it).also { e -> encoder = e } })

        assertEquals((0 until plan().frameCount).toList(), encoder.encoded)
        assertEquals(1, encoder.finished)
        assertTrue(File(path).exists())
        assertFalse(File(ExportEntries.partialOf(path)).exists())
    }

    @Test
    fun `frames an encoder hands back are rendered again from where it asks`() {
        lateinit var encoder: ScriptedEncoder
        val progress = mutableListOf<VideoProgress>()
        // Frame 4 arrives to find the segment holding 2 and 3 lost.
        exportVideo({ ScriptedEncoder(it, loseAt = mapOf(4 to 2)).also { e -> encoder = e } }, progress)

        assertEquals(listOf(0, 1, 2, 3, 4, 2, 3, 4, 5), encoder.encoded)
        // The bar goes back with the frames, and ends at the end.
        assertEquals(listOf(1, 2, 3, 4, 2, 3, 4, 5, 6), progress.filter { it.phase == ExportPhase.Frames }.map { it.framesDone })
    }

    @Test
    fun `a segment lost at the very end is rendered again before the file is finished`() {
        lateinit var encoder: ScriptedEncoder
        exportVideo({ ScriptedEncoder(it, loseAtFinish = 3).also { e -> encoder = e } })

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 3, 4, 5), encoder.encoded)
        assertEquals(2, encoder.finished)
    }
}
