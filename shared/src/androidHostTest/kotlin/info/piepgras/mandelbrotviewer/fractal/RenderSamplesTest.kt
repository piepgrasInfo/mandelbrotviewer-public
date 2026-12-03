package info.piepgras.mandelbrotviewer.fractal

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Renders sample frames to PNG so a human can look at them. Skipped unless run with
 * `-Dmandelbrot.samples=true`, because it exists to be inspected, not to pass.
 *
 *   ./gradlew :shared:testAndroidHostTest --tests '*RenderSamplesTest*' -Dmandelbrot.samples=true
 *
 * The files land in shared/build/render-samples/.
 */
class RenderSamplesTest {

    private val size = 420

    @Test
    fun renderSamples() {
        assumeTrue("set -Dmandelbrot.samples=true to write sample images", enabled())
        val out = File("build/render-samples").apply { mkdirs() }
        val renderer = FractalRenderer()

        write(out, "01-home", Viewport.HOME, Palettes.EMBER, renderer)
        write(out, "02-seahorse", Viewport.of("-0.75", "0.1", 0.09), Palettes.EMBER, renderer)
        write(out, "03-elephant", Viewport.of("0.28", "0.01", 0.06), Palettes.CLASSIC, renderer)
        write(out, "04-triple-spiral", Viewport.of("-0.088", "0.654", 0.05), Palettes.ICE, renderer)

        val deep = DeepLocations.SPIRAL
        write(out, "05-deep-1e12", deep.withSpan(1e-12), Palettes.EMBER, renderer)
        write(out, "06-deep-1e30", deep.withSpan(1e-30), Palettes.CLASSIC, renderer)
        write(out, "07-deep-1e60", deep.withSpan(1e-60), Palettes.TWILIGHT, renderer)
        write(out, "08-deep-1e100", deep, Palettes.EMBER, renderer)

        for (palette in Palettes.ALL) {
            write(out, "palette-${palette.id}", Viewport.of("-0.75", "0.1", 0.09), palette, renderer)
        }

        // Every Julia parameter the app offers, at its home view, plus one picked from
        // deep inside the Mandelbrot set - which is the pairing the two fractals exist
        // to show and the only way to see whether it comes out as a picture.
        for ((index, preset) in JuliaPresets.ALL.withIndex()) {
            write(out, "julia-${index + 1}-${preset.id}", Viewport.JULIA_HOME, Palettes.TWILIGHT, renderer, preset.kind)
        }
        val fromDeep = FractalKind.Julia(DeepLocations.SPIRAL.centerRe, DeepLocations.SPIRAL.centerIm)
        write(out, "julia-7-from-1e100", Viewport.JULIA_HOME, Palettes.EMBER, renderer, fromDeep)

        // A zoom rendered as the animation would render it: one reference orbit for the
        // whole sequence, shared by frames a hundred decades apart. Flick through these
        // and the target has to stay in shot and the structure has to stay clean.
        writeZoom(out, renderer, ZoomPath(Viewport.HOME, DeepLocations.SPIRAL, frameCount = 12))

        println("samples written to ${out.absolutePath}")
    }

    /** The frames of a [ZoomPath], numbered so an image viewer plays them in order. */
    private fun writeZoom(dir: File, renderer: FractalRenderer, path: ZoomPath) {
        val cache = OrbitCache()
        for (frame in 0 until path.frameCount) {
            val viewport = path.viewportAt(frame)
            write(
                dir,
                "zoom-%02d".format(frame),
                viewport,
                Palettes.EMBER,
                renderer,
                reference = path.reference,
                cache = cache,
            )
        }
    }

    private fun enabled() = System.getProperty("mandelbrot.samples") == "true"

    private fun write(
        dir: File,
        name: String,
        viewport: Viewport,
        palette: Palette,
        renderer: FractalRenderer,
        kind: FractalKind = FractalKind.Mandelbrot,
        reference: Viewport? = null,
        cache: OrbitCache = OrbitCache(),
    ) {
        val maxIter = IterationBudget.forViewport(reference ?: viewport)
        val values = FloatArray(size * size)
        val started = System.currentTimeMillis()
        val outcome = runBlocking {
            renderer.render(RenderRequest(viewport, size, size, maxIter, kind, reference), values, cache)
        }!!
        val pixels = IntArray(size * size)
        palette.colorize(outcome.values, pixels, cycleLength = colorCycle(maxIter), offset = 0f)
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, size, size, pixels, 0, size)
        ImageIO.write(image, "png", File(dir, "$name.png"))
        println(
            "$name: ${viewport.formatMagnification()} maxIter=$maxIter " +
                "perturbed=${outcome.usedPerturbation} ${System.currentTimeMillis() - started}ms"
        )
    }

    private fun colorCycle(maxIter: Int): Float =
        (32.0 * Math.pow(maxIter / 256.0, 0.5)).toFloat().coerceAtLeast(8f)
}
