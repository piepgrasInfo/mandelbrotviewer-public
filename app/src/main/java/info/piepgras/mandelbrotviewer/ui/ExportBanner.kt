package info.piepgras.mandelbrotviewer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.Durations
import info.piepgras.mandelbrotviewer.ExportJob
import info.piepgras.mandelbrotviewer.JobState
import info.piepgras.mandelbrotviewer.R
import info.piepgras.mandelbrotviewer.accuracyLabel
import info.piepgras.mandelbrotviewer.jobTitle
import info.piepgras.mandelbrotviewer.videoProgressLabel
import kotlinx.coroutines.delay

/**
 * The state of the export queue, on the main screen.
 *
 * The queue runs at process scope and outlives every screen; this is what makes that
 * visible from the one screen the app always comes back to. Without it, a user who
 * left during a two-hour render and came back to a recreated activity landed on the
 * fractal with no sign that anything was running and no way to stop it short of the
 * notification — which is exactly what was reported.
 *
 * It shows the job being rendered, with its own clock, or failing that the last one
 * to finish. Tapping it opens the queue. A running or paused job can also be hidden:
 * it keeps rendering in the queue — the hide is for the banner, not the job — and the
 * queue screen is where to find it again. A finished job never leaves on its own, so
 * it carries the same dismiss the failed banner has, which clears the finished jobs;
 * whatever the job produced is in Exports either way.
 */
@Composable
fun ExportBanner(
    job: ExportJob?,
    waiting: Int,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (job == null) return
    val context = LocalContext.current
    // Read through stringResource, not context.getString: a value fetched from
    // LocalContext does not invalidate when the configuration changes, so after a
    // locale switch the line would still be in the previous language.
    val pausedLabel = stringResource(R.string.queue_state_paused)

    // The elapsed clock has to move without a progress report to move it: a deep frame
    // can take minutes, and a timer that only ticks when a frame lands is not a timer.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(job.id, job.state) {
        while (job.state == JobState.RUNNING) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    Column(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildString {
                        append(context.jobTitle(job))
                        if (waiting > 0) {
                            append(" · ")
                            append(pluralStringResource(R.plurals.queue_waiting, waiting, waiting))
                        }
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
                when (job.state) {
                    JobState.RUNNING, JobState.PAUSED -> Text(
                        text = buildString {
                            job.progress?.let { append(context.videoProgressLabel(it, job.predictedMillis)) }
                            if (job.progress == null) append(Durations.clock(job.elapsedMillis(now)))
                            if (job.state == JobState.PAUSED) {
                                append(" · ")
                                append(pausedLabel)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                    )

                    JobState.DONE -> Column {
                        Text(
                            text = stringResource(R.string.animation_done),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                        )
                        // How the estimate held up, kept with the finished job.
                        job.accuracy?.let {
                            Text(
                                text = context.accuracyLabel(it),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.8f),
                            )
                        }
                    }

                    JobState.FAILED -> Text(
                        text = job.failure ?: stringResource(R.string.animation_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    else -> Unit
                }
            }
            Row {
                when (job.state) {
                    JobState.RUNNING -> {
                        TextButton(onClick = onPause) { Text(stringResource(R.string.queue_pause)) }
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                        HideButton(onHide)
                    }

                    JobState.PAUSED -> {
                        TextButton(onClick = onResume) { Text(stringResource(R.string.queue_resume)) }
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                        HideButton(onHide)
                    }

                    JobState.DONE -> {
                        TextButton(onClick = onOpen) {
                            Text(stringResource(R.string.export_banner_show))
                        }
                        // Done is a state that never ends on its own, so it has the
                        // same way off the screen the failed banner has: clearing the
                        // finished jobs removes the banner (and leaves the file in
                        // Exports).
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.action_dismiss))
                        }
                    }

                    else -> TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_dismiss))
                    }
                }
            }
        }
        if (job.isActive) {
            LinearProgressIndicator(
                progress = { job.progress?.fraction ?: 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp, bottom = 4.dp),
            )
        }
    }
}

/**
 * Hides the banner without touching the job behind it. An icon rather than a third
 * TextButton: Pause and Cancel are words worth reading, Hide is the one action that
 * needs no deliberation, and the row is narrow.
 */
@Composable
private fun HideButton(onHide: () -> Unit) {
    IconButton(onClick = onHide) {
        Icon(
            Icons.Filled.VisibilityOff,
            contentDescription = stringResource(R.string.banner_hide),
            tint = Color.White.copy(alpha = 0.8f),
        )
    }
}
