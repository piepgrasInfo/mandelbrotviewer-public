package info.piepgras.mandelbrotviewer

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** [PlatformActions] through the intents and the FileProvider the app always used (ExportStore). */
class AndroidPlatformActions(private val context: Context) : PlatformActions {

    private val store = ExportStore(context)

    override val appVersion: AppVersion = appVersion(context)

    override fun share(path: String, mimeType: String): Boolean = try {
        context.startActivity(
            Intent.createChooser(store.shareIntent(File(path), mimeType), null)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    override fun view(path: String, mimeType: String): Boolean = try {
        context.startActivity(store.viewIntent(File(path), mimeType).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

@Composable
actual fun rememberSaveFileLauncher(mimeType: String, onResult: (Boolean?) -> Unit): (path: String, suggestedName: String) -> Unit {
    val context = LocalContext.current
    val store = remember(context) { ExportStore(context) }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri ->
        val path = pending
        pending = null
        if (uri == null || path == null) {
            onResult(null)
        } else {
            scope.launch { onResult(runCatching { store.copyTo(File(path), uri) }.isSuccess) }
        }
    }
    return { path, suggestedName ->
        pending = path
        launcher.launch(suggestedName)
    }
}

@Composable
actual fun rememberSaveAllLauncher(onResult: (Result<Int>?) -> Unit): (entries: List<ExportEntry>) -> Unit {
    val context = LocalContext.current
    val store = remember(context) { ExportStore(context) }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<List<ExportEntry>>(emptyList()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val entries = pending
        pending = emptyList()
        if (tree == null) onResult(null) else scope.launch { onResult(runCatching { store.saveInto(tree, entries) }) }
    }
    return { entries ->
        pending = entries
        launcher.launch(null)
    }
}

@Composable
actual fun rememberBeforeVideoExport(then: () -> Unit): () -> Unit {
    val context = LocalContext.current
    // Android 13 and later show a foreground service's notification only with this
    // permission. The export goes ahead whatever the answer - the service keeps the
    // process alive with or without a visible notification - so the answer is not read.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { then() }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            then()
        }
    }
}

actual suspend fun loadExportThumbnail(entry: ExportEntry, sizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        if (entry.isVideo) firstFrame(entry.file) else decodeSubsampled(entry.file, sizePx)?.asImageBitmap()
    }.getOrNull()
}

/**
 * The opening frame of a video.
 *
 * `release()` in a `finally` rather than `use`: MediaMetadataRetriever only became
 * `AutoCloseable` in API 29, and this app runs from 26, where `use` is a crash
 * rather than a compile error.
 */
private fun firstFrame(file: File): ImageBitmap? {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(file.absolutePath)
        return retriever.getFrameAtTime(0)?.asImageBitmap()
    } finally {
        retriever.release()
    }
}

/**
 * Decodes just enough of a PNG to fill a thumbnail. The bounds pass reads the header
 * only; without it a 4K export would be decoded at full size to be drawn at 64dp.
 */
private fun decodeSubsampled(file: File, sizePx: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= sizePx) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, options)
}

actual fun formatDateTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))
