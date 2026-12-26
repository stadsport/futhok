package dev.flowtype.models

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter

/** The progress notification, with Pause and Cancel. */
internal class DownloadNotification(private val job: JobService) {
    private val manager = job.getSystemService(NotificationManager::class.java)

    fun attach(params: JobParameters, status: DownloadStatus) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, job.getString(R.string.models_channel),
            NotificationManager.IMPORTANCE_LOW))
        manager.cancel(END_ID)
        update(params, status)
    }

    fun update(params: JobParameters, status: DownloadStatus) {
        val percent = if (status.total > 0) (status.done * 100 / status.total).toInt() else 0
        val builder = builder(job.getString(R.string.models_downloading))
            .setProgress(100, percent, status.total == 0L)
            .setOngoing(true)
            .addAction(action(DownloadActions.PAUSE, R.string.models_pause))
            .addAction(action(DownloadActions.CANCEL, R.string.models_cancel))
        if (status.total > 0) {
            builder.setContentText(job.getString(R.string.models_progress,
                Formatter.formatShortFileSize(job, status.done), Formatter.formatShortFileSize(job, status.total)))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            job.setNotification(params, PROGRESS_ID, builder.build(), JobService.JOB_END_NOTIFICATION_POLICY_REMOVE)
        } else {
            show(PROGRESS_ID, builder.build())
        }
    }

    /** Takes the progress away, and says when it ended for good. */
    fun finish(state: DownloadStatus.State) {
        remove()
        val text = when (state) {
            DownloadStatus.State.DONE -> R.string.models_done
            DownloadStatus.State.FAILED -> R.string.models_failed
            else -> return
        }
        show(END_ID, builder(job.getString(text)).setAutoCancel(true).build())
    }

    /** Before Android 14 the notification does not go away with the job. */
    fun remove() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) manager.cancel(PROGRESS_ID)
    }

    private fun show(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            job.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            manager.notify(id, notification)
        }
    }

    private fun builder(title: String): Notification.Builder {
        val open = Intent().setClassName(job, ModelDownloads.SETTINGS_CLASS).putExtra(ModelDownloads.EXTRA_OPEN_PAGE, true)
        return Notification.Builder(job, CHANNEL)
            .setSmallIcon(R.drawable.models_download)
            .setContentTitle(title)
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(job, 0, open, PendingIntent.FLAG_IMMUTABLE))
    }

    private fun action(name: String, label: Int): Notification.Action {
        val intent = Intent(name).setClass(job, DownloadActions::class.java)
        return Notification.Action.Builder(null, job.getString(label),
            PendingIntent.getBroadcast(job, 0, intent, PendingIntent.FLAG_IMMUTABLE)).build()
    }

    private companion object {
        const val CHANNEL = "models"
        const val PROGRESS_ID = 1
        const val END_ID = 2
    }
}

/** The notification's buttons. */
internal class DownloadActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            PAUSE -> ModelDownloads(context).pause()
            CANCEL -> ModelDownloads(context).cancel()
        }
    }

    companion object {
        const val PAUSE = "dev.flowtype.models.PAUSE"
        const val CANCEL = "dev.flowtype.models.CANCEL"
    }
}
