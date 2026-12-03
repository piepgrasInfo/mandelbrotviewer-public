package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode
import kotlin.math.log10
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ViewportTest {

    private val width = 1080
    private val height = 2280

    @Test
    fun `the home view frames the whole set`() {
        val home = Viewport.HOME
        assertEquals(1.0, home.magnification, absoluteTolerance = 1e-9)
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
            absDiff(target.first, after.first) < tolerance,
            "real part drifted: ${target.first} vs ${after.first}",
        )
        assertTrue(
            absDiff(target.second, after.second) < tolerance,
            "imaginary part drifted: ${target.second} vs ${after.second}",
        )
    }

    @Test
    fun `zooming in and back out returns to the same place`() {
        val before = Viewport.HOME
        val after = before
            .zoomBy(4.0, 200.0, 700.0, width, height)
            .zoomBy(0.25, 200.0, 700.0, width, height)
        assertEquals(before.span, after.span, absoluteTolerance = before.span * 1e-12)
        assertTrue(absDiff(before.centerRe, after.centerRe) < BigDecimal("1e-20"))
        assertTrue(absDiff(before.centerIm, after.centerIm) < BigDecimal("1e-20"))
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
        val moved = before.centerRe.subtract(after.centerRe, EXACT).toDouble()
        assertEquals(before.pixelSpan(width, height) * width, moved, absoluteTolerance = 1e-12)
    }

    @Test
    fun `precision grows with the zoom`() {
        assertTrue(Viewport.HOME.decimalDigits >= 30)
        val deep = Viewport.HOME.withSpan(1e-100)
        assertTrue(deep.decimalDigits > 110, "expected well over 100 digits, got ${deep.decimalDigits}")
        // Enough digits to place a pixel, or the centre itself would be quantised.
        val pixelDigits = 100 + log10(width.toDouble()).toInt()
        assertTrue(deep.decimalDigits > pixelDigits)
    }

    @Test
    fun `the zoom stops before pixel offsets go subnormal`() {
        var viewport = Viewport.HOME
        repeat(3_000) { viewport = viewport.zoomBy(2.0, width / 2.0, height / 2.0, width, height) }
        assertTrue(viewport.atMaxZoom)
        assertEquals(Viewport.MIN_SPAN, viewport.span, absoluteTolerance = 0.0)
        // The whole point of the floor: offsets must stay normal doubles.
        val offset = viewport.pixelSpan(width, height) * width
        assertTrue(offset > MIN_NORMAL, "pixel offsets went subnormal: $offset")
    }

    @Test
    fun `zooming out stops at the home-ish scale`() {
        var viewport = Viewport.HOME
        repeat(50) { viewport = viewport.zoomBy(0.5, width / 2.0, height / 2.0, width, height) }
        assertTrue(viewport.atMinZoom)
        assertEquals(Viewport.MAX_SPAN, viewport.span, absoluteTolerance = 0.0)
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
        assertEquals(viewport.span, portrait, absoluteTolerance = 1e-12)
        assertEquals(viewport.span, landscape, absoluteTolerance = 1e-12)
    }

    @Test
    fun `an already-rendered frame can be placed on a newer viewport`() {
        val rendered = Viewport.HOME
        val moved = rendered.panBy(120.0, -80.0, width, height)
        val (dx, dy) = moved.offsetOfCenterOf(rendered, width, height)
        // The old frame's centre should now sit 120 px right and 80 px up of centre.
        assertEquals(120.0, dx, absoluteTolerance = 1e-6)
        assertEquals(-80.0, dy, absoluteTolerance = 1e-6)
    }

    @Test
    fun `magnification formats readably at both ends`() {
        assertEquals("1.0x", Viewport.HOME.formatMagnification())
        assertTrue(Viewport.HOME.withSpan(1e-30).formatMagnification().contains("e30"))
    }

    @Test
    fun `the centre is reported to the digits that matter`() {
        val (re, im) = Viewport.of("-0.743643887037151", "0.131825904205330", 1e-12).formatCenter()
        assertTrue(re.startsWith("-0.7436438870371"), "got $re")
        assertTrue(im.startsWith("0.1318259042053"), "got $im")
    }

    @Test
    fun `deep centres keep their digits through a pan`() {
        val deep = Viewport.HOME.withSpan(1e-120)
        val panned = deep.panBy(1.0, 0.0, width, height)
        assertNotEquals(deep.centerRe, panned.centerRe)
        // A one-pixel pan at this depth must survive rounding, or panning would do nothing.
        val moved = absDiff(deep.centerRe, panned.centerRe)
        assertTrue(moved > BigDecimal("1e-124"), "a one-pixel pan was lost to rounding: $moved")
        assertFalse(panned.atMaxZoom)
    }

    /**
     * |a - b|, exactly: java.math's context-free subtract and abs are not in the common
     * BigDecimal, so this subtracts at a precision far beyond any operand here (whose
     * exact difference then needs no rounding) and takes the sign off by hand.
     */
    private fun absDiff(a: BigDecimal, b: BigDecimal): BigDecimal {
        val difference = a.subtract(b, EXACT)
        return if (difference.signum() < 0) difference.negate() else difference
    }

    private companion object {
        /** More digits than any centre in these tests carries, so a difference is exact. */
        val EXACT = MathContext(1000, RoundingMode.HALF_EVEN)

        /** java.lang.Double.MIN_NORMAL, 2^-1022: the smallest normal double. */
        val MIN_NORMAL = Double.fromBits(0x0010000000000000L)
    }
}
