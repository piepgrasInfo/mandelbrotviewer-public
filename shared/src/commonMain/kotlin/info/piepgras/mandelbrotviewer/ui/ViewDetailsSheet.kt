package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.formatUS
import info.piepgras.mandelbrotviewer.resources.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.ViewerUiState

/**
 * Everything the status panel knows, at full length.
 *
 * The panel in the corner truncates by design: at depth a coordinate runs to a
 * hundred digits and the corner box would become a column of ellipses. This
 * sheet is where that information is allowed to take up room — it starts half
 * height and can be dragged full screen, and the numbers are selectable so a
 * deep coordinate can be copied out in one piece.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewDetailsSheet(
    state: ViewerUiState,
    onDismiss: () -> Unit,
) {
    val viewport = state.viewport
    val julia = state.julia

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Half height by default like the colour sheet, but this one has a full
        // screen of content at depth, so it is worth dragging to the top.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(Res.string.details_title), style = MaterialTheme.typography.titleMedium)

            DetailRow(
                label = stringResource(Res.string.details_kind),
                value = if (julia != null) {
                    stringResource(Res.string.details_kind_julia, julia.format())
                } else {
                    stringResource(Res.string.details_kind_mandelbrot)
                },
            )
            DetailRow(
                label = stringResource(Res.string.details_magnification),
                value = viewport.formatMagnification(),
            )
            // The full coordinates, not the panel's trimmed ones: a hundred digits
            // wraps over as many lines as it needs here, and every one is visible.
            Column {
                Text(
                    text = stringResource(Res.string.details_center),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        text = stringResource(
                            Res.string.viewer_position,
                            viewport.centerRe.toPlainString(),
                            viewport.centerIm.toPlainString(),
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
            DetailRow(
                label = stringResource(Res.string.details_span),
                value = formatUS("%.6g", viewport.span),
            )
            DetailRow(
                label = stringResource(Res.string.details_iterations),
                value = pluralStringResource(Res.plurals.viewer_iterations, state.maxIter, state.maxIter),
            )
            DetailRow(
                label = stringResource(Res.string.detail_level),
                value = stringResource(Res.string.detail_value, shortMultiplier(state.detail)),
            )
            DetailRow(
                label = stringResource(Res.string.details_digits),
                value = pluralStringResource(Res.plurals.viewer_digits, viewport.decimalDigits, viewport.decimalDigits),
            )
            DetailRow(
                label = stringResource(Res.string.details_deep),
                value = stringResource(
                    if (state.usedPerturbation) Res.string.details_yes else Res.string.details_no,
                ),
            )
            DetailRow(
                label = stringResource(Res.string.details_palette),
                value = paletteName(state.paletteId),
            )
            DetailRow(
                label = stringResource(Res.string.colour_density),
                value = stringResource(Res.string.detail_value, shortMultiplier(state.colorCycle)),
            )
            DetailRow(
                label = stringResource(Res.string.colour_shift),
                value = formatUS("%.2f", state.colorOffset),
            )
            state.lastRenderMillis?.let {
                DetailRow(
                    label = stringResource(Res.string.details_render),
                    value = stringResource(Res.string.viewer_render_time, it),
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyLarge)
    }
}

/** 1f prints as "1", 0.5f as "0.5" — the multipliers and densities are all tidy numbers. */
private fun shortMultiplier(value: Float): String =
    if (value == value.toLong().toFloat()) value.toLong().toString() else value.toString()
