package info.piepgras.mandelbrotviewer

/*
 * Leaf functions each platform answers differently, with no state. Anything with state or a
 * lifecycle goes through the platform seam instead. The Android side of each is what the
 * Android code called before the port, so Android behaves as it did.
 */

/** String.format(Locale.US, ...): java.util.Formatter on Android, its imitation formatJava on iOS. */
expect fun formatUS(pattern: String, vararg args: Any?): String

/** The cores a frame is spread across. */
expect fun availableProcessors(): Int

/** Wall-clock time in milliseconds since 1970: System.currentTimeMillis on Android. */
expect fun nowMillis(): Long

/** A random identifier in the 8-4-4-4-12 lowercase hex form: UUID.randomUUID on Android. */
expect fun randomId(): String

/** A warning for the developer's log: Log.w on Android, NSLog on iOS. */
expect fun logWarning(tag: String, message: String, error: Throwable? = null)

/**
 * A reentrant mutual-exclusion lock, for the few places that guard state with one
 * (java.util.concurrent.locks.ReentrantLock on Android, NSRecursiveLock on iOS).
 */
expect class ReentrantLock() {
    fun lock()
    fun unlock()
}

inline fun <T> ReentrantLock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}
