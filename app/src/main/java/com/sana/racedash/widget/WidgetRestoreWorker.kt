package com.sana.racedash.widget

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

/** AppWidget restore changes IDs; only public per-instance selection state is transferred. */
class WidgetRestoreWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val provider = inputData.getString("provider") ?: return Result.failure()
        val kind = WidgetKind.entries.firstOrNull { it.providerName == provider } ?: return Result.failure()
        val oldIds = inputData.getIntArray("old_ids") ?: return Result.failure()
        val newIds = inputData.getIntArray("new_ids") ?: return Result.failure()
        if (oldIds.size != newIds.size || oldIds.any { it <= 0 } || newIds.any { it <= 0 }) return Result.failure()
        val manager = AppWidgetManager.getInstance(applicationContext)
        val glanceManager = GlanceAppWidgetManager(applicationContext)
        val component = ComponentName(applicationContext, applicationContext.packageName + ".widget." + provider)
        try {
            oldIds.zip(newIds).forEach { (oldId, newId) ->
                if (manager.getAppWidgetInfo(newId)?.provider != component) return@forEach
                val oldProvider = manager.getAppWidgetInfo(oldId)?.provider
                if (oldProvider != null && oldProvider != component) return@forEach
                val destination = glanceManager.getGlanceIdBy(newId)
                val source = if (oldProvider == null) retiredGlanceId(oldId) else glanceManager.getGlanceIdBy(oldId)
                val old = getAppWidgetState(applicationContext, PreferencesGlanceStateDefinition, source)
                updateAppWidgetState(applicationContext, destination) { target ->
                    listOf(SELECTED_ENTITY_KEY, SELECTED_DRIVER_CODE_KEY, SELECTED_TEAM_ID_KEY).forEach { key ->
                        old[key]?.let { target[key] = it }
                    }
                }
                if (oldId != newId) updateAppWidgetState(applicationContext, source) { it.clear() }
                CollectionWidget(kind).update(applicationContext, destination)
            }
            WidgetRefresh.ensureScheduled(applicationContext)
            WidgetRefresh.request(applicationContext)
            return Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Result.retry()
        }
    }
}

// Glance 1.1.1 only resolves bound IDs through its manager. During restore the
// old ID may already be unbound, while its persisted Glance preferences still exist.
@SuppressLint("RestrictedApi")
private fun retiredGlanceId(appWidgetId: Int): GlanceId = AppWidgetId(appWidgetId)
