package com.sana.racedash.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
        val glance = GlanceAppWidgetManager(applicationContext)
        val component = ComponentName(applicationContext, applicationContext.packageName + ".widget." + provider)
        try {
            oldIds.zip(newIds).forEach { (oldId, newId) ->
                if (manager.getAppWidgetInfo(newId)?.provider != component) return@forEach
                // The restore source may no longer be bound. The intent overload resolves the supplied old ID.
                val oldGlanceId = checkNotNull(glance.getGlanceIdBy(Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, oldId)))
                val newGlanceId = glance.getGlanceIdBy(newId)
                val old = getAppWidgetState(applicationContext, PreferencesGlanceStateDefinition, oldGlanceId)
                updateAppWidgetState(applicationContext, newGlanceId) { target ->
                    listOf(SELECTED_ENTITY_KEY, SELECTED_DRIVER_CODE_KEY, SELECTED_TEAM_ID_KEY).forEach { key ->
                        old[key]?.let { target[key] = it }
                    }
                }
                if (oldId != newId) updateAppWidgetState(applicationContext, oldGlanceId) { it.clear() }
                CollectionWidget(kind).update(applicationContext, newGlanceId)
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
