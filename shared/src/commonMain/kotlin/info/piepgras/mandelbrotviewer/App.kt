package info.piepgras.mandelbrotviewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.backhandler.BackHandler
import androidx.lifecycle.viewmodel.compose.viewModel
import info.piepgras.mandelbrotviewer.resources.*
import info.piepgras.mandelbrotviewer.ui.AboutScreen
import info.piepgras.mandelbrotviewer.ui.AnimationScreen
import info.piepgras.mandelbrotviewer.ui.ExportsScreen
import info.piepgras.mandelbrotviewer.ui.MarkdownDocumentScreen
import info.piepgras.mandelbrotviewer.ui.MathScreen
import info.piepgras.mandelbrotviewer.ui.PermissionsScreen
import info.piepgras.mandelbrotviewer.ui.PlacesScreen
import info.piepgras.mandelbrotviewer.ui.QueueScreen
import info.piepgras.mandelbrotviewer.ui.ViewerScreen
import org.jetbrains.compose.resources.StringResource

/*
 * The whole app, as both shells show it: MainActivity on Android, MainViewController on iOS.
 * A handful of screens and a back stack one level deep, so screen switching is a sealed
 * interface, a `when` and a BackHandler rather than a navigation library - see CLAUDE.md.
 */

private sealed interface Screen {
    data object Viewer : Screen
    data object Places : Screen
    data object Animation : Screen
    data object Exports : Screen
    data object Queue : Screen
    data object About : Screen
    data object Math : Screen
    data object Permissions : Screen
    data class Legal(val asset: String, val titleRes: StringResource) : Screen
    data class MathArticle(val asset: String, val titleRes: StringResource) : Screen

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
                        is Legal -> listOf("legal", screen.asset, screen.titleRes.key)
                        is MathArticle -> listOf("article", screen.asset, screen.titleRes.key)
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
                            "legal" -> documentTitle(value[2] as String)?.let { Legal(value[1] as String, it) } ?: About
                            "article" -> documentTitle(value[2] as String)?.let { MathArticle(value[1] as String, it) } ?: Math
                            else -> Viewer
                        }
                        else -> Viewer
                    }
                },
            )
    }
}

/**
 * The titles a document screen can carry, by resource key: what the Saver above writes down
 * instead of the resource itself, which is not a value a Bundle can hold.
 */
private val DOCUMENT_TITLES: Map<String, StringResource> = listOf(
    Res.string.legal_privacy,
    Res.string.legal_terms,
    Res.string.legal_permissions,
    Res.string.legal_license,
    Res.string.math_brief_title,
    Res.string.math_detail_title,
).associateBy { it.key }

private fun documentTitle(key: String): StringResource? = DOCUMENT_TITLES[key]

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun App(platform: AppPlatform) {
    val viewModel: ViewerViewModel = viewModel { ViewerViewModel(platform) }
    var screen by rememberSaveable(stateSaver = Screen.Saver) {
        mutableStateOf<Screen>(Screen.Viewer)
    }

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
