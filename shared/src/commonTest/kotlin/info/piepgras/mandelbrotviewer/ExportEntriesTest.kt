package info.piepgras.mandelbrotviewer

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ExportEntriesTest {

    // A fresh directory per test, as JUnit's TemporaryFolder gave on the JVM; absolute.
    private lateinit var root: String

    @BeforeTest
    fun createDirectory() {
        root = newTestDirectory()
    }

    @AfterTest
    fun deleteDirectory() {
        // FileOps.delete only removes an empty directory on Android (java.io.File.delete),
        // so the files go first.
        FileOps.list(root)?.forEach { FileOps.delete(childPath(root, it)) }
        FileOps.delete(root)
    }

    // The content is never read, only its size: one ASCII character is one byte in UTF-8.
    private fun write(name: String, bytes: Int, modifiedAt: Long): String {
        val file = childPath(root, name)
        FileOps.writeText(file, "x".repeat(bytes))
        setLastModified(file, modifiedAt)
        return file
    }

    @Test
    fun `an empty directory lists nothing rather than failing`() {
        assertTrue(ExportEntries.of(root).isEmpty())
        // A directory that has never been written to does not exist yet, and asking
        // for the exports before the first export is the normal first case.
        assertTrue(ExportEntries.of(childPath(root, "never-created")).isEmpty())
    }

    @Test
    fun `pictures and videos are both listed - and told apart`() {
        write("mandelbrot-20260101-000000.png", 10, 1_000)
        write("mandelbrot-20260101-000001.mp4", 20, 2_000)

        val entries = ExportEntries.of(root)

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

        val entries = ExportEntries.of(root)

        assertEquals(listOf("mandelbrot-20260922-223059.mp4"), entries.map { it.name })
    }

    @Test
    fun `a partial file is named after the export it would have been`() {
        val target = childPath(root, "mandelbrot-20260923-120000.mp4")
        assertEquals(childPath(root, "mandelbrot-20260923-120000.mp4.part"), ExportEntries.partialOf(target))
    }

    @Test
    fun `sweeping partials leaves the finished exports alone`() {
        val kept = write("mandelbrot-20260922-223059.mp4", 30, 3_000)
        val picture = write("mandelbrot-20260922-223100.png", 30, 3_000)
        write("mandelbrot-20260923-120000.mp4.part", 20, 4_000)
        write("mandelbrot-20260923-130000.mp4.part", 20, 5_000)

        assertEquals(2, ExportEntries.deletePartials(root))

        assertTrue(FileOps.exists(kept))
        assertTrue(FileOps.exists(picture))
        assertEquals(2, FileOps.list(root)!!.size)
        // A second sweep finds nothing, and a directory that does not exist is not an error.
        assertEquals(0, ExportEntries.deletePartials(root))
        assertEquals(0, ExportEntries.deletePartials(childPath(root, "never-created")))
    }

    @Test
    fun `the newest export comes first`() {
        write("a.png", 1, 3_000)
        write("b.png", 1, 1_000)
        write("c.mp4", 1, 2_000)

        assertEquals(listOf("a.png", "c.mp4", "b.png"), ExportEntries.of(root).map { it.name })
    }

    @Test
    fun `files the app never wrote are ignored rather than listed as unopenable rows`() {
        // The directory is the app's own, but a file manager or a restored backup can
        // still leave something in it, and a row the user taps and nothing happens is
        // worse than no row.
        write("mandelbrot-20260101-000000.png", 10, 1_000)
        write("notes.txt", 10, 2_000)
        write(".thumbnails", 0, 3_000)

        assertEquals(listOf("mandelbrot-20260101-000000.png"), ExportEntries.of(root).map { it.name })
    }

    @Test
    fun `an upper-case extension is still an export`() {
        write("SHOUTED.PNG", 5, 1_000)
        val entries = ExportEntries.of(root)
        assertEquals(1, entries.size)
        assertFalse(entries.single().isVideo)
    }

    @Test
    fun `the total is what the screen has to warn about`() {
        write("a.png", 1_000, 1_000)
        write("b.mp4", 2_500, 2_000)
        assertEquals(3_500L, ExportEntries.totalBytes(ExportEntries.of(root)))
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
        val entry = ExportEntries.of(root).single()
        assertEquals(file, entry.path)
        assertEquals(4_096L, entry.sizeBytes)
        assertEquals(1_700_000_000_000, entry.modifiedAt)
    }
    @Test
    fun `two exports started in the same second do not get the same name`() {
        // The suggested name is accurate to the second, and the queue can have two
        // renders in flight at once - a parked one and a running one. Handing both the
        // same path means the second writes over the first.
        val first = ExportEntries.freeName(root, "mandelbrot-20260928-113600.mp4")
        FileOps.writeText(first, "x".repeat(8))

        val second = ExportEntries.freeName(root, "mandelbrot-20260928-113600.mp4")

        assertNotEquals(fileName(first), fileName(second))
        assertTrue(fileName(second).endsWith(".mp4"), fileName(second))
        assertFalse(FileOps.exists(second), "a free name must not already exist")
    }

    @Test
    fun `a name held by a render in progress is not handed out`() {
        // A part-written file is invisible to every listing, which is exactly why the
        // check has to look for it: the render holding it is going to rename it into
        // place when it finishes.
        val target = childPath(root, "mandelbrot-20260928-113600.mp4")
        FileOps.writeText(ExportEntries.partialOf(target), "x".repeat(8))

        val free = ExportEntries.freeName(root, fileName(target))

        assertNotEquals(fileName(target), fileName(free))
    }

    @Test
    fun `a free name is used as it is when nothing holds it`() {
        val free = ExportEntries.freeName(root, "mandelbrot-20260928-113600.mp4")
        assertEquals("mandelbrot-20260928-113600.mp4", fileName(free))
    }

}
