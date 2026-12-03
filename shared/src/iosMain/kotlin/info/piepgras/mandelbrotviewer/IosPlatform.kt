package info.piepgras.mandelbrotviewer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSLocale
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask

/**
 * The iOS side of [AppPlatform]. One per process, like Android's Application: the export
 * queue it holds has to outlive every screen.
 *
 * - Data (bookmarks.json, jobs.json) in Application Support, which is part of the device's
 *   iCloud backup - the counterpart of Android's backed-up filesDir.
 * - Exports in Documents/Exports, visible in the Files app, and excluded from the backup:
 *   they are copies of something the app can redraw, as on Android.
 */
class IosPlatform private constructor() : AppPlatform {

    override val preferences: Preferences = IosPreferences()

    override val dataDirectory: String = directory(NSApplicationSupportDirectory, "Mandelbrot Viewer")

    override val exportsDirectory: String = directory(NSDocumentDirectory, "Exports").also { excludeFromBackup(it) }

    override val exportQueue: ExportQueue by lazy {
        ExportQueue(
            store = FileJobStore(dataDirectory),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            runner = ExportJobRunner(
                preferences = preferences,
                maxImagePixels = ::maxImagePixels,
                images = ImageExporter(::newExportFile, PngStreamWriter),
                videos = VideoExporter(::newExportFile, IosFrameEncoders),
            ),
            holdStore = PrefsHoldStore(preferences),
        )
    }

    /**
     * Every size the app offers. Android's budget is about the Bitmap a picture is
     * filled into; here the picture is never whole in memory - [PngStreamWriter] writes
     * each band as it is rendered - so what a large export costs is time, not memory.
     */
    override fun maxImagePixels(): Long = ExportDimensions.MAX_PIXELS

    /** A free path in the exports directory, as Android's ExportStore.newFile. */
    private fun newExportFile(extension: String): String =
        ExportEntries.freeName(exportsDirectory, suggestedFileName(extension))

    init {
        // An export whose process was killed leaves its half-written files behind. No
        // export can be running this early, so anything partial is a leftover - here, and
        // in the encoders' working directory in tmp.
        ExportEntries.deletePartials(exportsDirectory)
        FileOps.delete(IosVideoEncoder.WORK_ROOT_PATH)
        IosLifecycle.install { exportQueue }
        IosBackgroundExports.prepare(exportQueue)
    }

    /** A tap started rendering: on iOS 26 and later, ask for the time to finish it in the background. */
    override fun exportsStarted() = IosBackgroundExports.begin()

    override fun suggestedFileName(extension: String): String {
        val formatter = NSDateFormatter()
        formatter.locale = NSLocale(localeIdentifier = "en_US_POSIX")
        formatter.dateFormat = "yyyyMMdd-HHmmss"
        return "mandelbrot-" + formatter.stringFromDate(NSDate()) + "." + extension
    }

    override fun isCodecAvailable(codec: VideoCodec, width: Int, height: Int): Boolean =
        IosVideoCodecs.isAvailable(codec, width, height)

    override fun encoderReport(sizes: List<Pair<Int, Int>>): List<EncoderInfo> = IosVideoCodecs.report(sizes)

    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    companion object {
        val shared: IosPlatform by lazy { IosPlatform() }

        private fun directory(base: ULong, name: String): String {
            val root = NSSearchPathForDirectoriesInDomains(base, NSUserDomainMask, true).first() as String
            return childPath(root, name).also { FileOps.mkdirs(it) }
        }

        private fun excludeFromBackup(path: String) {
            NSURL.fileURLWithPath(path).setResourceValue(true, NSURLIsExcludedFromBackupKey, null)
        }
    }
}

