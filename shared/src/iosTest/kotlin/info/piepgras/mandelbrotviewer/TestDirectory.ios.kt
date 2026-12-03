package info.piepgras.mandelbrotviewer

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.dateWithTimeIntervalSince1970

actual fun newTestDirectory(): String {
    val path = childPath(NSTemporaryDirectory(), "mandelbrot-test-" + randomId())
    check(FileOps.mkdirs(path)) { "cannot create $path" }
    return path
}

@OptIn(ExperimentalForeignApi::class)
actual fun setLastModified(path: String, millis: Long) {
    val ok = NSFileManager.defaultManager.setAttributes(
        mapOf<Any?, Any>(NSFileModificationDate to NSDate.dateWithTimeIntervalSince1970(millis / 1000.0)),
        ofItemAtPath = path,
        error = null,
    )
    check(ok) { "cannot set the modification time of $path" }
}
