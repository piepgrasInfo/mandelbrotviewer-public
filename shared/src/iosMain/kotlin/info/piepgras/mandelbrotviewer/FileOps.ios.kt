package info.piepgras.mandelbrotviewer

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object FileOps {
    private val manager get() = NSFileManager.defaultManager

    actual fun exists(path: String): Boolean = manager.fileExistsAtPath(path)

    actual fun isFile(path: String): Boolean = memScoped {
        val directory = alloc<kotlinx.cinterop.BooleanVar>()
        manager.fileExistsAtPath(path, directory.ptr) && !directory.value
    }

    actual fun list(directory: String): List<String>? =
        manager.contentsOfDirectoryAtPath(directory, null)?.map { it as String }

    private fun attributes(path: String): Map<Any?, *>? = manager.attributesOfItemAtPath(path, null)

    actual fun size(path: String): Long = (attributes(path)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L

    actual fun lastModified(path: String): Long =
        ((attributes(path)?.get(NSFileModificationDate) as? NSDate)?.timeIntervalSince1970?.times(1000.0))?.toLong() ?: 0L

    actual fun delete(path: String): Boolean = manager.removeItemAtPath(path, null)

    actual fun readText(path: String): String =
        NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null) ?: throw IllegalStateException("cannot read $path")

    actual fun writeText(path: String, text: String) {
        @Suppress("CAST_NEVER_SUCCEEDS")
        val ok = (text as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
        if (!ok) throw IllegalStateException("cannot write $path")
    }

    actual fun rename(from: String, to: String): Boolean {
        if (manager.fileExistsAtPath(to)) manager.removeItemAtPath(to, null)
        return manager.moveItemAtPath(from, to, null)
    }

    actual fun mkdirs(path: String): Boolean =
        manager.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
}
