package com.dowa.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import com.dowa.app.R
import com.dowa.app.util.Format

object Notifications {

    const val CHANNEL_ID = "downloads"
    private const val ID_OFFSET = 1000

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_downloads_name),
            NotificationManager.IMPORTANCE_LOW, // silent progress updates
        ).apply {
            description = context.getString(R.string.channel_downloads_description)
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    /** Foreground notification with determinate/indeterminate progress. */
    fun progressForegroundInfo(
        context: Context,
        entryId: Long,
        headline: String,
        bytesWritten: Long,
        totalBytes: Long?,
    ): ForegroundInfo {
        val percent = if (totalBytes != null && totalBytes > 0) {
            ((bytesWritten * 100) / totalBytes).toInt().coerceIn(0, 100)
        } else {
            null
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(headline)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(launcherPendingIntent(context))

        if (percent != null) {
            builder.setProgress(100, percent, false)
                .setContentText(Format.progressText(bytesWritten, totalBytes))
        } else {
            builder.setProgress(0, 0, true)
                .setContentText(if (bytesWritten > 0) Format.bytes(bytesWritten) else "Working…")
        }

        return ForegroundInfo(
            notificationId(entryId),
            builder.build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    fun notifyCompleted(context: Context, entryId: Long, title: String) {
        if (!canPost(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Download complete")
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(launcherPendingIntent(context))
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId(entryId), notification)
        }
    }

    fun notifyFailed(context: Context, entryId: Long, title: String, message: String) {
        if (!canPost(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Download failed")
            .setContentText(if (title.isNotBlank()) "$title — $message" else message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(launcherPendingIntent(context))
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId(entryId), notification)
        }
    }

    /** Android 13+ runtime permission; FGS notifications show regardless. */
    private fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun launcherPendingIntent(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return null
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context, 0, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notificationId(entryId: Long): Int = ID_OFFSET + (entryId % 10_000).toInt()
}