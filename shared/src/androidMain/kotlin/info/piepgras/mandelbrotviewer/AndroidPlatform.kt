package info.piepgras.mandelbrotviewer

/**
 * The Android side of [AppPlatform]: exactly the objects the app used before the port -
 * the same preferences file, filesDir, ExportStore's directory, the process-wide queue and
 * the foreground service that keeps it alive.
 */
class AndroidPlatform(private val app: MandelbrotviewerApp) : AppPlatform {

    private val store = ExportStore(app)

    override val preferences: Preferences = AndroidPreferences(app)
    override val dataDirectory: String get() = app.filesDir.path
    override val exportsDirectory: String get() = store.directoryPath()
    override val exportQueue: ExportQueue get() = app.exportQueue

    override fun maxImagePixels(): Long = ExportBudget.maxPixels(app)

    override fun exportsStarted() = VideoExportService.start(app)

    override fun suggestedFileName(extension: String): String = store.suggestedFileName(extension)

    override fun isCodecAvailable(codec: VideoCodec, width: Int, height: Int): Boolean =
        VideoCodecs.isAvailable(codec, width, height)

    override fun encoderReport(sizes: List<Pair<Int, Int>>): List<EncoderInfo> = VideoCodecs.report(sizes)
}
