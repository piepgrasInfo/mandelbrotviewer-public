package info.piepgras.mandelbrotviewer

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.free
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.posix.FILE
import platform.posix.fclose
import platform.posix.fflush
import platform.posix.fopen
import platform.posix.fwrite
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.ZLIB_VERSION
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2_
import platform.zlib.z_stream

/** The system's libz, with the zlib wrapper (window bits 15) a PNG's IDAT data is. */
@OptIn(ExperimentalForeignApi::class)
actual class ZlibDeflater actual constructor(level: Int) {

    private val stream = nativeHeap.alloc<z_stream>()
    private val buffer = ByteArray(BUFFER_SIZE)
    private var open = false

    init {
        stream.zalloc = null
        stream.zfree = null
        stream.opaque = null
        stream.next_in = null
        stream.avail_in = 0u
        val status = deflateInit2_(
            stream.ptr, level, Z_DEFLATED, WINDOW_BITS, MEMORY_LEVEL, Z_DEFAULT_STRATEGY,
            ZLIB_VERSION, sizeOf<z_stream>().toInt(),
        )
        if (status != Z_OK) {
            nativeHeap.free(stream)
            error("zlib would not start ($status)")
        }
        open = true
    }

    actual fun deflate(input: ByteArray, offset: Int, length: Int, output: (ByteArray, Int) -> Unit) {
        if (length == 0) return
        input.usePinned { pinned ->
            stream.next_in = pinned.addressOf(offset).reinterpret<UByteVar>()
            stream.avail_in = length.toUInt()
            drain(Z_NO_FLUSH, output)
            stream.next_in = null
        }
    }

    actual fun finish(output: (ByteArray, Int) -> Unit) {
        stream.next_in = null
        stream.avail_in = 0u
        drain(Z_FINISH, output)
    }

    actual fun end() {
        if (!open) return
        open = false
        deflateEnd(stream.ptr)
        nativeHeap.free(stream)
    }

    /** Runs deflate until it has taken all the input (or, finishing, ended the stream). */
    private fun drain(flush: Int, output: (ByteArray, Int) -> Unit) {
        check(open) { "the deflater has ended" }
        buffer.usePinned { out ->
            while (true) {
                stream.next_out = out.addressOf(0).reinterpret()
                stream.avail_out = BUFFER_SIZE.toUInt()
                val status = deflate(stream.ptr, flush)
                check(status == Z_OK || status == Z_STREAM_END || status == Z_BUF_ERROR) { "zlib failed ($status)" }
                val produced = BUFFER_SIZE - stream.avail_out.toInt()
                if (produced > 0) output(buffer, produced)
                val done = if (flush == Z_FINISH) {
                    status == Z_STREAM_END
                } else {
                    // All input taken and room left over: nothing more is coming out now.
                    stream.avail_in == 0u && stream.avail_out != 0u
                }
                if (done) break
            }
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        const val WINDOW_BITS = 15
        const val MEMORY_LEVEL = 8
    }
}

/** stdio: buffered by the C library, which is all a stream of PNG chunks needs. */
@OptIn(ExperimentalForeignApi::class)
actual class FileSink actual constructor(private val path: String) {

    private var file: kotlinx.cinterop.CPointer<FILE>? = fopen(path, "wb") ?: error("cannot write $path")

    actual fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (length == 0) return
        val handle = file ?: error("$path is closed")
        val written = bytes.usePinned { fwrite(it.addressOf(offset), 1u, length.toULong(), handle) }
        check(written == length.toULong()) { "only $written of $length bytes reached $path" }
    }

    actual fun close() {
        val handle = file ?: return
        file = null
        val flushed = fflush(handle) == 0
        val closed = fclose(handle) == 0
        check(flushed && closed) { "$path could not be completed" }
    }
}
