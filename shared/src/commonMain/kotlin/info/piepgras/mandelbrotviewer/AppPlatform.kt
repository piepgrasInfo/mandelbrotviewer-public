package info.piepgras.mandelbrotviewer

/**
 * What the shared code needs from the operating system that is more than a leaf function:
 * where things are kept, the process-wide export queue, and the few decisions only the
 * platform can make. Each app's entry point builds one (AndroidPlatform, IosPlatform) and
 * hands it to the view model and, through [LocalAppPlatform], to the screens.
 *
 * What the screens do with a finished file - share it, save it, play it, open a link - is
 * in [PlatformActions], because those are tied to the screen that asks.
 */
interface AppPlatform {
    val preferences: Preferences

    /** The app's private data: bookmarks.json, jobs.json. filesDir on Android. */
    val dataDirectory: String

    /** Where finished exports are kept, listed and deleted from. */
    val exportsDirectory: String

    /** The queue every export goes through, at process scope. */
    val exportQueue: ExportQueue

    /** The largest still this device may attempt, in pixels. */
    fun maxImagePixels(): Long

    /**
     * The queue has work. On Android this starts the foreground service that keeps the
     * process alive; on iOS it is where background time is asked for.
     */
    fun exportsStarted()

    /** A file name for a new export, e.g. mandelbrot-20261202-153000.png. */
    fun suggestedFileName(extension: String): String

    /** Whether this device can encode [codec] at this frame size. */
    fun isCodecAvailable(codec: VideoCodec, width: Int, height: Int): Boolean

    /** Every encoder the device has, with what it says about each of [sizes]. */
    fun encoderReport(sizes: List<Pair<Int, Int>>): List<EncoderInfo>
}
