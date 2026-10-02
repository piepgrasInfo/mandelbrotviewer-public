package info.piepgras.mandelbrotviewer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.FractalRenderer
import info.piepgras.mandelbrotviewer.fractal.IterationBudget
import info.piepgras.mandelbrotviewer.fractal.OrbitCache
import info.piepgras.mandelbrotviewer.fractal.Palette
import info.piepgras.mandelbrotviewer.fractal.RenderRequest
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A small square picture of one view, rendered by the same engine as the main canvas.
 *
 * Worth the cost: every place this appears — picking a Julia parameter, choosing the
 * two ends of an animation — is a choice between things that can only be told apart
 * by looking at them. A coordinate and a magnification do not distinguish a spiral
 * from a blank stretch of interior; a thumbnail does.
 *
 * The render is cancellable and keyed on everything it depends on, so scrolling a
 * list of these away abandons the ones that went off screen.
 */
@Composable
fun FractalThumbnail(
    kind: FractalKind,
    viewport: Viewport,
    palette: Palette,
    colorCycle: Float,
    colorOffset: Float,
    modifier: Modifier = Modifier,
    resolution: Int = DEFAULT_RESOLUTION,
) {
    val image by produceState<ImageBitmap?>(
        initialValue = null,
        kind,
        viewport,
        palette.id,
        colorCycle,
        colorOffset,
        resolution,
    ) {
        value = null
        value = withContext(Dispatchers.Default) {
            renderThumbnail(kind, viewport, palette, colorCycle, colorOffset, resolution)
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val ready = image
        if (ready != null) {
            Image(
                bitmap = ready,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // The thumbnail is drawn several times larger than it is rendered;
                // without smoothing it looks like a mistake rather than a preview.
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color(palette.colorAt(0.5f)),
            )
        }
    }
}

private suspend fun renderThumbnail(
    kind: FractalKind,
    viewport: Viewport,
    palette: Palette,
    colorCycle: Float,
    colorOffset: Float,
    resolution: Int,
): ImageBitmap? {
    val values = FloatArray(resolution * resolution)
    val outcome = FractalRenderer(initialStep = 1).render(
        request = RenderRequest(
            viewport = viewport,
            width = resolution,
            height = resolution,
            maxIter = IterationBudget.forViewport(viewport),
            kind = kind,
        ),
        target = values,
        orbitCache = OrbitCache(),
    ) ?: return null
    val pixels = IntArray(resolution * resolution)
    palette.colorize(outcome.values, pixels, colorCycle, colorOffset)
    val bitmap = createBitmap(resolution, resolution)
    bitmap.setPixels(pixels, 0, resolution, 0, 0, resolution, resolution)
    return bitmap.asImageBitmap()
}

/**
 * Small enough that even a view a hundred decades deep — where every pixel costs tens
 * of thousands of iterations — arrives while the user is still reading the label.
 */
private const val DEFAULT_RESOLUTION = 96
