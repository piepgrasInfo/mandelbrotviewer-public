package info.piepgras.mandelbrotviewer.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.piepgras.mandelbrotviewer.Durations
import info.piepgras.mandelbrotviewer.ExportJob
import info.piepgras.mandelbrotviewer.JobState
import info.piepgras.mandelbrotviewer.R
import info.piepgras.mandelbrotviewer.ViewerViewModel
import info.piepgras.mandelbrotviewer.accuracyLabel
import info.piepgras.mandelbrotviewer.jobTitle
import info.piepgras.mandelbrotviewer.predictedLabel
import info.piepgras.mandelbrotviewer.videoProgressLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Drag state at file scope, not per item: the drag is one gesture over a whole list,
// and the item composable that reads it is whichever one is under the finger.
private var dragId: String? by mutableStateOf(null)
private var dragOffset: Float by mutableFloatStateOf(0f)

/**
 * Everything queued, rendering and finished, in the order they will be done.
 *
 * One job runs at a time on purpose — a single frame already spreads across every
 * core — but *which* one is the user's choice, and the list order is that choice:
 * hold and drag any job anywhere. The job being rendered sits at the top of the
 * list; dragging the running job below a waiting one sets it aside and starts that
 * one when the drag ends. Pausing is never refused, and pausing the running job
 * moves the next one up. A render that will take four hours is something a person
 * wants to be able to reorder, hold, set aside and come back to; it used to be a
 * single export that a second one silently cancelled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    viewModel: ViewerViewModel,
    onBack: () -> Unit,
) {
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val held by viewModel.queuePaused.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }
    val cannotMessage = stringResource(R.string.queue_cannot)

    val listState = rememberLazyListState()

    // One clock for the whole list, so the running job's timer ticks without waiting
    // for a frame to land - and a deep frame can take minutes.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val anyRunning = jobs.any { it.state == JobState.RUNNING }
    LaunchedEffect(anyRunning) {
        while (anyRunning) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.queue_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (jobs.any { it.isFinished }) {
                        TextButton(onClick = viewModel::clearFinishedJobs) {
                            Text(stringResource(R.string.queue_clear_finished))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.queue_hold),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.queue_hold_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = held, onCheckedChange = viewModel::setQueuePaused)
                }
                Text(
                    text = stringResource(R.string.queue_drag_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                if (jobs.any { it.state == JobState.PAUSED }) {
                    Text(
                        text = stringResource(R.string.queue_paused_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                HorizontalDivider()
            }

            if (jobs.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.queue_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            items(jobs, key = { it.id }) { job ->
                DraggableJobRow(
                    job = job,
                    listState = listState,
                    onReorder = viewModel::reorderJob,
                    onSettle = viewModel::settleQueue,
                ) {
                    JobRow(
                        job = job,
                        now = now,
                        onPause = {
                            if (!viewModel.pauseJob(job.id)) {
                                scope.launch { snackbarHost.showSnackbar(cannotMessage) }
                            }
                        },
                        onStart = {
                            if (!viewModel.startJob(job.id)) {
                                scope.launch { snackbarHost.showSnackbar(cannotMessage) }
                            }
                        },
                        onCancel = { viewModel.cancelJob(job.id) },
                        onRemove = { viewModel.removeJob(job.id) },
                        onRetry = { viewModel.retryJob(job.id) },
                    )
                }
            }
        }
    }
}

/**
 * One queue entry, draggable by holding it and dragging.
 *
 * Reordering swaps each time the drag crosses a neighbour, so the list walks under
 * the finger. The queue only acts on the new order — parking a displaced runner,
 * starting what the user dragged to the top — when the drag ends, so a drag in
 * progress is never interrupted by its own consequences. Finished jobs cannot be
 * dragged: they are records, not queue entries, and the queue refuses the move.
 */
