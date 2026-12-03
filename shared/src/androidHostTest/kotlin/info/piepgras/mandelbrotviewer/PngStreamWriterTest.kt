package info.piepgras.mandelbrotviewer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.CRC32
import javax.imageio.ImageIO
import kotlin.random.Random

/**
 * The iPhone's PNG writer, checked here because the JVM has a PNG decoder to hold it
 * to: every pixel written must come back out of an independent reader unchanged.
 * The deflate behind it is java.util.zip here and libz on the iPhone - the same
 * library - and the iOS tests read a picture back through ImageIO as well.
 */
class PngStreamWriterTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun picture(width: Int, height: Int, seed: Int): IntArray {
        val random = Random(seed)
        return IntArray(width * height) { 0xFF000000.toInt() or random.nextInt(0x1000000) }
    }

    private fun smooth(width: Int, height: Int): IntArray = IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        0xFF000000.toInt() or ((x * 255 / width) shl 16) or ((y * 255 / height) shl 8) or ((x + y) and 0xFF)
    }

    private fun write(file: File, width: Int, height: Int, pixels: IntArray, bands: List<Int>) {
        val writer = PngStreamWriter(file.path, width, height)
        try {
            var row = 0
            for (rows in bands) {
                writer.writeRows(pixels.copyOfRange(row * width, (row + rows) * width), rows)
                row += rows
            }
            writer.finish()
        } finally {
            writer.close()
        }
    }

    private fun read(file: File): IntArray {
        val image = ImageIO.read(file) ?: error("not a PNG ImageIO can read")
        return IntArray(image.width * image.height) { i -> image.getRGB(i % image.width, i / image.width) }
    }

    @Test
    fun `every pixel comes back exactly, whatever the bands`() {
        val width = 37
        val height = 23
        val pixels = picture(width, height, seed = 1)
        val file = File(folder.root, "noise.png")

        write(file, width, height, pixels, bands = listOf(5, 1, 17))

        val image = ImageIO.read(file)
        assertEquals(width, image.width)
        assertEquals(height, image.height)
        assertArrayEquals(pixels, read(file))
    }

    @Test
    fun `a smooth picture, where the filters matter, survives too`() {
        val width = 300
        val height = 200
        val pixels = smooth(width, height)
        val file = File(folder.root, "smooth.png")

        write(file, width, height, pixels, bands = listOf(height))

        assertArrayEquals(pixels, read(file))
        // The filters are what make a gradient small; unfiltered it would not be.
        assertTrue("${file.length()} bytes for a gradient", file.length() < width * height * 3 / 4)
    }

    @Test
    fun `a picture larger than one IDAT chunk is split across several`() {
        // Noise does not compress, so 400 x 300 x 3 bytes is more than the 256 kB a chunk holds.
        val width = 400
        val height = 300
        val pixels = picture(width, height, seed = 2)
        val file = File(folder.root, "large.png")

        write(file, width, height, pixels, bands = List(height / 50) { 50 })

        assertArrayEquals(pixels, read(file))
        val idatChunks = chunkTypes(file).count { it == "IDAT" }
        assertTrue("expected several IDAT chunks, found $idatChunks", idatChunks > 1)
        assertEquals("IHDR", chunkTypes(file).first())
        assertEquals("IEND", chunkTypes(file).last())
    }

    @Test
    fun `every chunk's checksum is the one zlib computes`() {
        val file = File(folder.root, "crc.png")
        write(file, 64, 48, picture(64, 48, seed = 3), bands = listOf(48))
        val bytes = file.readBytes()
        var at = 8
        while (at < bytes.size) {
            val length = int(bytes, at)
            val crc = CRC32().apply { update(bytes, at + 4, 4 + length) }.value.toInt()
            assertEquals("chunk at $at", crc, int(bytes, at + 8 + length))
            at += 12 + length
        }
        assertEquals(bytes.size, at)
    }

    @Test
    fun `the checksum is ISO 3309's`() {
        val data = "The quick brown fox jumps over the lazy dog".encodeToByteArray()
        val expected = CRC32().apply { update(data) }.value.toInt()
        assertEquals(expected, Crc32.finish(Crc32.update(Crc32.INITIAL, data, 0, data.size)))
    }

    @Test
    fun `a picture missing rows is refused rather than written short`() {
        val file = File(folder.root, "short.png")
        val writer = PngStreamWriter(file.path, 10, 10)
        try {
            writer.writeRows(IntArray(100), 9)
            val refused = runCatching { writer.finish() }
            assertTrue(refused.isFailure)
        } finally {
            writer.close()
        }
    }

    @Test
    fun `more rows than the picture has are refused`() {
        val file = File(folder.root, "long.png")
        val writer = PngStreamWriter(file.path, 10, 10)
        try {
            val refused = runCatching { writer.writeRows(IntArray(110), 11) }
            assertTrue(refused.isFailure)
            assertFalse(refused.exceptionOrNull() is OutOfMemoryError)
        } finally {
            writer.close()
        }
    }

    private fun int(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)

    private fun chunkTypes(file: File): List<String> {
        val bytes = file.readBytes()
        val types = mutableListOf<String>()
        var at = 8
        while (at < bytes.size) {
            val length = int(bytes, at)
            types += bytes.decodeToString(at + 4, at + 8)
            at += 12 + length
        }
        return types
    }
}
