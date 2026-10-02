package info.piepgras.mandelbrotviewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExportEntriesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun write(name: String, bytes: Int, modifiedAt: Long): File {
        val file = folder.newFile(name)
        file.writeBytes(ByteArray(bytes))
        file.setLastModified(modifiedAt)
        return file
    }

    @Test
    fun `an empty directory lists nothing rather than failing`() {
        assertTrue(ExportEntries.of(folder.root).isEmpty())
        // A directory that has never been written to does not exist yet, and asking
        // for the exports before the first export is the normal first case.
        assertTrue(ExportEntries.of(File(folder.root, "never-created")).isEmpty())
    }

    @Test
    fun `pictures and videos are both listed, and told apart`() {
        write("mandelbrot-20260101-000000.png", 10, 1_000)
        write("mandelbrot-20260101-000001.mp4", 20, 2_000)

        val entries = ExportEntries.of(folder.root)

        assertEquals(2, entries.size)
        val video = entries.first { it.name.endsWith(".mp4") }
        val image = entries.first { it.name.endsWith(".png") }
        assertTrue(video.isVideo)
        assertEquals(VideoExporter.MIME_TYPE, video.mimeType)
        assertFalse(image.isVideo)
        assertEquals(ImageExporter.MIME_TYPE, image.mimeType)
    }

    @Test
    fun `a half-written export is not listed`() {
        write("mandelbrot-20260922-223059.mp4", 30, 3_000)
        write("mandelbrot-20260923-120000.mp4" + ExportEntries.PARTIAL_SUFFIX, 20, 4_000)

        val entries = ExportEntries.of(folder.root)

        assertEquals(listOf("mandelbrot-20260922-223059.mp4"), entries.map { it.name })
    }

    @Test
    fun `a partial file is named after the export it would have been`() {
        val target = File(folder.root, "mandelbrot-20260923-120000.mp4")
        assertEquals(File(folder.root, "mandelbrot-20260923-120000.mp4.part"), ExportEntries.partialOf(target))
    }

    @Test
    fun `sweeping partials leaves the finished exports alone`() {
        val kept = write("mandelbrot-20260922-223059.mp4", 30, 3_000)
        val picture = write("mandelbrot-20260922-223100.png", 30, 3_000)
        write("mandelbrot-20260923-120000.mp4.part", 20, 4_000)
        write("mandelbrot-20260923-130000.mp4.part", 20, 5_000)

        assertEquals(2, ExportEntries.deletePartials(folder.root))

        assertTrue(kept.exists())
        assertTrue(picture.exists())
        assertEquals(2, folder.root.listFiles()!!.size)
        // A second sweep finds nothing, and a directory that does not exist is not an error.
        assertEquals(0, ExportEntries.deletePartials(folder.root))
        assertEquals(0, ExportEntries.deletePartials(File(folder.root, "never-created")))
    }

    @Test
    fun `the newest export comes first`() {
        write("a.png", 1, 3_000)
        write("b.png", 1, 1_000)
        write("c.mp4", 1, 2_000)

        assertEquals(listOf("a.png", "c.mp4", "b.png"), ExportEntries.of(folder.root).map { it.name })
    }

    @Test
    fun `files the app never wrote are ignored rather than listed as unopenable rows`() {
        // The directory is the app's own, but a file manager or a restored backup can
        // still leave something in it, and a row the user taps and nothing happens is
        // worse than no row.
        write("mandelbrot-20260101-000000.png", 10, 1_000)
        write("notes.txt", 10, 2_000)
        write(".thumbnails", 0, 3_000)

        assertEquals(listOf("mandelbrot-20260101-000000.png"), ExportEntries.of(folder.root).map { it.name })
    }

    @Test
    fun `an upper-case extension is still an export`() {
        write("SHOUTED.PNG", 5, 1_000)
        val entries = ExportEntries.of(folder.root)
        assertEquals(1, entries.size)
        assertFalse(entries.single().isVideo)
    }

    @Test
    fun `the total is what the screen has to warn about`() {
        write("a.png", 1_000, 1_000)
        write("b.mp4", 2_500, 2_000)
        assertEquals(3_500L, ExportEntries.totalBytes(ExportEntries.of(folder.root)))
        assertEquals(0L, ExportEntries.totalBytes(emptyList()))
    }

    @Test
    fun `sizes are written the way storage is sold and Android shows it`() {
        assertEquals("0 B", ExportEntries.formatSize(0))
        assertEquals("999 B", ExportEntries.formatSize(999))
        assertEquals("1.0 kB", ExportEntries.formatSize(1_000))
        assertEquals("9.4 MB", ExportEntries.formatSize(9_400_000))
        // Past ten the decimal is noise, and the column stays narrow without it.
        assertEquals("42 MB", ExportEntries.formatSize(42_000_000))
        assertEquals("1.5 GB", ExportEntries.formatSize(1_500_000_000))
    }

    @Test
    fun `an export reports the size and date of the file it names`() {
        val file = write("mandelbrot-20260101-000000.mp4", 4_096, 1_700_000_000_000)
        val entry = ExportEntries.of(folder.root).single()
        assertEquals(file.absolutePath, entry.file.absolutePath)
        assertEquals(4_096L, entry.sizeBytes)
        assertEquals(1_700_000_000_000, entry.modifiedAt)
    }
    @Test
    fun `two exports started in the same second do not get the same name`() {
        // The suggested name is accurate to the second, and the queue can have two
        // renders in flight at once - a parked one and a running one. Handing both the
        // same path means the second writes over the first.
        val first = ExportEntries.freeName(folder.root, "mandelbrot-20260928-113600.mp4")
        first.writeBytes(ByteArray(8))

        val second = ExportEntries.freeName(folder.root, "mandelbrot-20260928-113600.mp4")

        assertNotEquals(first.name, second.name)
        assertTrue(second.name, second.name.endsWith(".mp4"))
        assertFalse("a free name must not already exist", second.exists())
    }

    @Test
    fun `a name held by a render in progress is not handed out`() {
        // A part-written file is invisible to every listing, which is exactly why the
        // check has to look for it: the render holding it is going to rename it into
        // place when it finishes.
        val target = File(folder.root, "mandelbrot-20260928-113600.mp4")
        ExportEntries.partialOf(target).writeBytes(ByteArray(8))

        val free = ExportEntries.freeName(folder.root, target.name)

        assertNotEquals(target.name, free.name)
    }

    @Test
    fun `a free name is used as it is when nothing holds it`() {
        val free = ExportEntries.freeName(folder.root, "mandelbrot-20260928-113600.mp4")
        assertEquals("mandelbrot-20260928-113600.mp4", free.name)
    }

}
