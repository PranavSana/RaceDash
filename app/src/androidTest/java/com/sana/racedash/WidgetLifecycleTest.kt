package com.sana.racedash

import android.Manifest
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.widget.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Exercises bound AppWidget IDs and Glance's real persisted instance state. */
class WidgetLifecycleTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun boundInstancesRestoreSelectionsWithoutCrossingProvidersAndDeleteTheirState() = runBlocking {
        val host = AppWidgetHost(context, 0x524443)
        val manager = AppWidgetManager.getInstance(context)
        val ids = mutableListOf<Int>()
        val glance = GlanceAppWidgetManager(context)
        fun glanceId(id: Int) = checkNotNull(glance.getGlanceIdBy(Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)))
        fun bind(kind: WidgetKind): Int {
            val id = host.allocateAppWidgetId()
            ids += id
            val component = ComponentName(context, context.packageName + ".widget." + kind.providerName)
            assertTrue("Could not bind " + kind.title, manager.bindAppWidgetIdIfAllowed(id, component, Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 300)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
            }))
            return id
        }
        suspend fun selection(id: Int) = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId(id))[SELECTED_ENTITY_KEY]
        suspend fun waitFor(message: String, condition: suspend () -> Boolean) {
            val deadline = System.currentTimeMillis() + 20_000
            while (!condition() && System.currentTimeMillis() < deadline) delay(100)
            assertTrue(message, condition())
        }
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.BIND_APPWIDGET)
        try {
            val first = bind(WidgetKind.FAVOURITE_DRIVER)
            val second = bind(WidgetKind.FAVOURITE_DRIVER)
            val restored = bind(WidgetKind.FAVOURITE_DRIVER)
            val team = bind(WidgetKind.FAVOURITE_TEAM)
            val champion = bind(WidgetKind.CHAMPION)
            val countdown = bind(WidgetKind.COUNTDOWN)
            WidgetPinning.onPinned(context, champion, WidgetKind.CHAMPION, "ayrton_senna")
            WidgetPinning.onPinned(context, countdown, WidgetKind.COUNTDOWN, "24")
            WidgetPinning.onPinned(context, countdown, WidgetKind.COUNTDOWN, "23")
            assertEquals("ayrton_senna", selection(champion))
            assertEquals("24", selection(countdown))
            updateAppWidgetState(context, glanceId(first)) { it[SELECTED_ENTITY_KEY] = "first-driver" }
            updateAppWidgetState(context, glanceId(second)) { it[SELECTED_ENTITY_KEY] = "second-driver" }
            updateAppWidgetState(context, glanceId(team)) { it[SELECTED_ENTITY_KEY] = "team-selection" }
            assertEquals("first-driver", selection(first))
            assertEquals("second-driver", selection(second))
            updateAppWidgetState(context, glanceId(first)) { it[SELECTED_ENTITY_KEY] = "changed-driver" }
            assertEquals("second-driver", selection(second))

            // The restore callback must migrate same-provider IDs and reject a different provider.
            DriverSpotlightWidgetReceiver().onRestored(context, intArrayOf(first, second), intArrayOf(restored, team))
            waitFor("Restored selection was not migrated") { selection(restored) == "changed-driver" }
            waitFor("Old selection was not cleared after restore") { selection(first) == null }
            assertEquals("team-selection", selection(team))
            assertEquals("second-driver", selection(second))

            val unbound = host.allocateAppWidgetId().also { ids += it }
            val afterUnboundRestore = bind(WidgetKind.FAVOURITE_DRIVER)
            assertNull(manager.getAppWidgetInfo(unbound))
            updateAppWidgetState(context, glanceId(unbound)) { it[SELECTED_ENTITY_KEY] = "unbound-backup" }
            DriverSpotlightWidgetReceiver().onRestored(context, intArrayOf(unbound), intArrayOf(afterUnboundRestore))
            waitFor("Restoring an unbound old ID lost its state") { selection(afterUnboundRestore) == "unbound-backup" }

            val restoredState = File(context.filesDir, "datastore/appWidget-$restored.preferences_pb")
            assertTrue("Restored instance did not persist its state", restoredState.exists())
            host.deleteAppWidgetId(restored)
            ids.remove(restored)
            // Reading Glance state after deletion would reopen its DataStore during scope cancellation.
            waitFor("Deleting the bound widget did not remove its persisted Glance state") { !restoredState.exists() }
            assertEquals("second-driver", selection(second))
            assertNull(manager.getAppWidgetInfo(restored))
        } finally {
            ids.forEach { host.deleteAppWidgetId(it) }
            host.deleteHost()
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }
}
