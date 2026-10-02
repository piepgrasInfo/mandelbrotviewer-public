package info.piepgras.mandelbrotviewer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import info.piepgras.mandelbrotviewer.ui.AboutScreen
import info.piepgras.mandelbrotviewer.ui.AnimationScreen
import info.piepgras.mandelbrotviewer.ui.ExportsScreen
import info.piepgras.mandelbrotviewer.ui.QueueScreen
import info.piepgras.mandelbrotviewer.ui.MarkdownDocumentScreen
import info.piepgras.mandelbrotviewer.ui.MathScreen
import info.piepgras.mandelbrotviewer.ui.PermissionsScreen
import info.piepgras.mandelbrotviewer.ui.PlacesScreen
import info.piepgras.mandelbrotviewer.ui.ViewerScreen
import info.piepgras.mandelbrotviewer.ui.theme.MandelbrotviewerTheme

/**
 * The single Activity. A handful of screens and a back stack one level deep, so
 * screen switching is a sealed interface, a `when` and a BackHandler rather
 * than a navigation library - see CLAUDE.md.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // The fractal supplies the colour in this app; a wallpaper-derived palette
            // would fight it, so dynamic colour is off.
            MandelbrotviewerTheme(dynamicColor = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    MandelbrotApp()
                }
            }
        }
    }
}

private sealed interface Screen {
    data object Viewer : Screen
    data object Places : Screen
    data object Animation : Screen
    data object Exports : Screen
    data object Queue : Screen
    data object About : Screen
    data object Math : Screen
    data object Permissions : Screen
    data class Legal(val asset: String, val titleRes: Int) : Screen
    data class MathArticle(val asset: String, val titleRes: Int) : Screen

    companion object {
        /**
         * Saves the screen across configuration changes. A rotation recreates the
         * activity, and plain `remember` forgets — the complaint was a theory article
         * that closed itself whenever the screen flipped. The document screens save
         * their asset path and title, so an article is still open on the same words.
         */
        val Saver: androidx.compose.runtime.saveable.Saver<Screen, Any> =
            androidx.compose.runtime.saveable.Saver(
                save = { screen ->
                    when (screen) {
                        Viewer -> "viewer"
                        Places -> "places"
                        Animation -> "animation"
                        Exports -> "exports"
                        Queue -> "queue"
                        About -> "about"
                        Math -> "math"
                        Permissions -> "permissions"
                        is Legal -> listOf("legal", screen.asset, screen.titleRes.toString())
                        is MathArticle -> listOf("article", screen.asset, screen.titleRes.toString())
                    }
                },
                restore = { value ->
                    when (value) {
                        "viewer" -> Viewer
                        "places" -> Places
                        "animation" -> Animation
                        "exports" -> Exports
                        "queue" -> Queue
                        "about" -> About
                        "math" -> Math
                        "permissions" -> Permissions
                        is List<*> -> when (value[0]) {
                            "legal" -> Legal(value[1] as String, (value[2] as String).toInt())
                            "article" -> MathArticle(value[1] as String, (value[2] as String).toInt())
                            else -> Viewer
                        }
                        else -> Viewer
                    }
                },
            )
    }
}

@Composable
private fun MandelbrotApp() {
    val viewModel: ViewerViewModel = viewModel()
    var screen by rememberSaveable(stateSaver = Screen.Saver) {
        mutableStateOf<Screen>(Screen.Viewer)
    }
    val context = androidx.compose.ui.platform.LocalContext.current

    BackHandler(enabled = screen != Screen.Viewer) {
        screen = when (screen) {
            is Screen.Legal -> Screen.About
            is Screen.MathArticle -> Screen.Math
            is Screen.Permissions -> Screen.About
            else -> Screen.Viewer
        }
    }

    when (val current = screen) {
        Screen.Viewer -> ViewerScreen(
            viewModel = viewModel,
            onOpenPlaces = { screen = Screen.Places },
            onOpenAbout = { screen = Screen.About },
            onOpenAnimation = {
                viewModel.beginAnimation()
                screen = Screen.Animation
            },
            onOpenExports = { screen = Screen.Exports },
            onOpenQueue = { screen = Screen.Queue },
            onOpenMath = { screen = Screen.Math },
        )

        Screen.Places -> PlacesScreen(
            viewModel = viewModel,
            onBack = { screen = Screen.Viewer },
        )

        Screen.Animation -> AnimationScreen(
            viewModel = viewModel,
            onBack = { screen = Screen.Viewer },
            onOpenQueue = { screen = Screen.Queue },
        )

        Screen.Queue -> QueueScreen(
            viewModel = viewModel,
            onBack = { screen = Screen.Viewer },
        )

        Screen.Exports -> ExportsScreen(
            viewModel = viewModel,
            onBack = { screen = Screen.Viewer },
        )

        Screen.About -> AboutScreen(
            viewModel = viewModel,
            onBack = { screen = Screen.Viewer },
            onOpenLegal = { asset, titleRes -> screen = Screen.Legal(asset, titleRes) },
            onOpenPermissions = { screen = Screen.Permissions },
        )

        Screen.Permissions -> PermissionsScreen(
            onBack = { screen = Screen.About },
        )

        Screen.Math -> MathScreen(
            onBack = { screen = Screen.Viewer },
            onOpenArticle = { asset, titleRes -> screen = Screen.MathArticle(asset, titleRes) },
        )

        is Screen.MathArticle -> MarkdownDocumentScreen(
            asset = current.asset,
            titleRes = current.titleRes,
            onBack = { screen = Screen.Math },
        )

        is Screen.Legal -> MarkdownDocumentScreen(
            asset = current.asset,
            titleRes = current.titleRes,
            onBack = { screen = Screen.About },
        )
    }
}
