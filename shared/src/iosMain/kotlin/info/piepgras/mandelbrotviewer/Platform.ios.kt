package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.math.formatJava
import platform.Foundation.NSDate
import platform.Foundation.NSLog
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSUUID
import platform.Foundation.timeIntervalSince1970

actual fun formatUS(pattern: String, vararg args: Any?): String = formatJava(pattern, *args)

actual fun availableProcessors(): Int = NSProcessInfo.processInfo.activeProcessorCount.toInt()

actual fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

actual fun randomId(): String = NSUUID().UUIDString.lowercase()

actual fun logWarning(tag: String, message: String, error: Throwable?) {
    NSLog("%s: %s%s", tag, message, error?.let { " - " + it.toString() } ?: "")
}

actual class ReentrantLock actual constructor() {
    private val lock = NSRecursiveLock()

    actual fun lock() {
        lock.lock()
    }

    actual fun unlock() {
        lock.unlock()
    }
}
