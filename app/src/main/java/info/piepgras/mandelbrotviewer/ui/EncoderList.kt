package info.piepgras.mandelbrotviewer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.EncoderInfo
import info.piepgras.mandelbrotviewer.R
import info.piepgras.mandelbrotviewer.SizeSupport
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Every video encoder on this device and what it says about each size on offer.
 *
 * A diagnostic, folded away by default: when a size is greyed out, this is where the
 * reason is. Encoder names, ranges and alignments are the device's own words, so the
 * list is mostly numbers and the only translated parts are the labels around them.
 */
@Composable
fun EncoderList(encoders: List<EncoderInfo>) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.encoders_title),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!open) return@Column
        if (encoders.isEmpty()) {
            Text(
                text = stringResource(R.string.encoders_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (encoder in encoders) {
            EncoderEntry(encoder)
        }
    }
}

@Composable
private fun EncoderEntry(encoder: EncoderInfo) {
    val kind = stringResource(if (encoder.hardware) R.string.encoder_hardware else R.string.encoder_software)
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Text(
            text = "${encoder.codec.label} · ${encoder.name} · $kind",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(
                R.string.encoder_limits,
                "${encoder.widths.lower}×${encoder.heights.lower}",
                "${encoder.widths.upper}×${encoder.heights.upper}",
                "${encoder.widthAlignment}×${encoder.heightAlignment}",
                megabits(encoder.bitRates.lower),
                megabits(encoder.bitRates.upper),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (size in encoder.sizes) {
            Text(
                text = "${size.width}×${size.height}: " + sizeLine(size),
                style = MaterialTheme.typography.bodySmall,
                color = when (size.support) {
                    SizeSupport.Support.NONE -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun sizeLine(size: SizeSupport): String {
    val rates = size.frameRates?.let { "${fps(it.lower)}–${fps(it.upper)} fps" }
    return when (size.support) {
        SizeSupport.Support.DIRECT -> rates ?: stringResource(R.string.encoder_size_ok)
        SizeSupport.Support.ROTATED -> stringResource(R.string.encoder_size_rotated, rates ?: "")
        SizeSupport.Support.NONE -> stringResource(R.string.encoder_size_no)
    }
}

// Whole frames per second: the device answers with fractions like 120.47 and 0.0001.
private fun fps(value: Double): String = value.roundToInt().toString()

private fun megabits(bitsPerSecond: Int): String {
    val megabits = bitsPerSecond / 1_000_000.0
    return if (megabits >= 10) String.format(Locale.US, "%.0f", megabits) else String.format(Locale.US, "%.1f", megabits)
}
