package com.sana.racedash

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import java.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

object NotificationScheduler {
    private const val TAG = "racedash_session"

    private val updates = Mutex()

    suspend fun schedule(context: Context, plans: List<NotificationReminderPlan>) = updates.withLock {
        val manager = WorkManager.getInstance(context)
        // Await cancellation before enqueueing replacements; the ViewModel serializes input changes.
        manager.cancelAllWorkByTag(TAG).await()
        if (!NotificationAvailability.available(context)) return@withLock
        val now = Instant.now()
        plans.filter { it.start.isAfter(now) }.forEach { plan ->
            val request = OneTimeWorkRequestBuilder<NotificationWorker>()
                .setInitialDelay((plan.remindAt.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .setInputData(Data.Builder()
                    .putString("title", plan.title)
                    .putString("key", plan.key)
                    .putString("session", plan.sessionName)
                    .putLong("startMillis", plan.start.toEpochMilli())
                    .putString("raceLink", plan.raceLink)
                    .build())
                .addTag(TAG)
                .build()
            manager.enqueueUniqueWork("${TAG}_${plan.key}", ExistingWorkPolicy.REPLACE, request).await()
        }
    }
}
