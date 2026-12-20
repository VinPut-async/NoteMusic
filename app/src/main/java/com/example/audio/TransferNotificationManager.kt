package com.example.audio

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R

/**
 * Posts low-importance progress, completion, and failure notifications
 * when importing/uploading local audio files or downloading tracks in NoteCraft.
 */
class TransferNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_ID = "notecraft_transfers"
        const val NOTIF_UPLOAD = 2001
        const val NOTIF_DOWNLOAD = 2002
    }

    init {
        ensureChannel()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "NoteCraft Transfers",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows progress for audio imports, uploads, and downloads"
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }

    private fun safeNotify(notificationId: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked between check and notify
        }
    }

    fun showProgress(
        notificationId: Int,
        title: String,
        detail: String,
        progress: Int = 0,
        max: Int = 100,
        indeterminate: Boolean = true,
        isUpload: Boolean = false
    ) {
        ensureChannel()
        val icon = if (isUpload) android.R.drawable.stat_sys_upload else android.R.drawable.stat_sys_download
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(max, progress, indeterminate)
            .build()
        safeNotify(notificationId, notif)
    }

    fun showComplete(
        notificationId: Int,
        title: String,
        detail: String
    ) {
        ensureChannel()
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notecraft)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(false)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        safeNotify(notificationId, notif)
    }

    fun showError(
        notificationId: Int,
        title: String,
        detail: String
    ) {
        ensureChannel()
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(false)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        safeNotify(notificationId, notif)
    }
}
