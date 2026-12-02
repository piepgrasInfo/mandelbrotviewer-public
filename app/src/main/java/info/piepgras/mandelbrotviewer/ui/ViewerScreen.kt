package info.piepgras.mandelbrotviewer.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.piepgras.mandelbrotviewer.ExportResolution
import info.piepgras.mandelbrotviewer.ImageExporter
import info.piepgras.mandelbrotviewer.R
import info.piepgras.mandelbrotviewer.ViewerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * The whole app, really: a full-bleed fractal with controls floating over it.
 *
 * The chrome sits on the picture rather than beside it — the picture is the point,
 * and a phone has no room to spare — with a scrim behind each cluster so white
 * filaments underneath cannot swallow an icon, and a way to hide all of it.
 */
@Composable
fun ViewerScreen(
    viewModel: ViewerViewModel,
    onOpenPlaces: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenMath: () -> Unit,
    onOpenAnimation: () -> Unit,
    onOpenExports: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val frame by viewModel.frame.collectAsStateWithLifecycle()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    // The banner shows what is rendering, or failing that the last thing that finished.
    val bannerJob = jobs.firstOrNull { it.isActive } ?: jobs.lastOrNull { it.isFinished }
    // Hidden by the user, kept across the screen switches and activity recreations a
    // long render outlives: the job keeps running in the queue either way. A *new*
    // job is not covered by the hide — only the one it was pressed for.
    var hiddenBannerJobId by rememberSaveable { mutableStateOf<String?>(null) }
    val shownBannerJob = bannerJob?.takeIf { it.id != hiddenBannerJobId }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }

    var showColours by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showJulia by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<File?>(null) }

    val savedMessage = stringResource(R.string.export_saved)
    val failedMessage = stringResource(R.string.export_failed)
    val noAppMessage = stringResource(R.string.export_no_app)
    val maxZoomMessage = stringResource(R.string.viewer_max_zoom)
    val queuedMessage = stringResource(R.string.queue_added)
    val showLabel = stringResource(R.string.queue_show)

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ImageExporter.MIME_TYPE)
    ) { uri ->
        val file = pendingExport
        pendingExport = null
        if (uri != null && file != null) {
            scope.launch {
                val message = runCatching { viewModel.copyExport(file, uri) }
                    .fold(onSuccess = { savedMessage }, onFailure = { failedMessage })
                snackbarHost.showSnackbar(message)
            }
        }
    }

    // A shallow frame lands in a few milliseconds, so showing the bar every time would
    // just make the top of the screen flicker on every pan. Only frames slow enough to
    // be worth waiting for announce themselves.
    var showProgress by remember { mutableStateOf(false) }
    LaunchedEffect(state.rendering) {
        showProgress = false
        if (state.rendering) {
            delay(PROGRESS_DELAY_MS)
            showProgress = true
        }
    }

    // Warn once when the zoom floor is actually reached, rather than silently ignoring
    // the pinch and leaving the user to wonder what broke.
    LaunchedEffect(state.atMaxZoom) {
        if (state.atMaxZoom) snackbarHost.showSnackbar(maxZoomMessage)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        FractalCanvas(
            frame = frame,
            viewport = state.viewport,
            background = Color(state.palette.interiorColor),
            onSizeChanged = viewModel::onSurfaceSize,
            onInteractionStart = viewModel::onInteractionStart,
            onTransform = { pan, zoom, centroid ->
                viewModel.transform(pan.x, pan.y, zoom, centroid.x, centroid.y)
            },
            onInteractionEnd = viewModel::onInteractionEnd,
            onDoubleTap = { position -> viewModel.zoomAt(DOUBLE_TAP_ZOOM, position.x, position.y) },
            modifier = Modifier.fillMaxSize(),
        )

        val insets = WindowInsets.safeDrawing.asPaddingValues()

        AnimatedVisibility(visible = state.chromeVisible, enter = fadeIn(), exit = fadeOut()) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.align(Alignment.TopCenter)) {
                    TopBar(
                        modifier = Modifier,
                        insets = insets,
                        onColours = { showColours = true },
                        onJulia = { showJulia = true },
                        onPlaces = onOpenPlaces,
                        onExport = { showExport = true },
                        onAnimation = onOpenAnimation,
                        onExports = onOpenExports,
                    onQueue = onOpenQueue,
                        onAbout = onOpenAbout,
                        onMath = onOpenMath,
                        onHide = { viewModel.setChromeVisible(false) },
                    )
                    ExportBanner(
                        job = shownBannerJob,
                        waiting = jobs.count { it.isPending },
                        onOpen = onOpenQueue,
                        onPause = { bannerJob?.let { viewModel.pauseJob(it.id) } },
                        onResume = { bannerJob?.let { viewModel.startJob(it.id) } },
                        onCancel = { bannerJob?.let { viewModel.cancelJob(it.id) } },
                        onDismiss = viewModel::clearFinishedJobs,
                        onHide = { bannerJob?.let { hiddenBannerJobId = it.id } },
                    )
                }
                // Hidden by its own close button; the About screen is where it comes
                // back, which is why the setting persists in ViewerPrefs.
                if (state.statusPanelVisible) {
                    StatusPanel(
                        state = state,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 12.dp, bottom = 12.dp)
                            .padding(insets),
                        onOpenDetails = { showDetails = true },
                        onHide = { viewModel.setStatusPanelVisible(false) },
                    )
                }
            }
        }

        if (!state.chromeVisible) {
            IconButton(
                onClick = { viewModel.setChromeVisible(true) },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(insets)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(scrim()),
            ) {
                Icon(
                    Icons.Filled.Visibility,
                    contentDescription = stringResource(R.string.action_show_controls),
                    tint = Color.White,
                )
            }
        }

        if (showProgress) {
            RenderProgress(
                orbitProgress = state.orbitProgress,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(insets),
            )
        }

        SnackbarHost(
            hostState = snackbarHost,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(insets),
        )
    }

    if (showColours) {
        ColourSheet(
            state = state,
            onPalette = viewModel::setPalette,
            onColourCycle = viewModel::setColorCycle,
            onColourOffset = viewModel::setColorOffset,
            onAppearanceSettled = viewModel::commitAppearance,
            onDetail = viewModel::setDetail,
            onDismiss = { showColours = false },
        )
    }

    if (showJulia) {
        JuliaSheet(
            state = state,
            onShowJulia = viewModel::showJulia,
            onShowMandelbrot = viewModel::showMandelbrot,
            onDismiss = { showJulia = false },
        )
    }

    if (showDetails) {
        ViewDetailsSheet(
            state = state,
            onDismiss = { showDetails = false },
        )
    }

    if (showExport) {
        ExportDialog(
            dimensionsFor = viewModel::exportDimensions,
            maxPixels = viewModel.maxImagePixels(),
            onQueue = { size, customWidth, customHeight ->
                viewModel.enqueueImage(size, customWidth, customHeight)
                showExport = false
                scope.launch {
                    val result = snackbarHost.showSnackbar(queuedMessage, actionLabel = showLabel)
                    if (result == SnackbarResult.ActionPerformed) onOpenQueue()
                }
            },
            onDismiss = { showExport = false },
        )
    }
}

