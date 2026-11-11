package com.sana.racedash.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/** All providers share the same refresh job while their Glance state stays instance-scoped. */
abstract class CollectionWidgetReceiver(private val kind: WidgetKind) : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CollectionWidget(kind)

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefresh.ensureScheduled(context)
        WidgetRefresh.request(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetRefresh.ensureScheduled(context)
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        super.onRestored(context, oldWidgetIds, newWidgetIds)
        if (oldWidgetIds.size != newWidgetIds.size || oldWidgetIds.isEmpty()) return
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<WidgetRestoreWorker>()
            .setInputData(Data.Builder().putString("provider", kind.providerName)
                .putIntArray("old_ids", oldWidgetIds).putIntArray("new_ids", newWidgetIds).build()).build())
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefresh.cancelIfUnused(context)
    }
}
