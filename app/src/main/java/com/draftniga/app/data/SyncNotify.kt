package com.draftniga.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.draftniga.app.MainActivity
import com.draftniga.app.R





object SyncNotify {
    private const val CHANNEL_ID = "data_updates"
    private const val NOTIFICATION_ID = 4103
    private const val CHANNEL_NAME = "Data updates"

    private fun allowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Data pack and visual update progress"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun openIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun showProgress(context: Context, label: String, progress: Float, logs: List<String>) {
        if (!allowed(context)) return
        ensureChannel(context)
        val percent = (progress.coerceIn(0f, 1f) * 100f).toInt()
        val detail = buildString {
            append(label.ifBlank { "Working…" })
            if (percent > 0) append(" · $percent%")
        }
        val recent = logs.takeLast(4).joinToString("\n")
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Updating data")
            .setContentText(detail)
            .setStyle(
                if (recent.isBlank()) {
                    NotificationCompat.BigTextStyle().bigText(detail)
                } else {
                    NotificationCompat.BigTextStyle().bigText("$detail\n$recent")
                },
            )
            .setContentIntent(openIntent(context))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, percent.coerceIn(0, 100), progress <= 0f)
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build()) }
    }

    fun showFinished(context: Context, ok: Boolean, messages: List<String>) {
        if (!allowed(context)) return
        ensureChannel(context)
        val title = if (ok) "Data update finished" else "Data update failed"
        val body = messages.filter { it.isNotBlank() }.joinToString(" · ")
            .ifBlank { if (ok) "Everything is up to date" else "See Settings for details" }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openIntent(context))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(false)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build()) }
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }
}
