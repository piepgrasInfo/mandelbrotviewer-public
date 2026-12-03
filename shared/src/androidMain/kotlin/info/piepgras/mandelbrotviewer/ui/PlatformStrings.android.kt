package info.piepgras.mandelbrotviewer.ui

import androidx.compose.runtime.Composable
import info.piepgras.mandelbrotviewer.resources.Res
import info.piepgras.mandelbrotviewer.resources.about_offline
import info.piepgras.mandelbrotviewer.resources.animation_cost_hint
import info.piepgras.mandelbrotviewer.resources.exports_location
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

actual fun animationCostHint(): StringResource = Res.string.animation_cost_hint

actual fun aboutOfflineText(): StringResource = Res.string.about_offline

@Composable
actual fun exportsLocationText(directory: String): String = stringResource(Res.string.exports_location, directory)