@Composable
private fun DraggableJobRow(
    job: ExportJob,
    listState: LazyListState,
    onReorder: (String, String) -> Unit,
    onSettle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val dragging = dragId == job.id
    Column(
        modifier = Modifier
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
            .pointerInput(job.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragId = job.id
                        dragOffset = 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragOffset += amount.y
                        val item = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.key == job.id }
                            ?: return@detectDragGesturesAfterLongPress
                        val center = item.offset + dragOffset + item.size / 2f
                        // Only other jobs are drop targets; the header above the list
                        // has no String key and is skipped by that very test.
                        val hovered = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                            (it.key as? String) != null &&
                                it.key != job.id &&
                                center >= it.offset &&
                                center < it.offset + it.size
                        } ?: return@detectDragGesturesAfterLongPress
                        // The dragged item is about to take the hovered one's slot in
                        // the list, so the offset that keeps it under the finger
                        // shifts by exactly the distance between the two slots.
                        dragOffset -= (hovered.offset - item.offset).toFloat()
                        onReorder(job.id, hovered.key as String)
                    },
                    onDragEnd = {
                        dragId = null
                        dragOffset = 0f
                        onSettle()
                    },
                    onDragCancel = {
                        dragId = null
                        dragOffset = 0f
                        onSettle()
                    },
                )
            },
    ) {
        content()
        HorizontalDivider()
    }
}

@Composable
private fun JobRow(
    job: ExportJob,
    now: Long,
    onPause: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = context.jobTitle(job),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = statusLine(job, now),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (job.state == JobState.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }

        if (job.isActive) {
            LinearProgressIndicator(
                progress = { job.progress?.fraction ?: 0f },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            when (job.state) {
                JobState.RUNNING -> RowAction(Icons.Filled.Pause, R.string.queue_pause, onPause)
                JobState.PAUSED -> RowAction(Icons.Filled.PlayArrow, R.string.queue_resume, onStart)
                // The point of the queue is that its order is not fixed: a job that is
                // waiting can be made the one that runs, whatever is above it.
                JobState.QUEUED -> RowAction(Icons.Filled.PlayArrow, R.string.queue_start_now, onStart)
                else -> Unit
            }
            if (job.isActive || job.state == JobState.QUEUED) {
                RowAction(Icons.Filled.DeleteOutline, R.string.action_cancel, onCancel)
            }
            if (job.isFinished || job.state == JobState.INTERRUPTED) {
                RowAction(Icons.Filled.Refresh, R.string.queue_retry, onRetry)
                RowAction(Icons.Filled.DeleteOutline, R.string.queue_remove, onRemove)
            }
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
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** One line saying where this job is and what it has cost or is billed at. */
@Composable
private fun statusLine(job: ExportJob, now: Long): String {
    val context = LocalContext.current
    return when (job.state) {
        JobState.QUEUED -> listOfNotNull(
            stringResource(R.string.queue_state_queued),
            job.predictedMillis.takeIf { it > 0L }?.let {
                stringResource(R.string.queue_estimated, context.predictedLabel(it))
            },
        ).joinToString(" · ")

        JobState.RUNNING, JobState.PAUSED -> {
            val progress = job.progress
            val head = if (progress != null) {
                context.videoProgressLabel(progress, job.predictedMillis)
            } else {
                stringResource(R.string.queue_elapsed, Durations.clock(job.elapsedMillis(now)))
            }
            if (job.state == JobState.PAUSED) {
                "$head · ${stringResource(R.string.queue_state_paused)}"
            } else {
                head
            }
        }

        // The prediction and the reckoning, side by side. An estimator nobody checks
        // drifts, and the user who waited is owed the comparison.
        JobState.DONE -> job.accuracy?.let { context.accuracyLabel(it) }
            ?: stringResource(R.string.queue_state_done)

        JobState.FAILED -> job.failure ?: stringResource(R.string.queue_state_failed)
        JobState.CANCELLED -> stringResource(R.string.queue_state_cancelled)
        JobState.INTERRUPTED -> stringResource(R.string.queue_state_interrupted)
    }
}
