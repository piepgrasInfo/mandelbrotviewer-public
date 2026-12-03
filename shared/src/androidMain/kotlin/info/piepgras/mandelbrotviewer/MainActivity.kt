package info.piepgras.mandelbrotviewer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import info.piepgras.mandelbrotviewer.ui.theme.MandelbrotviewerTheme

/** The single Activity: the Android shell around the shared [App]. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as MandelbrotviewerApp
        setContent {
            val platform = remember { AndroidPlatform(app) }
            val actions = remember { AndroidPlatformActions(app) }
            // The fractal supplies the colour in this app; a wallpaper-derived palette
            // would fight it, so dynamic colour is off.
            MandelbrotviewerTheme(dynamicColor = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    CompositionLocalProvider(LocalPlatformActions provides actions) {
                        App(platform)
                    }
                }
            }
        }
    }
}
