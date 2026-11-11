package com.sana.racedash.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import com.sana.racedash.SettingsPreferences
import com.sana.racedash.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Android 15+ generated widget previews. Glance 1.1.1 predates `providePreview`/`setWidgetPreviews`, so the same composable that
 * renders the real widget is composed once with [GlanceRemoteViews] and handed to the platform
 * `AppWidgetManager.setWidgetPreview` (rate-limited, ≈2 calls/hour). Older Android versions — and any kind not yet published —
 * keep the static `previewImage` declared in each provider XML. There is no system callback, so [publishPending] is called
 * from the shared refresh worker and the gallery; [previewsToPublish] throttles it. Not runtime-verified on a device.
 */
object WidgetPreviews {
    private const val PREFS = "widget_preview_state_v1"
    private const val LIMITED_UNTIL = "limited_until"

    /** @return number of previews successfully published in this run. */
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    suspend fun publishPending(context: Context, now: Long = System.currentTimeMillis()): Int {
        if (Build.VERSION.SDK_INT < PREVIEW_MIN_SDK) return 0
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val snapshot = WidgetData.read(context)
        val published = WidgetKind.entries.associate { it.key to prefs.getLong("pub_" + it.key, 0L) }.filterValues { it > 0 }
        val batch = previewsToPublish(Build.VERSION.SDK_INT, snapshot.updatedAt, published, now, prefs.getLong(LIMITED_UNTIL, 0L))
        if (batch.isEmpty()) return 0
        val settings = SettingsPreferences(context).settings.first()
        val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val colors = WidgetColors(settings.themeMode.resolve(systemDark), system = settings.themeMode == ThemeMode.SYSTEM)
        val manager = AppWidgetManager.getInstance(context)
        var done = 0
        for (kind in batch) {
            try {
                val size = DpSize((kind.spanX * 70 - 30).dp, (kind.spanY * 70 - 30).dp)
                val selection = previewSelection(kind, snapshot, settings.favorites)
                val views = GlanceRemoteViews().compose(context, size) {
                    // Real cached data, so the normal "Snapshot <time>" footer applies rather than the illustrative-data label.
                    CollectionContent(context, kind, snapshot, selection, colors, context.resources.configuration.fontScale)
                }.remoteViews
                val accepted = manager.setWidgetPreview(
                    ComponentName(context.packageName, widgetComponentClass(context.packageName, kind)),
                    AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, views
                )
                if (!accepted) { // platform rate limit: stop, retry after the back-off
                    prefs.edit().putLong(LIMITED_UNTIL, now + PREVIEW_BACKOFF_MS).apply()
                    break
                }
                prefs.edit().putLong("pub_" + kind.key, now).apply()
                done++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // One kind failing must neither block the others nor be retried first forever: back it off like a success.
                prefs.edit().putLong("pub_" + kind.key, now).apply()
            }
        }
        return done
    }
}
