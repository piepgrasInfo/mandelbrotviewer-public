package info.piepgras.mandelbrotviewer.fractal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class ViewportTest {

    private val width = 1080
    private val height = 2280

    @Test
    fun `the home view frames the whole set`() {
        val home = Viewport.HOME
        assertEquals(1.0, home.magnification, 1e-9)
        // The set spans roughly -2.05..0.55 horizontally; the shorter screen edge must cover it.
        assertTrue(home.span >= 2.7)
    }

    @Test
    fun `zooming keeps the point under the pivot in place`() {
        val before = Viewport.HOME
        val pivotX = 300.0
        val pivotY = 900.0
        val target = before.complexAt(pivotX, pivotY, width, height)

        var viewport = before
        repeat(30) { viewport = viewport.zoomBy(1.6, pivotX, pivotY, width, height) }

        val after = viewport.complexAt(pivotX, pivotY, width, height)
        // After 30 steps the view is ~1e6 times smaller; the anchored point must still be
        // under the finger, i.e. within a fraction of a pixel at the *new* scale.
        val tolerance = BigDecimal(viewport.pixelSpan(width, height))
        assertTrue(
            "real part drifted: ${target.first} vs ${after.first}",
            (target.first - after.first).abs() < tolerance,
        )
        assertTrue(
            "imaginary part drifted: ${target.second} vs ${after.second}",
            (target.second - after.second).abs() < tolerance,
        )
    }

    @Test
    fun `zooming in and back out returns to the same place`() {
        val before = Viewport.HOME
        val after = before
            .zoomBy(4.0, 200.0, 700.0, width, height)
            .zoomBy(0.25, 200.0, 700.0, width, height)
        assertEquals(before.span, after.span, before.span * 1e-12)
        assertTrue((before.centerRe - after.centerRe).abs() < BigDecimal("1e-20"))
        assertTrue((before.centerIm - after.centerIm).abs() < BigDecimal("1e-20"))
    }

    @Test
    fun `panning moves the image with the finger`() {
        val before = Viewport.HOME
        // Dragging right reveals what was to the left, so the centre moves left.
        val after = before.panBy(100.0, 0.0, width, height)
        assertTrue(after.centerRe < before.centerRe)
        // Dragging down reveals what was above, and the imaginary axis points up.
        val down = before.panBy(0.0, 100.0, width, height)
        assertTrue(down.centerIm > before.centerIm)
    }

    @Test
    fun `panning by a whole screen moves by a screen's worth of plane`() {
        val before = Viewport.HOME
        val after = before.panBy(width.toDouble(), 0.0, width, height)
        val moved = (before.centerRe - after.centerRe).toDouble()
        assertEquals(before.pixelSpan(width, height) * width, moved, 1e-12)
    }

    @Test
    fun `precision grows with the zoom`() {
        assertTrue(Viewport.HOME.decimalDigits >= 30)
        val deep = Viewport.HOME.withSpan(1e-100)
        assertTrue("expected well over 100 digits, got ${deep.decimalDigits}", deep.decimalDigits > 110)
        // Enough digits to place a pixel, or the centre itself would be quantised.
        val pixelDigits = 100 + Math.log10(width.toDouble()).toInt()
        assertTrue(deep.decimalDigits > pixelDigits)
    }

    @Test
    fun `the zoom stops before pixel offsets go subnormal`() {
        var viewport = Viewport.HOME
        repeat(3_000) { viewport = viewport.zoomBy(2.0, width / 2.0, height / 2.0, width, height) }
        assertTrue(viewport.atMaxZoom)
        assertEquals(Viewport.MIN_SPAN, viewport.span, 0.0)
        // The whole point of the floor: offsets must stay normal doubles.
        val offset = viewport.pixelSpan(width, height) * width
        assertTrue("pixel offsets went subnormal: $offset", offset > java.lang.Double.MIN_NORMAL)
    }

    @Test
    fun `zooming out stops at the home-ish scale`() {
        var viewport = Viewport.HOME
        repeat(50) { viewport = viewport.zoomBy(0.5, width / 2.0, height / 2.0, width, height) }
        assertTrue(viewport.atMinZoom)
        assertEquals(Viewport.MAX_SPAN, viewport.span, 0.0)
    }

    @Test
    fun `equality ignores BigDecimal scale`() {
        // 0.5 and 0.500 are the same number but not the same BigDecimal, and treating
        // them as different viewports would re-render the same frame forever.
        val a = Viewport(BigDecimal("-0.5"), BigDecimal("0.25"), 1.0)
        val b = Viewport(BigDecimal("-0.50000"), BigDecimal("0.2500"), 1.0)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, Viewport(BigDecimal("-0.5"), BigDecimal("0.25"), 0.5))
    }

    @Test
    fun `a viewport frames the same region whichever way the phone is held`() {
        val viewport = Viewport.HOME
        val portrait = viewport.pixelSpan(1080, 2280) * 1080
        val landscape = viewport.pixelSpan(2280, 1080) * 1080
        // The shorter edge covers `span` either way.
        assertEquals(viewport.span, portrait, 1e-12)
        assertEquals(viewport.span, landscape, 1e-12)
    }

    @Test
    fun `an already-rendered frame can be placed on a newer viewport`() {
        val rendered = Viewport.HOME
        val moved = rendered.panBy(120.0, -80.0, width, height)
        val (dx, dy) = moved.offsetOfCenterOf(rendered, width, height)
        // The old frame's centre should now sit 120 px right and 80 px up of centre.
        assertEquals(120.0, dx, 1e-6)
        assertEquals(-80.0, dy, 1e-6)
    }

    @Test
    fun `magnification formats readably at both ends`() {
        assertEquals("1.0x", Viewport.HOME.formatMagnification())
        assertTrue(Viewport.HOME.withSpan(1e-30).formatMagnification().contains("e30"))
    }

    @Test
    fun `the centre is reported to the digits that matter`() {
        val (re, im) = Viewport.of("-0.743643887037151", "0.131825904205330", 1e-12).formatCenter()
        assertTrue("got $re", re.startsWith("-0.7436438870371"))
        assertTrue("got $im", im.startsWith("0.1318259042053"))
    }

    @Test
    fun `deep centres keep their digits through a pan`() {
        val deep = Viewport.HOME.withSpan(1e-120)
        val panned = deep.panBy(1.0, 0.0, width, height)
        assertNotEquals(deep.centerRe, panned.centerRe)
        // A one-pixel pan at this depth must survive rounding, or panning would do nothing.
        val moved = (deep.centerRe - panned.centerRe).abs()
        assertTrue("a one-pixel pan was lost to rounding: $moved", moved > BigDecimal("1e-124"))
        assertFalse(panned.atMaxZoom)
    }
}
