package info.piepgras.mandelbrotviewer.ui

import org.jetbrains.compose.resources.StringResource
import info.piepgras.mandelbrotviewer.resources.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp

/**
 * The two mathematics articles the app ships with: a short summary readable in
 * a few minutes, and the long one with the history, the derivations, the worked
 * pixel-colour example, footnotes and references.
 *
 * The renderer is shared with the legal documents; only the assets differ.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MathScreen(
    onBack: () -> Unit,
    onOpenArticle: (asset: String, titleRes: StringResource) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.math_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            MathLink(
                titleRes = Res.string.math_brief_title,
                summaryRes = Res.string.math_brief_summary,
                onOpen = { onOpenArticle(info.piepgras.mandelbrotviewer.MATH_BRIEF_ASSET, Res.string.math_brief_title) },
            )
            HorizontalDivider()
            MathLink(
                titleRes = Res.string.math_detail_title,
                summaryRes = Res.string.math_detail_summary,
                onOpen = { onOpenArticle(info.piepgras.mandelbrotviewer.MATH_DETAIL_ASSET, Res.string.math_detail_title) },
            )
        }
    }
}

@Composable
private fun MathLink(
    titleRes: StringResource,
    summaryRes: StringResource,
    onOpen: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(summaryRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
