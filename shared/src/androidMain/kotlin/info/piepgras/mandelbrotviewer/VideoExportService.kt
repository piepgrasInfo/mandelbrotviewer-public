package info.piepgras.mandelbrotviewer

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while a video is being rendered.
 *
 * The rendering is [ExportQueue]'s; this service does no work of its own. It exists
 * because Android kills a process that has left the screen and is still using a
 * quarter of a core five minutes later - which every video export of any length is -
 * and a foreground service with a notification is the one thing that exempts it. It
 * starts when a job starts, keeps the notification's progress current, and stops
 * itself the moment the queue has nothing running or paused.
 *
 * A *paused* job counts as busy. It is holding an open encoder, a muxer and a
 * part-written file, and losing the process would lose all three.
 *
 * Android 14 gives a `dataSync` service, and Android 15 a `mediaProcessing` one, six
 * hours a day. After that the system calls [onTimeout] and expects the service to
 * stop, so the export is ended as failed rather than killed under the user.
 */
class VideoExportService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL,
            getString(R.string.video_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = getString(R.string.video_channel_description) }
        notificationManager().createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val queue = queue()
        if (intent?.action == ACTION_CANCEL) queue.active?.let { queue.cancel(it.id) }
        val active = queue.active
        if (active == null) {
            // Nothing to keep alive: the queue is idle, or the cancel above emptied it.
            stopSelf()
            return START_NOT_STICKY
        }
        // A service started with startForegroundService has seconds to call this, or
        // the system kills the app; so it comes first, before anything can suspend.
        // The platform call, not ServiceCompat's: that shim masks the type against
        // the types its own version knows, and a mediaProcessing it has not heard of
        // arrives at the system as "none", which Android 14+ answers with a crash.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(PROGRESS_ID, progressNotification(active), foregroundType())
        } else {
            startForeground(PROGRESS_ID, progressNotification(active))
        }
        if (watcher == null) {
            watcher = scope.launch {
                // Paced: a shallow zoom produces frames faster than a notification should
                // change, and a StateFlow hands a slow collector only the newest report.
                queue.jobs.collect { jobs ->
                    val current = jobs.firstOrNull { it.isActive }
                    if (current != null) {
                        notificationManager().notify(PROGRESS_ID, progressNotification(current))
                        delay(NOTIFY_INTERVAL_MS)
                    } else {
                        finish(jobs.lastOrNull { it.isFinished })
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) = timeOut()

    override fun onTimeout(startId: Int, fgsType: Int) = timeOut()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun timeOut() {
        // Android has ended the exemption; the render is about to be killed either
        // way, so it is stopped deliberately rather than left to be cut off.
        val queue = queue()
        queue.active?.let { queue.cancel(it.id) }
    }

    private fun queue(): ExportQueue = (applicationContext as MandelbrotviewerApp).exportQueue

    private fun finish(outcome: ExportJob?) {
        watcher?.cancel()
        watcher = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Someone looking at the screen has already seen the result; the line is for
        // someone who left the app to wait.
        if (!activityOnScreen()) {
            when (outcome?.state) {
                JobState.DONE -> notificationManager().notify(RESULT_ID, resultNotification(R.string.animation_done))
                JobState.FAILED -> notificationManager().notify(RESULT_ID, resultNotification(R.string.animation_failed))
                else -> Unit
            }
        }
        stopSelf()
    }

    private fun progressNotification(job: ExportJob): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_video)
            .setContentTitle(jobTitle(job) { res, args -> androidLabelString(res, args) })
            .setContentText(
                job.progress?.let { p -> videoProgressLabel(p, job.predictedMillis) { res, args -> androidLabelString(res, args) } }
                    ?: getString(R.string.queue_state_queued)
            )
            // Out of a thousand rather than out of the frames, because the bar now
            // follows time and moves during the reference orbit, when no frame is done.
            .setProgress(BAR_STEPS, ((job.progress?.fraction ?: 0f) * BAR_STEPS).toInt(), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .addAction(0, getString(R.string.action_cancel), cancelIntent())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    private fun resultNotification(textRes: Int): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_video)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(textRes))
            .setAutoCancel(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .build()

    private fun openAppIntent(): PendingIntent? {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun cancelIntent(): PendingIntent {
        val intent = Intent(this, VideoExportService::class.java).setAction(ACTION_CANCEL)
        return PendingIntent.getForegroundService(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /**
     * The type Android wants named for a foreground service since 10, and checks
     * against the manifest and its permissions since 14. `mediaProcessing` is what 15
     * added for exactly this kind of work; before that, `dataSync` is the honest fit.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun foregroundType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }

    private fun activityOnScreen(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(NotificationManager::class.java)

    companion object {
        private const val CHANNEL = "video_export"
        private const val PROGRESS_ID = 1

        /** Resolution of the notification's bar; it carries a fraction, not a frame count. */
        private const val BAR_STEPS = 1_000
        private const val RESULT_ID = 2
        private const val ACTION_CANCEL = "info.piepgras.mandelbrotviewer.action.CANCEL_VIDEO_EXPORT"
        private const val NOTIFY_INTERVAL_MS = 1_000L

        /** Call right after queueing; the service stops itself when the queue goes idle. */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, VideoExportService::class.java))
        }
    }
}
