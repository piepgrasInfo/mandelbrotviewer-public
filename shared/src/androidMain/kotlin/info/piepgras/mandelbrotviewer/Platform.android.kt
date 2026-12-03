package info.piepgras.mandelbrotviewer

import android.util.Log
import java.util.Locale
import java.util.UUID

actual fun formatUS(pattern: String, vararg args: Any?): String = String.format(Locale.US, pattern, *args)

actual fun availableProcessors(): Int = Runtime.getRuntime().availableProcessors()

actual fun nowMillis(): Long = System.currentTimeMillis()

actual fun randomId(): String = UUID.randomUUID().toString()

actual fun logWarning(tag: String, message: String, error: Throwable?) {
    Log.w(tag, message, error)
}

actual typealias ReentrantLock = java.util.concurrent.locks.ReentrantLock
