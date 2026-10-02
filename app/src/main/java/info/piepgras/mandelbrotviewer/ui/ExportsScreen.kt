package info.piepgras.mandelbrotviewer.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.piepgras.mandelbrotviewer.ExportEntries
import info.piepgras.mandelbrotviewer.ExportEntry
import info.piepgras.mandelbrotviewer.R
import info.piepgras.mandelbrotviewer.ViewerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Everything the app has exported, and the ways out of it.
 *
 * This screen exists because the export directory is private to the app and has no
 * name a person could type: without it, a rendered video was written somewhere the
 * user could not see, could not find, and — before this — was silently deleted once
 * four newer ones arrived. Nothing is removed automatically now, which makes the
 * total size the user's business, so the screen states it.
 *
 * "Save" is the system file picker, so an export can go anywhere the picker reaches:
 * internal storage, an SD card, Drive, a USB stick. "Save all" asks for a folder
 * once and writes the lot into it, because answering a name-and-place dialog twenty
 * times is not a feature.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportsScreen(
    viewModel: ViewerViewModel,
    onBack: () -> Unit,
) {
    val exports by viewModel.exports.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }

    var pendingSave by remember { mutableStateOf<ExportEntry?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    val savedMessage = stringResource(R.string.export_saved)
    val failedMessage = stringResource(R.string.export_failed)
    val noAppMessage = stringResource(R.string.export_no_app)

    // Re-read on arrival: files outlive the process, and another screen may have
    // added one since this list was last built.
    LaunchedEffect(Unit) { viewModel.refreshExports() }

    val saveOneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val entry = pendingSave
        pendingSave = null
        if (uri != null && entry != null) {
            scope.launch {
                val message = runCatching { viewModel.copyExport(entry.file, uri) }
                    .fold(onSuccess = { savedMessage }, onFailure = { failedMessage })
                snackbarHost.showSnackbar(message)
            }
        }
    }

    val saveAllLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree ->
        if (tree != null) {
            scope.launch {
                val message = runCatching { viewModel.saveExportsInto(tree, exports) }.fold(
                    onSuccess = { count ->
                        resources.getQuantityString(R.plurals.exports_saved_count, count, count)
                    },
                    onFailure = { failedMessage },
                )
                snackbarHost.showSnackbar(message)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.exports_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (exports.isNotEmpty()) {
                        IconButton(onClick = { saveAllLauncher.launch(null) }) {
                            Icon(
                                Icons.Filled.DriveFileMove,
                                contentDescription = stringResource(R.string.exports_save_all),
                            )
                        }
                        IconButton(onClick = { confirmDeleteAll = true }) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = stringResource(R.string.exports_delete_all),
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        if (exports.isEmpty()) {
            EmptyState(
                directory = viewModel.exportsDirectory(),
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            return@Scaffold
        }

        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            item {
                Summary(
                    count = exports.size,
                    bytes = ExportEntries.totalBytes(exports),
                    directory = viewModel.exportsDirectory(),
                )
            }
            items(exports, key = { it.file.absolutePath }) { entry ->
                ExportRow(
                    entry = entry,
                    onOpen = {
                        try {
                            context.startActivity(viewModel.viewIntent(entry.file, entry.mimeType))
                        } catch (e: ActivityNotFoundException) {
                            scope.launch { snackbarHost.showSnackbar(noAppMessage) }
                        }
                    },
                    onShare = {
                        try {
                            context.startActivity(
                                Intent.createChooser(
                                    viewModel.shareIntent(entry.file, entry.mimeType), null,
                                )
                            )
                        } catch (e: ActivityNotFoundException) {
                            scope.launch { snackbarHost.showSnackbar(noAppMessage) }
                        }
                    },
                    onSave = {
                        pendingSave = entry
                        saveOneLauncher.launch(entry.name)
                    },
                    onDelete = { viewModel.deleteExport(entry) },
                )
                HorizontalDivider()
            }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(stringResource(R.string.exports_delete_all)) },
            text = {
                Text(
                    pluralStringResource(
                        R.plurals.exports_delete_all_confirm, exports.size, exports.size,
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAllExports()
                    confirmDeleteAll = false
                }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun Summary(count: Int, bytes: Long, directory: String) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = pluralStringResource(R.plurals.exports_count, count, count) +
                " · " + ExportEntries.formatSize(bytes),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(R.string.exports_location, directory),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.exports_kept_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun EmptyState(directory: String, modifier: Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.exports_empty),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(R.string.exports_location, directory),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun ExportRow(
    entry: ExportEntry,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumbnail(entry = entry, modifier = Modifier.size(64.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = ExportEntries.formatSize(entry.sizeBytes) + " · " + formatDate(entry.modifiedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RowAction(
                icon = if (entry.isVideo) Icons.Filled.PlayArrow else Icons.Filled.Image,
                labelRes = if (entry.isVideo) R.string.action_play else R.string.exports_open,
                onClick = onOpen,
            )
            RowAction(Icons.Filled.Share, R.string.action_share, onShare)
            RowAction(Icons.Filled.Save, R.string.action_save, onSave)
            RowAction(Icons.Filled.DeleteOutline, R.string.action_delete, onDelete)
        }
    }
}

@Composable
private fun RowAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    labelRes: Int,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

/**
 * A small picture of the export itself.
 *
 * A list of identical file icons would not let anyone tell two deep zooms apart,
 * which is the whole reason for looking at this screen. Images are decoded
 * subsampled rather than in full — a 4K PNG is a hundred megabytes of bitmap — and a
 * video gives up its first frame.
 */
@Composable
private fun Thumbnail(entry: ExportEntry, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, entry.file.absolutePath, entry.modifiedAt) {
        value = withContext(Dispatchers.IO) { loadThumbnail(entry) }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val ready = image
        if (ready != null) {
            Image(
                bitmap = ready,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        }
    }
}

private fun loadThumbnail(entry: ExportEntry): ImageBitmap? = runCatching {
    if (entry.isVideo) firstFrame(entry.file) else decodeSubsampled(entry.file)?.asImageBitmap()
}.getOrNull()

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
private fun decodeSubsampled(file: File): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= THUMBNAIL_PX) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, options)
}

private fun formatDate(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

private const val THUMBNAIL_PX = 192
