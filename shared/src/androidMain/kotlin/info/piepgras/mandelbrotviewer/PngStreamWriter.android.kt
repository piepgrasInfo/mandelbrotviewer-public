package info.piepgras.mandelbrotviewer

import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.util.zip.Deflater

actual class ZlibDeflater actual constructor(level: Int) {
    private val deflater = Deflater(level)
    private val buffer = ByteArray(BUFFER_SIZE)

    actual fun deflate(input: ByteArray, offset: Int, length: Int, output: (ByteArray, Int) -> Unit) {
        deflater.setInput(input, offset, length)
        while (!deflater.needsInput()) {
            val n = deflater.deflate(buffer)
            if (n > 0) output(buffer, n)
        }
    }

    actual fun finish(output: (ByteArray, Int) -> Unit) {
        deflater.finish()
        while (!deflater.finished()) {
            val n = deflater.deflate(buffer)
            if (n > 0) output(buffer, n)
        }
    }

    actual fun end() {
        deflater.end()
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}

actual class FileSink actual constructor(path: String) {
    private val out = BufferedOutputStream(FileOutputStream(path), BUFFER_SIZE)
    private var closed = false

    actual fun write(bytes: ByteArray, offset: Int, length: Int) {
        out.write(bytes, offset, length)
    }

    actual fun close() {
        if (closed) return
        closed = true
        out.close()
    }

    private companion object {
        const val BUFFER_SIZE = 1 shl 20
    }
}
