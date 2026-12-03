package info.piepgras.mandelbrotviewer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import info.piepgras.mandelbrotviewer.ui.theme.MandelbrotviewerTheme
import platform.UIKit.UIViewController

/** The iOS entry point, called by the SwiftUI shell (ContentView.swift) as MainViewControllerKt.MainViewController(). */
fun MainViewController(): UIViewController = ComposeUIViewController {
    val platform = remember { IosPlatform.shared }
    val actions = remember { IosPlatformActions() }
    MandelbrotviewerTheme(dynamicColor = false) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            CompositionLocalProvider(LocalPlatformActions provides actions) {
                App(platform)
            }
        }
    }
}
