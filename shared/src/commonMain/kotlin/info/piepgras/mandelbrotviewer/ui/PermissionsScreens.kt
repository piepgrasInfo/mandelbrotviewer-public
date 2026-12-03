package info.piepgras.mandelbrotviewer.ui

import androidx.compose.runtime.Composable

/**
 * What the app may and may not do on this device. Android has the house Permissions screen
 * (one card per permission the manifest declares, with the device's own answer); iOS lists
 * the one thing it ever asks for.
 */
@Composable
expect fun PermissionsScreen(onBack: () -> Unit)
