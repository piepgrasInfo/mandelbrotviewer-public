package info.piepgras.mandelbrotviewer

import org.jetbrains.compose.resources.StringResource
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * VideoExportService builds the export notification from Android resources (its first one
 * cannot wait for a Compose resource to load). Every string the two labels it shows can ask
 * for must therefore have an Android twin in [ANDROID_LABEL_STRINGS]; a branch added to a
 * label without one would end the service with "no Android twin" on the device that first
 * reaches it.
 */
class AndroidLabelStringsTest {

    private val asked = mutableSetOf<StringResource>()
    private val record: (StringResource, Array<out Any>) -> String = { res, _ -> asked += res; res.key }

    @Test
    fun `the notification's labels only ask for strings that have an Android twin`() {
        val viewport = ViewportSpec("-0.5", "0", 1.0)
        val video = JobSpec.Video(start = viewport, end = ViewportSpec("-0.5", "0", 0.001))
        val image = JobSpec.Image(viewport = viewport, resolution = ExportResolution.HD)
        val screen = JobSpec.Image(viewport = viewport, resolution = ExportResolution.SCREEN)
        for (spec in listOf(video, image, screen)) jobTitle(ExportJob(id = "j", spec = spec, enqueuedAt = 0L), record)
        val remaining = listOf(null, 30_000L, 20 * 60_000L, 3 * 3_600_000L)
        for (phase in listOf(ExportPhase.ReferenceOrbit(0.4f), ExportPhase.Frames)) {
            for (left in remaining) {
                videoProgressLabel(VideoProgress(phase, 10, 100, elapsedMillis = 5_000L, remainingMillis = left), 0L, record)
            }
        }
        // Every branch of both labels was reached: two kinds and two sizes, two phases,
        // three ways of saying the time left.
        assertEquals(9, asked.size)
        assertEquals(emptySet<String>(), asked.map { it.key }.toSet() - ANDROID_LABEL_STRINGS.keys.map { it.key }.toSet())
    }
}
