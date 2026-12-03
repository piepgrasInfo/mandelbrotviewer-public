package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.ViewerUiState
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.JuliaPresets
import info.piepgras.mandelbrotviewer.fractal.Viewport

/**
 * Picking which Julia set to look at.
 *
 * The two ways in are both here because they answer different questions. The presets
 * answer "show me one"; the centre of the current view answers "what does *this*
 * point of the Mandelbrot set look like as a Julia set", which is the question the
 * two fractals exist to connect — and which is worth asking from a hundred digits
 * deep, where nobody has looked before.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JuliaSheet(
    state: ViewerUiState,
    onShowJulia: (FractalKind.Julia) -> Unit,
    onShowMandelbrot: () -> Unit,
    onDismiss: () -> Unit,
) {
    val fromCentre = remember(state.mandelbrotViewport) {
        FractalKind.Julia(state.mandelbrotViewport.centerRe, state.mandelbrotViewport.centerIm)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(Res.string.julia_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(Res.string.julia_explain),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (state.julia != null) {
                Text(
                    text = stringResource(Res.string.julia_current, state.julia.format()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = { onShowMandelbrot(); onDismiss() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    Text(
                        text = stringResource(Res.string.julia_back),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Preview(
                    state = state,
                    kind = fromCentre,
                    modifier = Modifier.size(84.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.julia_from_centre),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(Res.string.julia_parameter, fromCentre.format()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { onShowJulia(fromCentre); onDismiss() },
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        Text(stringResource(Res.string.julia_open))
                    }
                }
            }

            Text(
                text = stringResource(Res.string.julia_presets),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 6.dp),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(JuliaPresets.ALL, key = { it.id }) { preset ->
                    Column(
                        modifier = Modifier
                            .size(width = 96.dp, height = 122.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onShowJulia(preset.kind); onDismiss() }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Preview(
                            state = state,
                            kind = preset.kind,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                        )
                        Text(
                            text = juliaPresetName(preset.nameRes),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Preview(state: ViewerUiState, kind: FractalKind.Julia, modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(androidx.compose.ui.graphics.Color(state.palette.interiorColor))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
    ) {
        FractalThumbnail(
            kind = kind,
            viewport = Viewport.JULIA_HOME,
            palette = state.palette,
            colorCycle = state.colorCycle,
            colorOffset = state.colorOffset,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        )
    }
}
