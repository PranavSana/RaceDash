package com.sana.racedash

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import java.time.Instant

class NotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Old one-hour jobs lack timestamps: suppress them rather than posting stale copy after upgrade.
        val startMillis = inputData.getLong("startMillis", 0)
        if (startMillis <= 0 || !NotificationAvailability.available(applicationContext)) return Result.success()
        val title = inputData.getString("title") ?: return Result.failure()
        val key = inputData.getString("key") ?: return Result.failure()
        val session = inputData.getString("session") ?: return Result.failure()
        if (!NotificationReminderPlanner.enabled(session, NotificationPreferences(applicationContext).prefs.first())) return Result.success()
        val message = NotificationReminderPlanner.deliveryText(Instant.ofEpochMilli(startMillis), Instant.now()) ?: return Result.success()
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Race Sessions", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Notifications for upcoming F1 sessions"
            })
        }
        val target = DeepLink.parse(inputData.getString("raceLink")) as? DeepLinkTarget.Race
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (target != null) {
                action = Intent.ACTION_VIEW
                data = Uri.parse(DeepLink.build(target))
            }
        }
        val pendingIntent = PendingIntent.getActivity(applicationContext, key.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_flag)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter((startMillis - System.currentTimeMillis()).coerceAtLeast(1))
            .setContentIntent(pendingIntent)
            .build()
        if (isStopped || System.currentTimeMillis() >= startMillis) return Result.success()
        try {
            manager.notify(key, 0, notification)
        } catch (_: SecurityException) {
            // Permission can be revoked between the availability check and delivery.
        }
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "racedash_sessions"
    }
}
