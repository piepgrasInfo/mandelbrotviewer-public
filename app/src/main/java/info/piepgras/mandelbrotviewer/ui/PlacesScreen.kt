package info.piepgras.mandelbrotviewer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Save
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.piepgras.mandelbrotviewer.Bookmark
import info.piepgras.mandelbrotviewer.R
import info.piepgras.mandelbrotviewer.ViewerViewModel
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Palettes
import kotlinx.coroutines.launch

/**
 * Saved locations and the landmarks the app ships with — and where a view is saved
 * from: the disk in this screen's own top bar. The viewer's top bar had it first,
 * but a "save this place" action belongs where places live, and the viewer's bar
 * is full.
 *
 * A bookmark stores the coordinate as a decimal string rather than a number, so the
 * deep ones come back exactly where they were rather than approximately.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlacesScreen(
    viewModel: ViewerViewModel,
    onBack: () -> Unit,
) {
    val saved by viewModel.bookmarks.saved.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var showSave by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.places_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    // Saves the view the viewer is showing, which is still on screen
                    // behind this one: the disk is here because this is the places
                    // screen, but what it saves is where the user was exploring.
                    // Words as well as the symbol: an icon that only means "save" to
                    // whoever has met a disk icon before is a riddle to everyone else.
                    TextButton(onClick = { showSave = true }) {
                        Icon(
                            Icons.Filled.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.action_save_place),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            item { SectionHeader(stringResource(R.string.places_built_in)) }
            items(Bookmark.BUILT_IN, key = { it.id }) { bookmark ->
                PlaceRow(
                    bookmark = bookmark,
                    onOpen = {
                        viewModel.apply(bookmark)
                        onBack()
                    },
                    onDelete = null,
                )
            }

            item { SectionHeader(stringResource(R.string.places_saved)) }
            if (saved.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.places_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            } else {
                items(saved, key = { it.id }) { bookmark ->
                    PlaceRow(
                        bookmark = bookmark,
                        onOpen = {
                            viewModel.apply(bookmark)
                            onBack()
                        },
                        onDelete = {
                            viewModel.bookmarks.remove(bookmark.id)
                            scope.launch {
                                snackbarHost.showSnackbar(
                                    resources.getString(R.string.place_deleted, bookmark.name)
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    if (showSave) {
        SavePlaceDialog(
            suggestedName = state.viewport.formatMagnification(),
            magnification = state.viewport.formatCenter().let { (re, im) ->
                stringResource(R.string.viewer_position, re, im)
            },
            onSave = { name ->
                viewModel.saveBookmark(name)
                showSave = false
                scope.launch { snackbarHost.showSnackbar(resources.getString(R.string.place_saved, name)) }
            },
            onDismiss = { showSave = false },
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Column {
        HorizontalDivider()
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun PlaceRow(
    bookmark: Bookmark,
    onOpen: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PaletteSwatch(bookmark.paletteId)
        Column(modifier = Modifier.weight(1f)) {
            Text(bookmarkLabel(bookmark), style = MaterialTheme.typography.bodyLarge)
            // A saved place carries which fractal it is in, and a Julia set at depth
            // is indistinguishable from the Mandelbrot set at depth by its numbers.
            val julia = bookmark.kind as? FractalKind.Julia
            Text(
                text = if (julia != null) {
                    bookmark.viewport.formatMagnification() + " · " +
                        stringResource(R.string.julia_parameter, julia.format())
                } else {
                    bookmark.viewport.formatMagnification()
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.DeleteOutline,
                    contentDescription = stringResource(R.string.action_delete),
                )
            }
        }
    }
}

@Composable
private fun PaletteSwatch(paletteId: String) {
    val palette = Palettes.byId(paletteId)
    androidx.compose.foundation.Canvas(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
    ) {
        val steps = 24
        val stripe = size.height / steps
        for (i in 0 until steps) {
            drawRect(
                color = Color(palette.colorAt(i.toFloat() / steps)),
                topLeft = androidx.compose.ui.geometry.Offset(0f, i * stripe),
                size = androidx.compose.ui.geometry.Size(size.width, stripe + 1f),
            )
        }
    }
}