@Composable
private fun TopBar(
    modifier: Modifier,
    insets: androidx.compose.foundation.layout.PaddingValues,
    onColours: () -> Unit,
    onJulia: () -> Unit,
    onPlaces: () -> Unit,
    onExport: () -> Unit,
    onAnimation: () -> Unit,
    onExports: () -> Unit,
    onQueue: () -> Unit,
    onAbout: () -> Unit,
    onMath: () -> Unit,
    onHide: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent))
            )
            .padding(insets)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarIcon(Icons.Filled.Palette, R.string.action_palette, onColours)
        BarIcon(Icons.Filled.BlurOn, R.string.action_julia, onJulia)
        BarIcon(Icons.Filled.BookmarkBorder, R.string.action_bookmarks, onPlaces)
        Box {
            BarIcon(Icons.Filled.MoreVert, R.string.action_more) { menuOpen = true }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuItem(Icons.Filled.Share, R.string.action_export) {
                    menuOpen = false
                    onExport()
                }
                MenuItem(Icons.Filled.Movie, R.string.action_animation) {
                    menuOpen = false
                    onAnimation()
                }
                MenuItem(Icons.Filled.FormatListNumbered, R.string.queue_title) {
                    menuOpen = false
                    onQueue()
                }
                MenuItem(Icons.Filled.PhotoLibrary, R.string.exports_title) {
                    menuOpen = false
                    onExports()
                }
                MenuItem(Icons.Filled.Functions, R.string.action_math) {
                    menuOpen = false
                    onMath()
                }
                MenuItem(Icons.Filled.Info, R.string.action_about) {
                    menuOpen = false
                    onAbout()
                }
            }
        }
        BarIcon(Icons.Filled.VisibilityOff, R.string.action_hide_controls, onHide)
    }
}

@Composable
private fun BarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: Int,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = stringResource(contentDescription), tint = Color.White)
    }
}

@Composable
private fun MenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    labelRes: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
    )
}

