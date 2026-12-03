package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.resources.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.ViewerPrefs
import info.piepgras.mandelbrotviewer.ViewerUiState
import info.piepgras.mandelbrotviewer.fractal.IterationBudget
import info.piepgras.mandelbrotviewer.fractal.Palette
import info.piepgras.mandelbrotviewer.fractal.Palettes
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Colour controls, as a sheet over the picture rather than a screen away from it —
 * every one of these repaints from the escape values already in memory, so the
 * result is immediate and worth watching while you drag.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ColourSheet(
    state: ViewerUiState,
    onPalette: (String) -> Unit,
    onColourCycle: (Float) -> Unit,
    onColourOffset: (Float) -> Unit,
    onAppearanceSettled: () -> Unit,
    onDetail: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Half height, not full: every control in here repaints the fractal immediately,
        // and a sheet that covers the fractal hides the only feedback the controls have.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(Res.string.palette_title), style = MaterialTheme.typography.titleMedium)

            for (row in Palettes.ALL.chunked(2)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (palette in row) {
                        PaletteChip(
                            palette = palette,
                            selected = palette.id == state.paletteId,
                            onClick = { onPalette(palette.id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                }
            }

            LabelledSlider(
                label = stringResource(Res.string.colour_density),
                // Density spans 4..2000 iterations per colour cycle, which is far too wide a
                // range for a linear slider to be usable at the bottom end.
                value = logScaleToSlider(state.colorCycle),
                onValueChange = { onColourCycle(sliderToLogScale(it)) },
                onValueChangeFinished = onAppearanceSettled,
            )

            LabelledSlider(
                label = stringResource(Res.string.colour_shift),
                value = state.colorOffset,
                onValueChange = onColourOffset,
                onValueChangeFinished = onAppearanceSettled,
            )

            Text(
                text = stringResource(Res.string.detail_level),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 8.dp),
            )
            // FlowRow with short labels: four chips carrying their iteration counts
            // overflowed the width of an ordinary phone, and a Row does not scroll, so
            // the 2x and 4x options were clipped off the screen and could not be chosen
            // at all. The count for the selected one is spelled out underneath instead.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (multiplier in IterationBudget.MULTIPLIERS) {
                    FilterChip(
                        selected = state.detail == multiplier,
                        onClick = { onDetail(multiplier) },
                        label = { Text(stringResource(Res.string.detail_value, formatMultiplier(multiplier))) },
                    )
                }
            }
            val iterations = IterationBudget.forMagnification(state.viewport.magnification, state.detail)
            Text(
                text = stringResource(
                    Res.string.detail_at_zoom,
                    pluralStringResource(Res.plurals.viewer_iterations, iterations, iterations),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(Res.string.detail_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PaletteChip(
    palette: Palette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
            )
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = RoundedCornerShape(6.dp),
                )
        ) {
            // One full cycle of the gradient, which is what the palette actually looks
            // like on the fractal.
            val steps = size.width.toInt().coerceIn(1, 512)
            val stripe = size.width / steps
            for (i in 0 until steps) {
                drawRect(
                    color = Color(palette.colorAt(i.toFloat() / steps)),
                    topLeft = androidx.compose.ui.geometry.Offset(i * stripe, 0f),
                    size = androidx.compose.ui.geometry.Size(stripe + 1f, size.height),
                )
            }
        }
        Text(
            text = paletteName(palette.id),
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun LabelledSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun formatMultiplier(multiplier: Float): String =
    if (multiplier == multiplier.toInt().toFloat()) multiplier.toInt().toString() else multiplier.toString()

private fun logScaleToSlider(cycle: Float): Float {
    val low = ln(ViewerPrefs.MIN_COLOR_CYCLE)
    val high = ln(ViewerPrefs.MAX_COLOR_CYCLE)
    return ((ln(cycle.coerceIn(ViewerPrefs.MIN_COLOR_CYCLE, ViewerPrefs.MAX_COLOR_CYCLE)) - low) / (high - low))
        .coerceIn(0f, 1f)
}

private fun sliderToLogScale(position: Float): Float {
    val low = ln(ViewerPrefs.MIN_COLOR_CYCLE)
    val high = ln(ViewerPrefs.MAX_COLOR_CYCLE)
    return kotlin.math.E.toFloat().pow(low + position.coerceIn(0f, 1f) * (high - low))
        .roundToInt()
        .toFloat()
        .coerceIn(ViewerPrefs.MIN_COLOR_CYCLE, ViewerPrefs.MAX_COLOR_CYCLE)
}
