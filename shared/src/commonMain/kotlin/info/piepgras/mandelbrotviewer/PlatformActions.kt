package info.piepgras.mandelbrotviewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/** The installed app's version, as the About screen shows it. */
data class AppVersion(val name: String, val code: Long)

/**
 * What a screen asks of the platform about a finished file: hand it on, open it. Provided
 * by each app's entry point through [LocalPlatformActions] - intents on Android, the share
 * sheet and Quick Look on iOS.
 */
interface PlatformActions {
    val appVersion: AppVersion

    /** Offers the file to the system share sheet. False if nothing could take it. */
    fun share(path: String, mimeType: String): Boolean

    /** Opens the file in a viewer or player. False if nothing could open it. */
    fun view(path: String, mimeType: String): Boolean
}

val LocalPlatformActions = staticCompositionLocalOf<PlatformActions> { error("PlatformActions not provided") }

/**
 * Saving one file to a place the user picks. Call the returned function with the file and
 * a suggested name; [onResult] then gets true (saved), false (failed) or null (cancelled).
 */
@Composable
expect fun rememberSaveFileLauncher(mimeType: String, onResult: (Boolean?) -> Unit): (path: String, suggestedName: String) -> Unit

/**
 * Saving every export into a folder the user picks. [onResult] gets the number saved, a
 * failure, or null if the user cancelled.
 */
@Composable
expect fun rememberSaveAllLauncher(onResult: (Result<Int>?) -> Unit): (entries: List<ExportEntry>) -> Unit

/**
 * Before a video export starts: asks for whatever lets its progress show while the user is
 * elsewhere (the notification permission on Android 13 and later), then runs [then]
 * whatever the answer - the export does not depend on it.
 */
@Composable
expect fun rememberBeforeVideoExport(then: () -> Unit): () -> Unit

/** A small picture of an export: a subsampled image, or a video's first frame. Null if none. */
expect suspend fun loadExportThumbnail(entry: ExportEntry, sizePx: Int): ImageBitmap?

/** A date and time as the device's locale writes them, medium date and short time. */
expect fun formatDateTime(millis: Long): String
