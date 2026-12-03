package info.piepgras.mandelbrotviewer.ui

import androidx.compose.runtime.Composable
import info.piepgras.mandelbrotviewer.PERMISSIONS_ASSET
import info.piepgras.mandelbrotviewer.resources.Res
import info.piepgras.mandelbrotviewer.resources.legal_permissions

/**
 * The iPhone's Permissions entry is the Permissions document itself (legal/ios/permissions.md,
 * bundled): iOS asks for one thing, add-only access to Photos, and has nothing like Android's
 * per-permission switches to show a live state for - while the document also covers what the
 * app may use without asking (the background export, the Files folder) and what it never
 * requests. The App Store privacy policy sends readers here for exactly that.
 */
@Composable
actual fun PermissionsScreen(onBack: () -> Unit) {
    MarkdownDocumentScreen(asset = PERMISSIONS_ASSET, titleRes = Res.string.legal_permissions, onBack = onBack)
}
