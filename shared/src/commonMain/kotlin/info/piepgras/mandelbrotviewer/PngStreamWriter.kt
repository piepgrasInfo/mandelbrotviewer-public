package info.piepgras.mandelbrotviewer

/**
 * zlib's deflate, with the zlib wrapper PNG requires: java.util.zip.Deflater on Android,
 * the system's libz on the iPhone. Every byte produced goes to the `output` callback,
 * which may be handed the same buffer again on the next call: copy, do not keep.
 */
expect class ZlibDeflater(level: Int) {
    fun deflate(input: ByteArray, offset: Int, length: Int, output: (ByteArray, Int) -> Unit)

    /** Flushes everything still held and ends the stream. */
    fun finish(output: (ByteArray, Int) -> Unit)

    /** Frees the native state. Safe to call twice. */
    fun end()
}

/** A file being written from the start, in order. java.io on Android, stdio on the iPhone. */
expect class FileSink(path: String) {
    fun write(bytes: ByteArray, offset: Int, length: Int)

    /** Flushes and closes; throws if the bytes did not all reach the file. Safe to call twice. */
    fun close()
}

/**
 * A PNG written as its rows arrive, without the picture ever existing whole.
 *
 * The iPhone's [ImageWriter]. iOS ends an app that grows past a memory limit well
 * below the device's RAM, and a 16K picture is half a gigabyte as a bitmap - so
 * rather than filling one and compressing it at the end, each row is filtered and
 * deflated as soon as it is rendered, and the file is the only place the picture
 * is ever complete. The memory it needs is two rows.
 *
 * 8-bit RGB, no alpha: every pixel the renderer paints is opaque. Each row takes
 * whichever of the five PNG filters leaves the smallest sum of absolute values,
 * which is libpng's own heuristic for a true-colour picture.
 */
