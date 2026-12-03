package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.LocalPlatformActions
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.piepgras.mandelbrotviewer.LICENSE_ASSET
import info.piepgras.mandelbrotviewer.PRIVACY_POLICY_ASSET
import info.piepgras.mandelbrotviewer.SOURCE_CODE_URL
import info.piepgras.mandelbrotviewer.TERMS_OF_SERVICE_ASSET
import info.piepgras.mandelbrotviewer.ViewerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    viewModel: ViewerViewModel,
    onBack: () -> Unit,
    onOpenLegal: (asset: String, titleRes: StringResource) -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val version = LocalPlatformActions.current.appVersion
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.about_title)) },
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
            Text(stringResource(Res.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(
                text = stringResource(Res.string.about_version, version.name, version.code),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            Text(stringResource(Res.string.about_what), style = MaterialTheme.typography.bodyMedium)
            Text(
                text = stringResource(Res.string.about_more),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            Text(
                text = stringResource(aboutOfflineText()),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            // The licence the terms point at (Terms of Service, section 4), said here as
            // well, because few people re-open the terms after the first run.
            Text(
                text = stringResource(Res.string.about_license),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )

            // The app's settings live here: there is no separate settings screen,
            // and everything in this section is a viewer preference rather than a
            // fact about the app.
            Text(
                text = stringResource(Res.string.settings_display),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 24.dp, bottom = 4.dp),
            )
            HorizontalDivider()
            SettingSwitch(
                titleRes = Res.string.settings_status_panel,
                summaryRes = Res.string.settings_status_panel_hint,
                checked = state.statusPanelVisible,
                onCheckedChange = viewModel::setStatusPanelVisible,
            )

            Text(
                text = stringResource(Res.string.about_legal),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 24.dp, bottom = 4.dp),
            )
            HorizontalDivider()
            LegalLink(Res.string.legal_privacy, PRIVACY_POLICY_ASSET, onOpenLegal)
            LegalLink(Res.string.legal_terms, TERMS_OF_SERVICE_ASSET, onOpenLegal)
            // There is no EULA: the MIT License is the licence, and this is its text,
            // with the notices of everything the app is built on.
            LegalLink(Res.string.legal_license, LICENSE_ASSET, onOpenLegal)
            // The interactive Permissions screen carries the same facts as the
            // legal/permissions.md document, one card per permission with the
            // device's actual decision - so the row goes there, not to the document.
            PermissionsLink(Res.string.legal_permissions, onOpenPermissions)
            SourceLink(Res.string.legal_source, SOURCE_CODE_URL)
        }
    }
}

@Composable
private fun SettingSwitch(
    titleRes: StringResource,
    summaryRes: StringResource,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    // The whole row toggles, not just the thumb: a switch without its label is
    // a puzzle, and the thumb alone is a small target on a settings screen.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(summaryRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionsLink(
    titleRes: StringResource,
    onOpenPermissions: () -> Unit,
) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenPermissions() }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
}

/**
 * A hand-off, not a fetch: Android gives the address to the browser, which does the
 * talking - the privacy policy and the permissions document list this link by name, and
 * a new one has to be added there too. Tried and caught rather than resolved: a device
 * can have no browser at all, and resolving first would need a <queries> entry in the
 * manifest, which would have to be explained in legal/permissions.md.
 */
@Composable
private fun SourceLink(
    titleRes: StringResource,
    url: String,
) {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { runCatching { uriHandler.openUri(url) } }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
}

@Composable
private fun LegalLink(
    titleRes: StringResource,
    asset: String,
    onOpenLegal: (String, StringResource) -> Unit,
) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenLegal(asset, titleRes) }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
}
