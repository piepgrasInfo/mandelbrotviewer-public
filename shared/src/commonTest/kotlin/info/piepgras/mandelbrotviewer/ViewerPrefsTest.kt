package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.DeepLocations
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Covers the parsing half of [ViewerPrefs]; the SharedPreferences half needs a Context
 * and is exercised by running the app.
 *
 * This exists because of a real crash: the span was written with putString and read
 * back with getFloat, which throws ClassCastException. The app started fine on a
 * fresh install and then died on every subsequent launch, before the first frame,
 * inside the ViewModel constructor.
 */
class ViewerPrefsTest {

    @Test
    fun `a stored viewport round-trips exactly - however deep`() {
        val original = DeepLocations.SPIRAL
        val restored = ViewerPrefs.parseViewport(
            original.centerRe.toPlainString(),
            original.centerIm.toPlainString(),
            original.span.toString(),
        )
        assertEquals(original, restored)
        assertEquals(original.span, restored.span, absoluteTolerance = 0.0)
    }

    @Test
    fun `the span survives as a string where a float would not`() {
        val restored = ViewerPrefs.parseViewport("-0.5", "0", "3.4429464559661873E-101")
        assertEquals(3.4429464559661873e-101, restored.span, absoluteTolerance = 0.0)
        // The point of the exercise: a float cannot hold this at all.
        assertEquals(0.0f, 3.4429464559661873e-101.toFloat(), absoluteTolerance = 0.0f)
    }

    @Test
    fun `nothing stored yet means the home view`() {
        assertEquals(Viewport.HOME, ViewerPrefs.parseViewport(null, null, null))
        assertEquals(Viewport.HOME, ViewerPrefs.parseViewport("-0.5", null, "1.0"))
        assertEquals(Viewport.HOME, ViewerPrefs.parseViewport("-0.5", "0", null))
    }

    @Test
    fun `malformed values fall back home rather than throwing`() {
        for (bad in listOf("", " ", "not a number", "0x10", "1,5", "∞")) {
            assertEquals(Viewport.HOME, ViewerPrefs.parseViewport(bad, "0", "1.0"), "re=$bad")
            assertEquals(Viewport.HOME, ViewerPrefs.parseViewport("-0.5", "0", bad), "span=$bad")
        }
    }

    @Test
    fun `a nonsensical span falls back home`() {
        for (bad in listOf("0", "-1", "NaN", "Infinity", "-0.0")) {
            assertEquals(Viewport.HOME, ViewerPrefs.parseViewport("-0.5", "0", bad), "span=$bad")
        }
    }
}
