package info.piepgras.mandelbrotviewer

import java.io.File

actual object FileOps {
    actual fun exists(path: String): Boolean = File(path).exists()
    actual fun isFile(path: String): Boolean = File(path).isFile
    actual fun list(directory: String): List<String>? = File(directory).list()?.toList()
    actual fun size(path: String): Long = File(path).length()
    actual fun lastModified(path: String): Long = File(path).lastModified()
    actual fun delete(path: String): Boolean = File(path).delete()
    actual fun readText(path: String): String = File(path).readText()
    actual fun writeText(path: String, text: String) = File(path).writeText(text)
    actual fun rename(from: String, to: String): Boolean = File(from).renameTo(File(to))
    actual fun mkdirs(path: String): Boolean = File(path).mkdirs()
}
