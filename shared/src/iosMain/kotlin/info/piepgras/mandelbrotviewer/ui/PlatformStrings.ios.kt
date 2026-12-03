package info.piepgras.mandelbrotviewer.ui

import androidx.compose.runtime.Composable
import info.piepgras.mandelbrotviewer.IosHosts
import info.piepgras.mandelbrotviewer.resources.Res
import info.piepgras.mandelbrotviewer.resources.about_offline_ios
import info.piepgras.mandelbrotviewer.resources.animation_cost_hint_ios_background
import info.piepgras.mandelbrotviewer.resources.animation_cost_hint_ios_paused
import info.piepgras.mandelbrotviewer.resources.exports_location_ipad
import info.piepgras.mandelbrotviewer.resources.exports_location_iphone
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad

/** iOS 26 and later carry an export on in the background; earlier versions pause it. */
actual fun animationCostHint(): StringResource =
    if (IosHosts.continuedProcessing != null) Res.string.animation_cost_hint_ios_background else Res.string.animation_cost_hint_ios_paused

/** The app contains no networking code - iOS has no internet permission to point at. */
actual fun aboutOfflineText(): StringResource = Res.string.about_offline_ios

/** Documents/Exports, which UIFileSharingEnabled puts in the Files app under the app's name. */
@Composable
actual fun exportsLocationText(directory: String): String = stringResource(
    if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) {
        Res.string.exports_location_ipad
    } else {
        Res.string.exports_location_iphone
    },
)
