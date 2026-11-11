package com.sana.racedash.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.TimeUnit

/** One refresh queue for the whole collection, regardless of provider or number of placed instances. */
object WidgetRefresh {
    private const val PERIODIC = "racedash-widget-periodic-v2"
    private const val IMMEDIATE = "racedash-widget-refresh-v2"

    private val presence = MutableStateFlow(false)
    val installed = presence.asStateFlow()

    fun hasWidgets(context: Context): Boolean = providers(context).isNotEmpty().also { presence.value = it }

    fun ensureScheduled(context: Context) {
        if (!hasWidgets(context)) return
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES).build())
    }

    fun request(context: Context) {
        if (!hasWidgets(context)) return
        ensureScheduled(context)
        WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }

    fun cancelIfUnused(context: Context) {
        if (hasWidgets(context)) return
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        WorkManager.getInstance(context).cancelUniqueWork(IMMEDIATE)
    }

    suspend fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        providers(context).forEach { provider ->
            context.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(provider.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, manager.getAppWidgetIds(provider.provider)))
        }
    }

    private fun providers(context: Context) = AppWidgetManager.getInstance(context).installedProviders.filter {
        it.provider.packageName == context.packageName && AppWidgetManager.getInstance(context).getAppWidgetIds(it.provider).isNotEmpty()
    }
}

class WidgetRefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (!WidgetRefresh.hasWidgets(applicationContext)) {
            WidgetRefresh.cancelIfUnused(applicationContext)
            return Result.success()
        }
        return try {
            val connectivity = applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
            val connected = connectivity?.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val refreshed = if (connected) WidgetData.refresh(applicationContext) else true
            // Even offline, rerender time-dependent labels from the cached event timestamps.
            WidgetRefresh.updateAll(applicationContext)
            // Android 15+ picker previews follow the cached data; throttled inside, a failure never fails the refresh.
            if (connected && refreshed) try { WidgetPreviews.publishPending(applicationContext) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            if (refreshed) Result.success() else Result.retry()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            WidgetRefresh.updateAll(applicationContext)
            Result.retry()
        }
    }
}
