package info.piepgras.mandelbrotviewer

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import info.piepgras.mandelbrotviewer.fractal.Palettes
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The queue as a JSON file in the app's private storage.
 *
 * A file rather than a database, for the same reasons as [BookmarkStore]: there are a
 * handful of these, they are read all at once and never queried. Coordinates are
 * decimal strings inside [JobSpec] because no JSON number survives 120 digits.
 */
class FileJobStore(context: Context) : JobStore {

    private val file = File(context.filesDir, FILE_NAME)
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    override fun load(): List<ExportJob> = try {
        if (file.exists()) json.decodeFromString<List<ExportJob>>(file.readText()) else emptyList()
    } catch (e: Exception) {
        // A corrupt queue must not stop the app from starting. Losing what was waiting
        // is recoverable; a crash loop on a file nobody can see is not.
        Log.w(TAG, "could not read $FILE_NAME, starting with an empty queue", e)
        emptyList()
    }

    override fun save(jobs: List<ExportJob>) {
        try {
            file.writeText(json.encodeToString(jobs))
        } catch (e: Exception) {
            Log.w(TAG, "could not write $FILE_NAME", e)
        }
    }

    private companion object {
        const val FILE_NAME = "jobs.json"
        const val TAG = "FileJobStore"
    }
}

/**
 * The largest export this device is allowed to attempt, from its actual memory.
 *
 * The picture is the only thing that exists whole - the escape values and the
 * colours are one band at a time - so the budget is about the bitmap: four bytes
 * a pixel, out of a total memory that has a system to run as well. A device is
 * never promised more than [ExportDimensions.MAX_PIXELS], whatever it has.
 *
 * Shared between the queue, which enforces it, and the chooser, which tells the
 * user before a job is queued that would only fail once it ran.
 */
object ExportBudget {

    fun maxPixels(context: Context): Long {
        val info = ActivityManager.MemoryInfo()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        manager.getMemoryInfo(info)
        val budget = (info.totalMem / BYTES_PER_EXPORTED_PIXEL).coerceAtLeast(MIN_EXPORT_PIXELS)
        return minOf(budget, ExportDimensions.MAX_PIXELS)
    }

    private const val BYTES_PER_EXPORTED_PIXEL = 24L

    /** Even a small phone can hold an 8K picture, whose bitmap is 132 MB. */
    private const val MIN_EXPORT_PIXELS = 40_000_000L
}

/**
 * Renders whatever a job asks for: a zoom as an MP4, a still as a PNG.
 *
 * The one place the queue meets the exporters. It reconstructs the render from the
 * [JobSpec] alone — nothing is taken from whatever the viewer happens to be showing —
 * which is what makes a job that has sat in the queue for an hour, or arrived from
 * another device, render the picture it describes rather than the one on screen.
 */
class ExportJobRunner(
    private val context: Context,
    store: ExportStore,
) : JobRunner {

    private val images = ImageExporter(store)
    private val videos = VideoExporter(store)

    private companion object {
        /** Matches the share [ImageExporter] gives the orbit on its own bar. */
        const val ORBIT_SHARE = 0.25f
    }

    override suspend fun run(
        job: ExportJob,
        pause: PauseGate,
        onProgress: (VideoProgress) -> Unit,
    ): File {
        val surfaceWidth = job.spec.screenWidth
        val surfaceHeight = job.spec.screenHeight
        val appearance = job.spec.appearance
        val palette = Palettes.byId(appearance.paletteId)
        val rates = ViewerPrefs.renderRates(context)
        val maxPixels = ExportBudget.maxPixels(context)

        return when (val spec = job.spec) {
            is JobSpec.Video -> {
                val plan = spec.toPlan()
                videos.export(
                    plan = plan,
                    aspectWidth = surfaceWidth,
                    aspectHeight = surfaceHeight,
                    detail = appearance.detail,
                    palette = palette,
                    colorCycle = appearance.colorCycle,
                    colorOffset = appearance.colorOffset,
                    work = ExportWorkPlan.of(plan, surfaceWidth, surfaceHeight, appearance.detail),
                    rates = rates,
                    pause = pause,
                    onProgress = onProgress,
                    onRatesMeasured = { ViewerPrefs.setRenderRates(context, it) },
                )
            }

            is JobSpec.Image -> {
                val viewport = spec.viewport.toViewport()
                // A still has one frame and no encoder to keep open, so pausing it
                // waits before the render rather than inside it.
                pause.await()
                images.export(
                    kind = spec.kind,
                    viewport = viewport,
                    size = spec.resolution,
                    aspectWidth = surfaceWidth,
                    aspectHeight = surfaceHeight,
                    detail = appearance.detail,
                    palette = palette,
                    colorCycle = appearance.colorCycle,
                    colorOffset = appearance.colorOffset,
                    customWidth = spec.customWidth,
                    customHeight = spec.customHeight,
                    maxPixels = maxPixels,
                    onProgress = { fraction ->
                        onProgress(
                            VideoProgress(
                                phase = if (fraction < ORBIT_SHARE) {
                                    ExportPhase.ReferenceOrbit(fraction / ORBIT_SHARE)
                                } else {
                                    ExportPhase.Frames
                                },
                                framesDone = if (fraction >= 1f) 1 else 0,
                                frameCount = 1,
                                fraction = fraction,
                            )
                        )
                    },
                )
            }
        }
    }

}

/** The hold, in the app's preferences alongside everything else the viewer remembers. */
class PrefsHoldStore(private val context: Context) : HoldStore {
    override var held: Boolean
        get() = ViewerPrefs.queueHeld(context)
        set(value) = ViewerPrefs.setQueueHeld(context, value)
}
