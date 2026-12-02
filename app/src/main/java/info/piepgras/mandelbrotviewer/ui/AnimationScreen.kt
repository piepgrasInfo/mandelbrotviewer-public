package info.piepgras.mandelbrotviewer.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.piepgras.mandelbrotviewer.AnimationPlan
import info.piepgras.mandelbrotviewer.Bookmark
import info.piepgras.mandelbrotviewer.ExportJob
import info.piepgras.mandelbrotviewer.JobSpec
import info.piepgras.mandelbrotviewer.JobState
import info.piepgras.mandelbrotviewer.R
import info.piepgras.mandelbrotviewer.VideoExporter
import info.piepgras.mandelbrotviewer.VideoProgress
import info.piepgras.mandelbrotviewer.accuracyLabel
import info.piepgras.mandelbrotviewer.predictedLabel
import info.piepgras.mandelbrotviewer.ExportForecast
import info.piepgras.mandelbrotviewer.ExportResolution
import info.piepgras.mandelbrotviewer.VideoCodec
import info.piepgras.mandelbrotviewer.ViewerUiState
import info.piepgras.mandelbrotviewer.ViewerViewModel
import info.piepgras.mandelbrotviewer.fractal.Viewport
import info.piepgras.mandelbrotviewer.fractal.ZoomEasing
import info.piepgras.mandelbrotviewer.videoProgressLabel
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/**
 * Building a zoom: two views, and how long to take getting from one to the other.
 *
 * The app fills both ends in with the obvious answer — from the whole set to wherever
 * the user has got to — because that is the animation almost everyone wants, and it
 * means the screen is already a working plan when it opens rather than a form.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimationScreen(
    viewModel: ViewerViewModel,
    onBack: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val plan by viewModel.animation.collectAsStateWithLifecycle()
    val benchmarked by viewModel.benchmarked.collectAsStateWithLifecycle()
    val benchmarkProgress by viewModel.benchmarkProgress.collectAsStateWithLifecycle()
    val saved by viewModel.bookmarks.saved.collectAsStateWithLifecycle()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    // The zoom this screen is about: the one being rendered, or failing that the last
    // one that finished, so coming back to the screen still finds its result.
    val videoJob: ExportJob? = jobs.firstOrNull { it.isActive && it.spec is JobSpec.Video }
        ?: jobs.lastOrNull { it.spec is JobSpec.Video && it.isFinished }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }

    var pendingSave by remember { mutableStateOf<File?>(null) }
    var picking by remember { mutableStateOf<Boolean?>(null) }

    val savedMessage = stringResource(R.string.animation_saved)
    val queuedMessage = stringResource(R.string.queue_added)
    val showLabel = stringResource(R.string.queue_show)
    val failedMessage = stringResource(R.string.animation_failed)
    val noAppMessage = stringResource(R.string.animation_no_app)
    val exportFailedMessage = stringResource(R.string.export_failed)

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(VideoExporter.MIME_TYPE)
    ) { uri ->
        val file = pendingSave
        pendingSave = null
        if (uri != null && file != null) {
            scope.launch {
                val message = runCatching { viewModel.copyExport(file, uri) }
                    .fold(onSuccess = { savedMessage }, onFailure = { exportFailedMessage })
                snackbarHost.showSnackbar(message)
            }
        }
    }

    // Android 13 and later show a foreground service's notification only with this
    // permission. The export goes ahead whatever the answer - the service keeps the
    // process alive with or without a visible notification - so the answer is not read.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { enqueue(viewModel, scope, snackbarHost, queuedMessage, showLabel, onOpenQueue) }
    val startExport = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enqueue(viewModel, scope, snackbarHost, queuedMessage, showLabel, onOpenQueue)
        }
    }

    LaunchedEffect(videoJob?.id, videoJob?.state) {
        if (videoJob?.state == JobState.FAILED) {
            // Removed first: the snackbar suspends until it is gone, and a failure
            // left standing would be announced again on every return to the screen.
            viewModel.removeJob(videoJob.id)
            snackbarHost.showSnackbar(videoJob.failure ?: failedMessage)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.animation_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EndCard(
                title = stringResource(R.string.animation_start),
                viewport = plan.start,
                state = state,
                plan = plan,
                onCurrent = { viewModel.setAnimationStart(state.viewport) },
                onWhole = { viewModel.setAnimationStart(plan.kind.home) },
                onPlace = { picking = true },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                TextButton(onClick = viewModel::reverseAnimation) {
                    Icon(Icons.Filled.SwapVert, contentDescription = null)
                    Text(
                        text = stringResource(R.string.animation_reverse),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }

            EndCard(
                title = stringResource(R.string.animation_end),
                viewport = plan.end,
                state = state,
                plan = plan,
                onCurrent = { viewModel.setAnimationEnd(state.viewport) },
                onWhole = { viewModel.setAnimationEnd(plan.kind.home) },
                onPlace = { picking = false },
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            Settings(
                plan = plan,
                dimensionsFor = viewModel::videoDimensions,
                codecAvailable = viewModel::codecAvailable,
                onDuration = viewModel::setAnimationDuration,
                onFrameRate = viewModel::setAnimationFrameRate,
                onSize = viewModel::setAnimationSize,
                onCodec = viewModel::setAnimationCodec,
                onEasing = viewModel::setAnimationEasing,
            )

            // Walks the whole zoom path, so it is remembered rather than rebuilt on
            // every tick of the progress bar below it. The benchmark flag is a key
            // because the estimate is the one thing on this screen a benchmark
            // changes from the outside.
            val forecast = remember(plan, state.detail, benchmarked) { viewModel.forecast(plan) }
            Summary(
                plan = plan,
                dimensionsFor = viewModel::videoDimensions,
                forecast = forecast,
                benchmarked = benchmarked,
                benchmarkProgress = benchmarkProgress,
                onBenchmark = viewModel::runBenchmark,
            )

            if (plan.isDegenerate) {
                Text(
                    text = stringResource(R.string.animation_same_ends),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // Read once per plan: it is a codec-list query, not something to repeat on
            // every recomposition of a screen with a live progress bar on it.
            val codecUsable = remember(plan.size, plan.customWidth, plan.customHeight, plan.codec) {
                viewModel.codecAvailable(plan.codec, plan.size, plan.customWidth, plan.customHeight)
            }
            if (!codecUsable) {
                val (width, height) = viewModel.videoDimensions(plan.size, plan.customWidth, plan.customHeight)
                Text(
                    text = stringResource(R.string.animation_codec_unavailable, plan.codec.label, width, height),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // The progress of the zoom being rendered, if one is, *and* the button -
            // not one or the other. Hiding the button while a job runs would mean the
            // queue could never have more than one thing in it, which is the whole
            // point of having one.
            val current = videoJob
            if (current != null && current.isActive) {
                val progress = current.progress ?: VideoProgress.starting(plan.frameCount)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = context.videoProgressLabel(progress, current.predictedMillis),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row {
                        if (current.state == JobState.RUNNING) {
                            TextButton(onClick = { viewModel.pauseJob(current.id) }) {
                                Text(stringResource(R.string.queue_pause))
                            }
                        } else {
                            TextButton(onClick = { viewModel.startJob(current.id) }) {
                                Text(stringResource(R.string.queue_resume))
                            }
                        }
                        TextButton(onClick = { viewModel.cancelJob(current.id) }) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            }

            Button(
                onClick = startExport,
                enabled = !plan.isDegenerate && codecUsable,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Movie, contentDescription = null)
                Text(
                    text = stringResource(R.string.export_add_to_queue),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            val finished = videoJob?.takeIf { it.state == JobState.DONE }
            finished?.accuracy?.let { accuracy ->
                Text(
                    text = context.accuracyLabel(accuracy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val ready = finished?.resultPath?.let { java.io.File(it) }
            if (ready != null) {
                ResultActions(
                    onPlay = {
                        try {
                            context.startActivity(
                                viewModel.viewIntent(ready, VideoExporter.MIME_TYPE)
                            )
                        } catch (e: ActivityNotFoundException) {
                            scope.launch { snackbarHost.showSnackbar(noAppMessage) }
                        }
                    },
                    onShare = {
                        try {
                            context.startActivity(
                                android.content.Intent.createChooser(
                                    viewModel.shareIntent(ready, VideoExporter.MIME_TYPE),
                                    null,
                                )
                            )
                        } catch (e: ActivityNotFoundException) {
                            scope.launch { snackbarHost.showSnackbar(noAppMessage) }
                        }
                    },
                    onSave = {
                        pendingSave = ready
                        saveLauncher.launch(viewModel.suggestedFileName(VideoExporter.EXTENSION))
                    },
                )
            }

            // Diagnostic: the device's own account of its encoders, for when a size is
            // greyed out. Read once per surface size; it is a codec-list query.
            val encoders = remember(plan.size) { viewModel.encoderReport() }
            EncoderList(encoders)
        }
    }

    val pickingStart = picking
    if (pickingStart != null) {
        PlacePicker(
            places = remember(saved, plan.kind) {
                (Bookmark.BUILT_IN + saved).filter { it.kind == plan.kind }
            },
            onPick = { bookmark ->
                if (pickingStart) {
                    viewModel.setAnimationStart(bookmark.viewport)
                } else {
                    viewModel.setAnimationEnd(bookmark.viewport)
                }
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun EndCard(
    title: String,
    viewport: Viewport,
    state: ViewerUiState,
    plan: AnimationPlan,
    onCurrent: () -> Unit,
    onWhole: () -> Unit,
    onPlace: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(state.palette.interiorColor))
            ) {
                FractalThumbnail(
                    kind = plan.kind,
                    viewport = viewport,
                    palette = state.palette,
                    colorCycle = state.colorCycle,
                    colorOffset = state.colorOffset,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                Text(
                    text = viewport.formatMagnification(),
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = onCurrent, contentPadding = tight()) {
                        Text(stringResource(R.string.animation_use_current))
                    }
                    TextButton(onClick = onWhole, contentPadding = tight()) {
                        Text(stringResource(R.string.animation_use_whole))
                    }
                }
                TextButton(onClick = onPlace, contentPadding = tight()) {
                    Text(stringResource(R.string.animation_pick_place))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Settings(
    plan: AnimationPlan,
    dimensionsFor: (ExportResolution, Int, Int) -> Pair<Int, Int>,
    codecAvailable: (VideoCodec, ExportResolution, Int, Int) -> Boolean,
    onDuration: (Int) -> Unit,
    onFrameRate: (Int) -> Unit,
    onSize: (ExportResolution, Int, Int) -> Unit,
    onCodec: (VideoCodec) -> Unit,
    onEasing: (ZoomEasing) -> Unit,
) {
    var editingDuration by remember { mutableStateOf(false) }
    var editingFps by remember { mutableStateOf(false) }
    var editingSize by remember { mutableStateOf(false) }

    if (editingDuration) {
        NumberDialog(
            title = stringResource(R.string.animation_custom_duration_title),
            initialValue = plan.durationSeconds,
            min = AnimationPlan.MIN_DURATION,
            max = AnimationPlan.MAX_DURATION,
            invalid = stringResource(R.string.animation_custom_invalid_duration),
            onConfirm = onDuration,
            onDismiss = { editingDuration = false },
        )
    }
    if (editingFps) {
        NumberDialog(
            title = stringResource(R.string.animation_custom_fps_title),
            initialValue = plan.fps,
            min = AnimationPlan.MIN_FPS,
            max = AnimationPlan.MAX_FPS,
            invalid = stringResource(R.string.animation_custom_invalid_fps),
            onConfirm = onFrameRate,
            onDismiss = { editingFps = false },
        )
    }
    if (editingSize) {
        CustomSizeDialog(
            initialWidth = plan.customWidth,
            initialHeight = plan.customHeight,
            onConfirm = { width, height ->
                onSize(ExportResolution.CUSTOM, width, height)
                editingSize = false
            },
            onDismiss = { editingSize = false },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.animation_duration), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (seconds in AnimationPlan.DURATIONS) {
                FilterChip(
                    selected = plan.durationSeconds == seconds,
                    onClick = { onDuration(seconds) },
                    label = { Text(stringResource(R.string.animation_duration_value, seconds)) },
                )
            }
            // The custom chip wears the chosen number once a number has been chosen,
            // because "Custom…" is a mystery and "45 s" is the plan.
            FilterChip(
                selected = plan.durationSeconds !in AnimationPlan.DURATIONS,
                onClick = { editingDuration = true },
                label = {
                    Text(
                        if (plan.durationSeconds in AnimationPlan.DURATIONS) {
                            stringResource(R.string.animation_custom_duration)
                        } else {
                            stringResource(R.string.animation_duration_value, plan.durationSeconds)
                        }
                    )
                },
            )
        }

        Text(
            text = stringResource(R.string.animation_frame_rate),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 8.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (fps in AnimationPlan.FRAME_RATES) {
                FilterChip(
                    selected = plan.fps == fps,
                    onClick = { onFrameRate(fps) },
                    label = { Text(stringResource(R.string.animation_frame_rate_value, fps)) },
                )
            }
            FilterChip(
                selected = plan.fps !in AnimationPlan.FRAME_RATES,
                onClick = { editingFps = true },
                label = {
                    Text(
                        if (plan.fps in AnimationPlan.FRAME_RATES) {
                            stringResource(R.string.animation_custom_fps)
                        } else {
                            stringResource(R.string.animation_frame_rate_value, plan.fps)
                        }
                    )
                },
            )
        }

        Text(
            text = stringResource(R.string.animation_size),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 8.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (size in ExportResolution.entries.filterNot { it.isCustom }) {
                val (width, height) = dimensionsFor(size, 0, 0)
                FilterChip(
                    selected = plan.size == size,
                    onClick = { onSize(size, 0, 0) },
                    label = {
                        Text(
                            if (size.isScreen) {
                                stringResource(R.string.export_size_screen_value, width, height)
                            } else {
                                stringResource(R.string.export_dimensions, width, height)
                            }
                        )
                    },
                )
            }
            FilterChip(
                selected = plan.size.isCustom,
                onClick = { editingSize = true },
                label = {
                    Text(
                        if (plan.size.isCustom) {
                            stringResource(R.string.export_dimensions, plan.customWidth, plan.customHeight)
                        } else {
                            stringResource(R.string.export_size_custom)
                        }
                    )
                },
            )
        }

        Text(
            text = stringResource(R.string.animation_codec),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 8.dp),
        )
        // Availability depends on the size: a phone's encoder may stop at 1080p, and an
        // emulator's software encoders stop well short of 4K. A codec this device cannot
        // do at the chosen size is shown, so the user knows it exists, and disabled.
        val available = remember(plan.size, plan.customWidth, plan.customHeight) {
            VideoCodec.entries.associateWith {
                codecAvailable(it, plan.size, plan.customWidth, plan.customHeight)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (codec in VideoCodec.entries) {
                FilterChip(
                    selected = plan.codec == codec,
                    onClick = { onCodec(codec) },
                    enabled = available[codec] == true,
                    label = { Text(codec.label) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.animation_easing),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = stringResource(R.string.animation_easing_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = plan.easing == ZoomEasing.SMOOTH,
                onCheckedChange = { onEasing(if (it) ZoomEasing.SMOOTH else ZoomEasing.LINEAR) },
            )
        }
    }
}

/**
 * Asks for one number a preset does not offer — a length, a frame rate — inside
 * the bounds the plan allows. The bounds are the same ones [onConfirm]'s receiver
 * will enforce, so the dialog never offers a value the plan would silently clip.
 */