class PngStreamWriter(
    path: String,
    private val width: Int,
    private val height: Int,
    level: Int = DEFAULT_LEVEL,
) : ImageWriter {

    private val sink = FileSink(path)
    private val deflater = ZlibDeflater(level)
    private val stride = width * 3

    private var previous = ByteArray(stride)
    private var current = ByteArray(stride)

    /** One candidate row per filter, each led by its filter-type byte. */
    private val filtered = Array(FILTERS) { ByteArray(1 + stride) }

    /** Compressed bytes waiting to go out as one IDAT chunk. */
    private val chunk = ByteArray(IDAT_SIZE)
    private var chunkLength = 0

    private var rowsWritten = 0
    private var finished = false

    init {
        require(width > 0 && height > 0) { "a picture needs pixels, got $width x $height" }
        try {
            sink.write(SIGNATURE, 0, SIGNATURE.size)
            val header = ByteArray(13)
            putInt(header, 0, width)
            putInt(header, 4, height)
            header[8] = 8 // bit depth
            header[9] = 2 // colour type: truecolour
            header[10] = 0 // compression: deflate
            header[11] = 0 // filter method: adaptive
            header[12] = 0 // no interlace
            writeChunk(IHDR, header, header.size)
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    override fun writeRows(pixels: IntArray, rows: Int) {
        check(!finished) { "the picture is already finished" }
        require(rowsWritten + rows <= height) { "$rows more rows would make ${rowsWritten + rows} of $height" }
        for (row in 0 until rows) {
            val base = row * width
            var o = 0
            for (x in 0 until width) {
                val color = pixels[base + x]
                current[o] = (color shr 16).toByte()
                current[o + 1] = (color shr 8).toByte()
                current[o + 2] = color.toByte()
                o += 3
            }
            val best = filterRow(current, previous)
            deflater.deflate(filtered[best], 0, 1 + stride, ::collect)
            val swap = previous
            previous = current
            current = swap
            rowsWritten++
        }
    }

    override fun finish() {
        check(rowsWritten == height) { "only $rowsWritten of $height rows were written" }
        deflater.finish(::collect)
        flushChunk()
        writeChunk(IEND, chunk, 0)
        finished = true
        sink.close()
    }

    override fun close() {
        deflater.end()
        // Closing after a failure must not replace the failure with its own.
        runCatching { sink.close() }
    }

    /** Fills every candidate and returns the filter whose row sums smallest. */
    private fun filterRow(row: ByteArray, above: ByteArray): Int {
        var best = 0
        var bestSum = Long.MAX_VALUE
        for (type in 0 until FILTERS) {
            val out = filtered[type]
            out[0] = type.toByte()
            var sum = 0L
            for (i in 0 until stride) {
                val x = row[i].toInt() and 0xFF
                val a = if (i >= BYTES_PER_PIXEL) row[i - BYTES_PER_PIXEL].toInt() and 0xFF else 0
                val b = above[i].toInt() and 0xFF
                val c = if (i >= BYTES_PER_PIXEL) above[i - BYTES_PER_PIXEL].toInt() and 0xFF else 0
                val predicted = when (type) {
                    NONE -> 0
                    SUB -> a
                    UP -> b
                    AVERAGE -> (a + b) ushr 1
                    else -> paeth(a, b, c)
                }
                val value = (x - predicted) and 0xFF
                out[1 + i] = value.toByte()
                // As a signed byte, which is how the heuristic measures "small".
                sum += if (value < 128) value else 256 - value
            }
            if (sum < bestSum) {
                bestSum = sum
                best = type
            }
        }
        return best
    }

    private fun collect(bytes: ByteArray, length: Int) {
        var from = 0
        while (from < length) {
            val n = minOf(length - from, IDAT_SIZE - chunkLength)
            bytes.copyInto(chunk, chunkLength, from, from + n)
            chunkLength += n
            from += n
            if (chunkLength == IDAT_SIZE) flushChunk()
        }
    }

    private fun flushChunk() {
        if (chunkLength == 0) return
        writeChunk(IDAT, chunk, chunkLength)
        chunkLength = 0
    }

    private fun writeChunk(type: ByteArray, data: ByteArray, length: Int) {
        val head = ByteArray(8)
        putInt(head, 0, length)
        type.copyInto(head, 4)
        sink.write(head, 0, 8)
        if (length > 0) sink.write(data, 0, length)
        var crc = Crc32.update(Crc32.INITIAL, type, 0, 4)
        crc = Crc32.update(crc, data, 0, length)
        val tail = ByteArray(4)
        putInt(tail, 0, Crc32.finish(crc))
        sink.write(tail, 0, 4)
    }

    companion object : ImageWriterFactory {
        override fun open(width: Int, height: Int, path: String): ImageWriter = PngStreamWriter(path, width, height)

        /** zlib's own default: most of the size of level 9 at a fraction of the time. */
        const val DEFAULT_LEVEL = 6

        private const val BYTES_PER_PIXEL = 3
        private const val FILTERS = 5
        private const val NONE = 0
        private const val SUB = 1
        private const val UP = 2
        private const val AVERAGE = 3

        /** A quarter of a megabyte per IDAT chunk: few enough chunks, little held. */
        private const val IDAT_SIZE = 256 * 1024

        private val SIGNATURE = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        private val IHDR = "IHDR".encodeToByteArray()
        private val IDAT = "IDAT".encodeToByteArray()
        private val IEND = "IEND".encodeToByteArray()

        private fun paeth(a: Int, b: Int, c: Int): Int {
            val p = a + b - c
            val pa = kotlin.math.abs(p - a)
            val pb = kotlin.math.abs(p - b)
            val pc = kotlin.math.abs(p - c)
            return when {
                pa <= pb && pa <= pc -> a
                pb <= pc -> b
                else -> c
            }
        }

        private fun putInt(target: ByteArray, at: Int, value: Int) {
            target[at] = (value ushr 24).toByte()
            target[at + 1] = (value ushr 16).toByte()
            target[at + 2] = (value ushr 8).toByte()
            target[at + 3] = value.toByte()
        }
    }
}

/** The CRC-32 every PNG chunk ends with (ISO 3309, the same as zlib's crc32). */
internal object Crc32 {
    const val INITIAL = -1

    private val TABLE = IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }
        c
    }

    fun update(crc: Int, bytes: ByteArray, offset: Int, length: Int): Int {
        var c = crc
        for (i in offset until offset + length) {
            c = TABLE[(c xor bytes[i].toInt()) and 0xFF] xor (c ushr 8)
        }
        return c
    }

    fun finish(crc: Int): Int = crc.inv()
}
