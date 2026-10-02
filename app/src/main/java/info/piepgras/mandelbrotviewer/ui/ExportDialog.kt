package info.piepgras.mandelbrotviewer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.ExportResolution
import info.piepgras.mandelbrotviewer.R

/**
 * Chooses a resolution and what to do with the result.
 *
 * The export re-renders rather than scaling up the screen bitmap: the viewport is
 * measured in the complex plane, not in pixels, so a 4K export of the same view is
 * genuinely four times the detail, not four times the blur.
 */
@Composable
fun ExportDialog(
    dimensionsFor: (ExportResolution) -> Pair<Int, Int>,
    onQueue: (ExportResolution) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(ExportResolution.FULL_HD) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_title)) },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                for (size in ExportResolution.entries) {
                    val (width, height) = dimensionsFor(size)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = size }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == size, onClick = null)
                        Column(modifier = Modifier.padding(start = 10.dp)) {
                            Text(labelFor(size))
                            Text(
                                text = stringResource(R.string.export_dimensions, width, height),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.exports_kept_short),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onQueue(selected) }) {
                Text(stringResource(R.string.export_add_to_queue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun labelFor(size: ExportResolution): String = when (size) {
    ExportResolution.HD -> stringResource(R.string.export_size_hd)
    ExportResolution.FULL_HD -> stringResource(R.string.export_size_fullhd)
    ExportResolution.UHD -> stringResource(R.string.export_size_uhd)
    ExportResolution.SCREEN -> stringResource(R.string.export_size_screen)
}
