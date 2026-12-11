package com.sana.racedash

import android.content.Context
import androidx.work.*
import com.sana.racedash.data.Result as DataResult
import com.sana.racedash.widget.WidgetRefresh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.concurrent.TimeUnit

internal object ReminderReplan {
    private const val PERIODIC = "racedash-reminder-weekly"
    private const val IMMEDIATE = "racedash-reminder-season-changed"
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensureScheduled(context: Context) {
        val work = WorkManager.getInstance(context)
        if (WidgetRefresh.hasWidgets(context)) work.cancelUniqueWork(PERIODIC)
        else work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderReplanWorker>(7, TimeUnit.DAYS).setConstraints(network).build())
    }

    fun request(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderReplanWorker>().setConstraints(network).build())
    }

    suspend fun refresh(context: Context): Boolean {
        val repository = (context.applicationContext as RaceDashApplication).raceData
        val snapshot = withTimeoutOrNull(20_000) { repository.getCalendarFlow().first { it is DataResult.Success } }
            as? DataResult.Success ?: return false
        val year = repository.activeYear
        val races = snapshot.data
        val prefs = NotificationPreferences(context).prefs.first()
        val plans = NotificationReminderPlanner.plan(races, year, prefs, Instant.now())
        NotificationScheduler.schedule(context, plans)
        ResultsReadyTopics.update(context, races, prefs)
        return true
    }
}

class ReminderReplanWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        if (ReminderReplan.refresh(applicationContext)) Result.success() else Result.retry()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Result.retry()
    }
}
