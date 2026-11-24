package com.sana.racedash.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.net.Uri
import java.util.UUID
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal const val EXTRA_PIN_KIND = "com.sana.racedash.extra.WIDGET_KIND"
internal const val EXTRA_PIN_DEFAULT = "com.sana.racedash.extra.WIDGET_DEFAULT_SELECTION"

/** Release pin flow (the debug-only WidgetPinActivity is just a QA shortcut): requestPinAppWidget + a success callback. */
object WidgetPinning {
    private fun manager(context: Context) = AppWidgetManager.getInstance(context)
    private fun component(context: Context, kind: WidgetKind) = ComponentName(context.packageName, widgetComponentClass(context.packageName, kind))

    /** requestPinAppWidget exists from API 26; the launcher must also opt in. */
    fun isSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager(context).isRequestPinAppWidgetSupported

    /** Instances of [kind] currently on a home screen (0 when none, or when the host cannot be queried). */
    fun placedCount(context: Context, kind: WidgetKind): Int =
        runCatching { manager(context).getAppWidgetIds(component(context, kind)).size }.getOrDefault(0)

    /**
     * The launcher skips provider configuration for in-app pinning. Carry the user's choice
     * in this request until the launcher supplies the newly allocated widget ID.
     */
    fun request(context: Context, kind: WidgetKind, selection: String?): PinOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !manager(context).isRequestPinAppWidgetSupported) {
            return PinOutcome.UNSUPPORTED
        }
        val callbackIntent = Intent(context, WidgetPinnedReceiver::class.java)
            .setData(Uri.parse("racedash-widget-pin://request/${UUID.randomUUID()}"))
            .putExtra(EXTRA_PIN_KIND, kind.key).putExtra(EXTRA_PIN_DEFAULT, selection)
        // The system fills in EXTRA_APPWIDGET_ID, so the PendingIntent must be mutable (API 31+); the intent stays explicit.
        val flags = PendingIntent.FLAG_ONE_SHOT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val callback = PendingIntent.getBroadcast(context, kind.ordinal, callbackIntent, flags)
        val accepted = try { manager(context).requestPinAppWidget(component(context, kind), null, callback) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
        if (!accepted) callback.cancel()
        return pinOutcome(supported = true, accepted = accepted)
    }

    /** Pin confirmed. Stores the pre-pin choice for an empty instance, then renders and queues one shared refresh. */
    internal suspend fun onPinned(context: Context, appWidgetId: Int, kind: WidgetKind, selection: String?) {
        val info = manager(context).getAppWidgetInfo(appWidgetId) ?: return
        if (kindForProvider(context.packageName, info.provider.className) != kind) return // callback must match the real provider
        val id = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
        updateAppWidgetState(context, id) { preferences ->
            if (shouldSeedSelection(preferences, kind, selection)) preferences[SELECTED_ENTITY_KEY] = selection!!
        }
        CollectionWidget(kind).update(context, id)
        WidgetRefresh.ensureScheduled(context)
        WidgetRefresh.request(context)
    }
}

/** Not exported: only the PendingIntent handed to the launcher can reach it. */
class WidgetPinnedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val kind = WidgetKind.entries.firstOrNull { it.key == intent.getStringExtra(EXTRA_PIN_KIND) }
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || kind == null) return
        val default = intent.getStringExtra(EXTRA_PIN_DEFAULT)
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try { WidgetPinning.onPinned(app, id, kind, default) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* the widget keeps working unconfigured; nothing to roll back */ }
            finally { pending.finish() }
        }
    }
}