/**
 * Magnification, cost and coordinates. Worth the corner it occupies: at depth the
 * numbers are the only way to tell a slow frame from a stuck one, and the digit count
 * is the app quietly showing what it is doing.
 *
 * The box is a fixed size, independent of its contents: every text reserves its
 * slot (details two lines, the Julia line one, the position two), so nothing wiggles
 * when a render time appears or the fractal switches — a corner box that grows and
 * shrinks with every update draws the eye to itself, not the picture.
 *
 * The panel is tappable and opens the details sheet; its close button hides it
 * until the About screen's switch brings it back. Deep coordinates do not fit
 * a corner box, so the rule is whole-or-nothing: a coordinate that would wrap beyond
 * its two lines is not shown at all — an ellipsis-truncated number is worse than
 * none, because it looks like a number — and the tap hint appears instead.
 */
@Composable
private fun StatusPanel(
    state: info.piepgras.mandelbrotviewer.ViewerUiState,
    modifier: Modifier,
    onOpenDetails: () -> Unit,
    onHide: () -> Unit,
) {
    val (re, im) = remember(state.viewport) { state.viewport.formatCenter() }
    val position = stringResource(R.string.viewer_position, re, im)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val positionStyle = MaterialTheme.typography.labelSmall
    // Measured against the text area of the panel (240 dp box, 10 dp padding each
    // side). Two lines is one per coordinate; more than that and the numbers are
    // too deep for the corner.
    val positionFits = remember(position, density, positionStyle) {
        measurer.measure(
            text = position,
            style = positionStyle,
            constraints = Constraints(maxWidth = with(density) { PANEL_TEXT_WIDTH.roundToPx() }),
        ).lineCount <= 2
    }
    Column(
        modifier = modifier
            .width(PANEL_WIDTH)
            .clip(RoundedCornerShape(10.dp))
            .background(scrim())
            .clickable(onClick = onOpenDetails)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.viewport.formatMagnification(),
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                minLines = 1,
                modifier = Modifier.weight(1f),
            )
            // The one affordance that removes the whole box. A 24 dp target on
            // purpose: the box is a corner overlay, and a 48 dp button would
            // dominate the line it shares with the magnification.
            IconButton(
                onClick = onHide,
                modifier = Modifier.size(24.dp),
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.hide_info_box),
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        val details = buildList {
            add(pluralStringResource(R.plurals.viewer_iterations, state.maxIter, state.maxIter))
            if (state.usedPerturbation) {
                add(stringResource(R.string.viewer_deep_mode))
                add(
                    pluralStringResource(
                        R.plurals.viewer_digits,
                        state.viewport.decimalDigits,
                        state.viewport.decimalDigits,
                    )
                )
            }
            state.lastRenderMillis?.let { add(stringResource(R.string.viewer_render_time, it)) }
        }
        Text(
            text = details.joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
            minLines = 2,
        )
        // Which fractal is on screen is not otherwise obvious once you have zoomed in:
        // a Julia set at depth looks like the Mandelbrot set at depth. The line is
        // reserved even in the Mandelbrot set — the slot is part of the fixed size.
        state.julia?.let { julia ->
            Text(
                text = stringResource(R.string.julia_parameter, julia.format()),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
                minLines = 1,
            )
        } ?: Text(
            text = "",
            style = MaterialTheme.typography.labelSmall,
            minLines = 1,
        )
        Text(
            text = if (positionFits) position else stringResource(R.string.status_more_info),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = if (positionFits) 0.6f else 0.8f),
            // Both halves of the slot are reserved: the hint is one line, a fitting
            // coordinate is two, and the box height must not know the difference.
            minLines = 2,
        )
    }
}

@Composable
private fun RenderProgress(orbitProgress: Float?, modifier: Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (orbitProgress != null) {
            // The reference orbit is the one part of a deep frame with a known length,
            // so it gets a real progress bar; the pixels afterwards get a moving one.
            LinearProgressIndicator(progress = { orbitProgress }, modifier = Modifier.fillMaxWidth())
            Text(
                text = stringResource(R.string.viewer_computing_orbit),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(6.dp))
                    .background(scrim())
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

// Deep views are mostly bright cream and orange, and at 0.55 the coordinate readout
// disappeared into them. Dark enough to read against the brightest thing the palette
// can produce, still translucent enough to see the picture through.
private fun scrim() = Color.Black.copy(alpha = 0.72f)

// The status panel's outer box, and the text area inside it — the coordinate-fits
// measurement is done against the second and must move with the first.
private val PANEL_WIDTH = 240.dp
private val PANEL_TEXT_WIDTH = 220.dp

private const val PROGRESS_DELAY_MS = 350L

/** Enough to feel like a step, small enough to keep your bearings. */
private const val DOUBLE_TAP_ZOOM = 2.5