@Composable
private fun NumberDialog(
    title: String,
    initialValue: Int,
    min: Int,
    max: Int,
    invalid: String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initialValue.toString()) }
    var complained by remember { mutableStateOf(false) }
    val entered = value.toIntOrNull()
    val valid = entered != null && entered in min..max

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it.filter(Char::isDigit).take(5)
                        complained = false
                    },
                    isError = complained,
                    singleLine = true,
                )
                if (complained) {
                    Text(
                        text = invalid,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (valid && entered != null) {
                        onConfirm(entered)
                    } else {
                        complained = true
                    }
                }
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun Summary(
    plan: AnimationPlan,
    dimensionsFor: (ExportResolution, Int, Int) -> Pair<Int, Int>,
    forecast: ExportForecast,
    benchmarked: Boolean,
    benchmarkProgress: Float?,
    onBenchmark: () -> Unit,
) {
    val context = LocalContext.current
    val (width, height) = dimensionsFor(plan.size, plan.customWidth, plan.customHeight)
    val frames = plan.frameCount
    // Building the path subtracts two hundred-digit coordinates; not expensive, but
    // not something to redo on every recomposition of a screen with a live progress
    // bar on it either.
    val ratio = remember(plan) { plan.path().magnificationRatio }
    Column(modifier = Modifier.padding(top = 6.dp)) {
        Text(
            text = pluralStringResource(R.plurals.animation_frames, frames, frames) +
                " · " + stringResource(R.string.export_dimensions, width, height) +
                " · " + plan.codec.label,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(R.string.animation_zoom_factor, ratio.formatZoomFactor()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!benchmarked) {
            // No estimate until the benchmark has run: a projection without a
            // measurement behind it is a promise, and this app has been wrong
            // that way before. What stands in its place is the way to get one.
            Text(
                text = stringResource(R.string.benchmark_needed),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (benchmarkProgress != null) {
                Text(
                    text = stringResource(R.string.benchmark_running),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(
                    progress = { benchmarkProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                )
            } else {
                Button(onClick = onBenchmark, modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(R.string.benchmark_run))
                }
            }
        } else {
            Text(
                text = stringResource(
                    R.string.animation_estimate_label,
                    context.predictedLabel(forecast.predictedMillis),
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = stringResource(R.string.animation_cost_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Only where it is true. A warning shown on every export is a warning nobody
        // reads on the one export it was written for.
        if (forecast.usesPerturbation) {
            Text(
                text = stringResource(R.string.animation_depth_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun ResultActions(onPlay: () -> Unit, onShare: () -> Unit, onSave: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.animation_done),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlay) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(stringResource(R.string.action_play), modifier = Modifier.padding(start = 6.dp))
            }
            TextButton(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Text(stringResource(R.string.action_share), modifier = Modifier.padding(start = 6.dp))
            }
            TextButton(onClick = onSave) {
                Icon(Icons.Filled.Save, contentDescription = null)
                Text(stringResource(R.string.action_save), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun PlacePicker(
    places: List<Bookmark>,
    onPick: (Bookmark) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.animation_pick_place)) },
        text = {
            // Scrolls: a long list of saved places would otherwise push the dialog's
            // own buttons off the bottom of the screen.
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (places.isEmpty()) {
                    Text(
                        text = stringResource(R.string.places_empty),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                for (place in places) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(place) }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(bookmarkLabel(place), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = place.viewport.formatMagnification(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private fun tight() = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)

/**
 * "1e100" rather than "1.0E100", and plain numbers while they are still readable.
 *
 * A zoom out is reported by the same factor as the zoom in it reverses: the label
 * says how far apart the two ends are, not which way round they are.
 */
private fun Double.formatZoomFactor(): String {
    if (!isFinite() || this <= 0.0) return "—"
    val factor = if (this < 1.0) 1.0 / this else this
    if (factor < 10_000) return String.format(Locale.US, "%.0f", factor)
    val exponent = log10(factor).toInt()
    val mantissa = factor / 10.0.pow(exponent.toDouble())
    return String.format(Locale.US, "%.1fe%d", mantissa, exponent)
}

/**
 * Puts the plan on the queue and says where it went.
 *
 * The render no longer starts under this screen; it joins a queue that outlives it,
 * so the confirmation has to name the place it went and offer to show it.
 */
private fun enqueue(
    viewModel: ViewerViewModel,
    scope: kotlinx.coroutines.CoroutineScope,
    snackbarHost: SnackbarHostState,
    queuedMessage: String,
    showLabel: String,
    onOpenQueue: () -> Unit,
) {
    viewModel.enqueueVideo()
    scope.launch {
        val result = snackbarHost.showSnackbar(queuedMessage, actionLabel = showLabel)
        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) onOpenQueue()
    }
}
