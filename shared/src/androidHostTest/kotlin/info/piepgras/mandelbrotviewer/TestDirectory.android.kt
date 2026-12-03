package info.piepgras.mandelbrotviewer

import java.io.File
import java.nio.file.Files

actual fun newTestDirectory(): String = Files.createTempDirectory("mandelbrot-test").toFile().absolutePath

actual fun setLastModified(path: String, millis: Long) {
    check(File(path).setLastModified(millis)) { "cannot set the modification time of $path" }
}
