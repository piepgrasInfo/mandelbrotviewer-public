package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.DeepLocations
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BookmarkTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `a deep coordinate survives the round trip to JSON and back`() {
        // The reason coordinates are stored as strings. This one is 120 significant
        // digits; a JSON number would keep about 17 of them, which at 1e100
        // magnification means landing somewhere else entirely.
        val original = DeepLocations.SPIRAL
        val bookmark = Bookmark.of(
            id = "x", name = "deep", kind = FractalKind.Mandelbrot, viewport = original,
            paletteId = Palettes.ICE.id, colorCycle = 700f, colorOffset = 0.25f,
            detail = 2f, createdAt = 1L,
        )

        val restored = json.decodeFromString<Bookmark>(json.encodeToString(bookmark)).viewport

        assertEquals(0, original.centerRe.compareTo(restored.centerRe))
        assertEquals(0, original.centerIm.compareTo(restored.centerIm))
        assertEquals(original.span, restored.span, absoluteTolerance = 0.0)
        assertEquals(original, restored)
        assertTrue(bookmark.centerRe.length > 100, "expected a genuinely long coordinate")
    }

    @Test
    fun `appearance settings survive the round trip`() {
        val bookmark = Bookmark.of(
            id = "x", name = "somewhere", kind = FractalKind.Mandelbrot, viewport = Viewport.HOME,
            paletteId = Palettes.TWILIGHT.id, colorCycle = 123f, colorOffset = 0.5f,
            detail = 4f, createdAt = 99L,
        )
        assertEquals(bookmark, json.decodeFromString<Bookmark>(json.encodeToString(bookmark)))
    }

    @Test
    fun `unknown fields from a newer version do not break loading`() {
        val stored = """[{"id":"a","name":"n","centerRe":"-0.5","centerIm":"0","span":1.0,"whatIsThis":7}]"""
        val restored = json.decodeFromString<List<Bookmark>>(stored)
        assertEquals(1, restored.size)
        assertEquals(Palettes.DEFAULT.id, restored.first().paletteId)
    }

    @Test
    fun `a Julia place remembers which Julia set it is in`() {
        // The parameter can itself be a hundred-digit coordinate picked deep inside
        // the Mandelbrot set, so it round-trips as a string like the centre does.
        val julia = FractalKind.Julia(DeepLocations.SPIRAL.centerRe, DeepLocations.SPIRAL.centerIm)
        val bookmark = Bookmark.of(
            id = "j", name = "a julia set", kind = julia, viewport = Viewport.JULIA_HOME,
            paletteId = Palettes.ICE.id, colorCycle = 40f, colorOffset = 0f,
            detail = 1f, createdAt = 1L,
        )

        val restored = json.decodeFromString<Bookmark>(json.encodeToString(bookmark))

        assertEquals(julia, restored.kind)
        assertTrue(restored.juliaRe!!.length > 100, "expected the full parameter")
    }

    @Test
    fun `a place saved before Julia sets existed reads as the Mandelbrot set`() {
        val stored = """[{"id":"a","name":"n","centerRe":"-0.5","centerIm":"0","span":1.0}]"""
        val restored = json.decodeFromString<List<Bookmark>>(stored)
        assertEquals(FractalKind.Mandelbrot, restored.first().kind)
    }

    @Test
    fun `the built-in places are usable and distinct`() {
        assertEquals(Bookmark.BUILT_IN.size, Bookmark.BUILT_IN.map { it.id }.toSet().size)
        for (bookmark in Bookmark.BUILT_IN) {
            assertTrue(bookmark.builtIn, "${bookmark.id} must be marked built-in")
            assertNotNull(bookmark.nameRes, "${bookmark.id} needs a translatable label")
            assertEquals(bookmark.paletteId, Palettes.byId(bookmark.paletteId).id)
            // Constructing the viewport parses the stored strings; a malformed one throws.
            assertTrue(bookmark.viewport.span > 0.0)
        }
    }

    @Test
    fun `the deep landmark really is deep enough to need perturbation`() {
        val deep = Bookmark.BUILT_IN.first { it.id == "deep" }.viewport
        assertTrue(deep.magnification > 1e90, "magnification was ${deep.magnification}")
        assertTrue(
            deep.pixelSpan(1080, 2400) < info.piepgras.mandelbrotviewer.fractal.MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT
        )
    }
}
