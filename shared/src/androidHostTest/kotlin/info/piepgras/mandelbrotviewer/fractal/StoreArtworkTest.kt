package info.piepgras.mandelbrotviewer.fractal

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Color
import java.awt.Font
import java.awt.LinearGradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Generates the Play Store feature graphic from the app's own renderer, so the
 * artwork is a real picture the app can draw rather than an illustration of one.
 *
 * Skipped unless asked for, because it writes into art/ and takes a minute:
 *
 *   ./gradlew :shared:testAndroidHostTest --tests '*StoreArtworkTest*' -Pmandelbrot.samples=true
 *
 * Output is TYPE_INT_RGB, which ImageIO writes as a 24-bit PNG with no alpha
 * channel - what Play requires, and what a screenshot straight off a device is not.
 */
class StoreArtworkTest {

    private val width = 1024
    private val height = 500

    /** Title, tagline (split around the exponent) and the line under it, per locale. */
    private data class Caption(
        val locale: String,
        val taglineBefore: String,
        val taglineAfter: String,
        val footnote: String,
    )

    private val captions = listOf(
        Caption("en-US", "Zoom 10", " deep into the set.", "No account. No ads. No internet permission."),
        Caption("de-DE", "Zoome 10", " tief in die Menge.", "Kein Konto. Keine Werbung. Kein Internet."),
        Caption("ru-RU", "\u041f\u043e\u0433\u0440\u0443\u0436\u0435\u043d\u0438\u0435 \u043d\u0430 10", " \u0432\u0433\u043b\u0443\u0431\u044c.", "\u0411\u0435\u0437 \u0430\u043a\u043a\u0430\u0443\u043d\u0442\u0430. \u0411\u0435\u0437 \u0440\u0435\u043a\u043b\u0430\u043c\u044b. \u0411\u0435\u0437 \u0438\u043d\u0442\u0435\u0440\u043d\u0435\u0442\u0430."),
    )

    @Test
    fun generateFeatureGraphic() {
        assumeTrue("set -Pmandelbrot.samples=true to regenerate store artwork", enabled())
        val art = File("../art").apply { mkdirs() }

        val options = mapOf(
            "a-spiral-1e30" to DeepLocations.SPIRAL.withSpan(1e-30),
            "b-spiral-1e101" to DeepLocations.SPIRAL,
            "c-seahorse" to DeepLocations.SEAHORSE_VALLEY,
            "d-spiral-1e12" to DeepLocations.SPIRAL.withSpan(1e-12),
        )
        val chosen = System.getProperty("mandelbrot.feature", "b-spiral-1e101")
        val viewport = options.getValue(chosen)

        // The fractal is rendered once; only the lettering differs per locale.
        val fractal = renderFractal(viewport)
        for (caption in captions) {
            ImageIO.write(compose(fractal, caption), "png", File(art, "feature_graphic.${caption.locale}.png"))
            println("wrote feature_graphic.${caption.locale}.png from $chosen")
        }
        // Unlocalised copy, for anything that wants a single file.
        ImageIO.write(compose(fractal, captions.first()), "png", File(art, "feature_graphic.png"))
    }

    private fun enabled() = System.getProperty("mandelbrot.samples") == "true"

    /** Colour cycle scaled to the iteration budget, as the app's own default does. */
    private fun cycleFor(viewport: Viewport): Float {
        val maxIter = IterationBudget.forViewport(viewport)
        return (40.0 * Math.pow(maxIter / 256.0, 0.42)).toFloat().coerceAtLeast(16f)
    }

    private fun renderFractal(viewport: Viewport): IntArray {
        val maxIter = IterationBudget.forViewport(viewport)
        val values = FloatArray(width * height)
        val outcome = runBlocking {
            FractalRenderer().render(RenderRequest(viewport, width, height, maxIter), values, OrbitCache())
        }!!
        val pixels = IntArray(width * height)
        Palettes.EMBER.colorize(outcome.values, pixels, cycleFor(viewport), 0f)
        return pixels
    }

    private fun compose(pixels: IntArray, caption: Caption): BufferedImage {
        // TYPE_INT_RGB: no alpha channel, which is what Play accepts.
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, width, height, pixels, 0, width)

        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        // A scrim so the text is legible whatever the fractal happens to be doing
        // underneath it. Three stops rather than two: a plain linear fade is already
        // half transparent by the middle of the canvas, which is exactly where the
        // tagline ends, so the last few words used to sit on bright filaments.
        g.paint = LinearGradientPaint(
            java.awt.geom.Point2D.Float(0f, 0f),
            java.awt.geom.Point2D.Float(width * 0.80f, 0f),
            floatArrayOf(0f, 0.56f, 1f),
            arrayOf(Color(0, 0, 0, 228), Color(0, 0, 0, 198), Color(0, 0, 0, 0)),
        )
        g.fillRect(0, 0, width, height)

        val bold = font(BOLD_CANDIDATES, Font.BOLD, 62f)
        val regular = font(REGULAR_CANDIDATES, Font.PLAIN, 27f)

        // Everything sits inside the middle 80% of the canvas: Play crops the feature
        // graphic for some placements, and the edges are the part that goes.
        val left = 76
        g.color = Color(0xEF, 0x6C, 0x00)
        g.fillRect(left, 176, 74, 6)

        g.font = bold
        g.color = Color.WHITE
        g.drawString("Mandelbrot", left, 252)
        g.drawString("Viewer", left, 316)

        g.color = Color(0xFF, 0xD6, 0xA8)
        drawTaglineWithExponent(g, left, 366, regular, caption)

        g.font = regular.deriveFont(21f)
        g.color = Color(255, 255, 255, 214)
        g.drawString(caption.footnote, left, 402)

        g.dispose()
        return image
    }

    /** Draws the tagline with a real raised exponent rather than a literal "^100". */
    private fun drawTaglineWithExponent(
        g: java.awt.Graphics2D,
        x: Int,
        y: Int,
        base: Font,
        caption: Caption,
    ) {
        val superscript = base.deriveFont(base.size2D * 0.62f)
        var cursor = x
        fun run(text: String, font: Font, dy: Int) {
            g.font = font
            g.drawString(text, cursor, y + dy)
            cursor += g.fontMetrics.stringWidth(text)
        }
        run(caption.taglineBefore, base, 0)
        run("100", superscript, -13)
        run(caption.taglineAfter, base, 0)
    }

    private fun font(candidates: List<String>, style: Int, size: Float): Font {
        for (path in candidates) {
            val file = File(path)
            if (file.exists()) {
                return runCatching {
                    Font.createFont(Font.TRUETYPE_FONT, file).deriveFont(size)
                }.getOrNull() ?: continue
            }
        }
        // Whatever the JDK maps "SansSerif" to. The graphic still renders; only the
        // letterforms differ, which is why the candidates are listed rather than assumed.
        return Font(Font.SANS_SERIF, style, size.toInt())
    }

    private companion object {
        val BOLD_CANDIDATES = listOf(
            "/usr/share/fonts/noto/NotoSans-Bold.ttf",
            "/usr/share/fonts/TTF/NotoSans-Bold.ttf",
            "/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf",
            "/usr/share/fonts/TTF/DejaVuSans-Bold.ttf",
        )
        val REGULAR_CANDIDATES = listOf(
            "/usr/share/fonts/noto/NotoSans-Regular.ttf",
            "/usr/share/fonts/TTF/NotoSans-Regular.ttf",
            "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf",
            "/usr/share/fonts/TTF/DejaVuSans.ttf",
        )
    }
}
