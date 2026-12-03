package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.Palettes

/**
 * Renders whatever a job asks for: a zoom as an MP4, a still as a PNG.
 *
 * The one place the queue meets the exporters. It reconstructs the render from the
 * [JobSpec] alone — nothing is taken from whatever the viewer happens to be showing —
 * which is what makes a job that has sat in the queue for an hour, or arrived from
 * another device, render the picture it describes rather than the one on screen.
 *
 * The same on both platforms; what differs is behind [images] and [videos] (how a PNG
 * and an MP4 are written) and [maxImagePixels] (how much picture this device can hold).
 */
class ExportJobRunner(
    private val preferences: Preferences,
    private val maxImagePixels: () -> Long,
    private val images: ImageExporter,
    private val videos: VideoExporter,
) : JobRunner {

    override suspend fun run(
        job: ExportJob,
        pause: PauseGate,
        onProgress: (VideoProgress) -> Unit,
    ): String {
        val surfaceWidth = job.spec.screenWidth
        val surfaceHeight = job.spec.screenHeight
        val appearance = job.spec.appearance
        val palette = Palettes.byId(appearance.paletteId)
        val rates = ViewerPrefs.renderRates(preferences)
        val maxPixels = maxImagePixels()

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
                    onRatesMeasured = { ViewerPrefs.setRenderRates(preferences, it) },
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

    private companion object {
        /** Matches the share [ImageExporter] gives the orbit on its own bar. */
        const val ORBIT_SHARE = ImageExporter.ORBIT_SHARE
    }
}
