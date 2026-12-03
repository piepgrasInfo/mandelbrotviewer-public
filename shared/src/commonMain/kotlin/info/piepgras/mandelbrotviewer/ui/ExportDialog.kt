package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.resources.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.ExportDimensions
import info.piepgras.mandelbrotviewer.ExportResolution

/**
 * Chooses a resolution and what to do with the result.
 *
 * The export re-renders rather than scaling up the screen bitmap: the viewport is
 * measured in the complex plane, not in pixels, so a 4K export of the same view is
 * genuinely four times the detail, not four times the blur. The preset sizes stop at
 * the frames every player and site agrees on; anything else is typed in, and the
 * numbers are remembered so a favourite odd frame does not have to be retyped.
 */
@Composable
fun ExportDialog(
    dimensionsFor: (ExportResolution, Int, Int) -> Pair<Int, Int>,
    maxPixels: Long,
    onQueue: (ExportResolution, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(ExportResolution.FULL_HD) }
    var customWidth by rememberSaveable { mutableIntStateOf(1920) }
    var customHeight by rememberSaveable { mutableIntStateOf(1080) }
    var editingCustom by remember { mutableStateOf(false) }

    if (editingCustom) {
        CustomSizeDialog(
            initialWidth = customWidth,
            initialHeight = customHeight,
            onConfirm = { width, height ->
                customWidth = width
                customHeight = height
                selected = ExportResolution.CUSTOM
                editingCustom = false
            },
            onDismiss = { editingCustom = false },
        )
    }

    // Refused while the selection is over the device's budget, which is the queue's
    // own limit: a job that cannot run is not put on it, and the reason is said here
    // rather than left to surface as a failure minutes later.
    val selectedWidth: Int
    val selectedHeight: Int
    if (selected.isCustom) {
        selectedWidth = customWidth
        selectedHeight = customHeight
    } else {
        val (width, height) = dimensionsFor(selected, 0, 0)
        selectedWidth = width
        selectedHeight = height
    }
    val tooLarge = selectedWidth.toLong() * selectedHeight > maxPixels

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.export_title)) },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                for (size in ExportResolution.entries) {
                    val custom = size.isCustom
                    val (width, height) =
                        if (custom) customWidth to customHeight else dimensionsFor(size, 0, 0)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (custom) {
                                    editingCustom = true
                                } else {
                                    selected = size
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected == size,
                            onClick = if (custom) {
                                { editingCustom = true }
                            } else {
                                { selected = size }
                            },
                        )
                        Column(modifier = Modifier.padding(start = 10.dp)) {
                            Text(labelFor(size))
                            Text(
                                text = stringResource(Res.string.export_dimensions, width, height),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (tooLarge) {
                    Text(
                        text = stringResource(Res.string.export_too_large),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Text(
                    text = stringResource(Res.string.exports_kept_short),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !tooLarge,
                onClick = {
                    if (selected.isCustom) {
                        onQueue(selected, customWidth, customHeight)
                    } else {
                        onQueue(selected, 0, 0)
                    }
                }
            ) {
                Text(stringResource(Res.string.export_add_to_queue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

/**
 * Asks for the two sides of a frame the presets do not offer.
 *
 * The bounds are [ExportDimensions]'s: sides of 16 to 32768 pixels, which keeps
 * the frame inside the largest export the app will attempt outright. The shape is
 * the user's to choose — a portrait or a square is a legitimate wish that no
 * preset answers.
 */
@Composable
fun CustomSizeDialog(
    initialWidth: Int,
    initialHeight: Int,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var width by remember { mutableStateOf(initialWidth.toString()) }
    var height by remember { mutableStateOf(initialHeight.toString()) }
    var complained by remember { mutableStateOf(false) }
    val valid = width.toIntOrNull() in ExportDimensions.MIN_SIDE..ExportDimensions.MAX_SIDE &&
        height.toIntOrNull() in ExportDimensions.MIN_SIDE..ExportDimensions.MAX_SIDE

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.export_custom_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = width,
                    onValueChange = {
                        width = it.filter(Char::isDigit).take(5)
                        complained = false
                    },
                    label = { Text(stringResource(Res.string.export_custom_width)) },
                    isError = complained,
                    singleLine = true,
                )
                OutlinedTextField(
                    value = height,
                    onValueChange = {
                        height = it.filter(Char::isDigit).take(5)
                        complained = false
                    },
                    label = { Text(stringResource(Res.string.export_custom_height)) },
                    isError = complained,
                    singleLine = true,
                )
                if (complained) {
                    Text(
                        text = stringResource(Res.string.export_custom_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (valid) {
                        onConfirm(width.toInt(), height.toInt())
                    } else {
                        complained = true
                    }
                }
            ) {
                Text(stringResource(Res.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
fun labelFor(size: ExportResolution): String = when (size) {
    ExportResolution.HD -> stringResource(Res.string.export_size_hd)
    ExportResolution.FULL_HD -> stringResource(Res.string.export_size_fullhd)
    ExportResolution.UHD -> stringResource(Res.string.export_size_uhd)
    ExportResolution.UHD_8K -> stringResource(Res.string.export_size_uhd8k)
    ExportResolution.UHD_16K -> stringResource(Res.string.export_size_uhd16k)
    ExportResolution.SCREEN -> stringResource(Res.string.export_size_screen)
    ExportResolution.CUSTOM -> stringResource(Res.string.export_size_custom)
}
