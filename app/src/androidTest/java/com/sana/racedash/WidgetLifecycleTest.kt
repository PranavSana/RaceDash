package com.sana.racedash

import android.Manifest
import android.annotation.SuppressLint
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import androidx.glance.appwidget.AppWidgetId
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
        val glanceManager = GlanceAppWidgetManager(context)
        val ids = mutableListOf<Int>()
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
        suspend fun selection(id: Int) =
            getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceManager.getGlanceIdBy(id))[SELECTED_ENTITY_KEY]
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
            updateAppWidgetState(context, glanceManager.getGlanceIdBy(first)) { it[SELECTED_ENTITY_KEY] = "first-driver" }
            updateAppWidgetState(context, glanceManager.getGlanceIdBy(second)) { it[SELECTED_ENTITY_KEY] = "second-driver" }
            updateAppWidgetState(context, glanceManager.getGlanceIdBy(team)) { it[SELECTED_ENTITY_KEY] = "team-selection" }
            assertEquals("first-driver", selection(first))
            assertEquals("second-driver", selection(second))
            updateAppWidgetState(context, glanceManager.getGlanceIdBy(first)) { it[SELECTED_ENTITY_KEY] = "changed-driver" }
            assertEquals("second-driver", selection(second))

            // The restore callback must migrate same-provider IDs and reject a different provider.
            DriverSpotlightWidgetReceiver().onRestored(context, intArrayOf(first, second), intArrayOf(restored, team))
            waitFor("Restored selection was not migrated") { selection(restored) == "changed-driver" }
            waitFor("Old selection was not cleared after restore") { selection(first) == null }
            assertEquals("team-selection", selection(team))
            assertEquals("second-driver", selection(second))

            // A real restore can leave persisted preferences for a source ID with no binding.
            val retired = host.allocateAppWidgetId().also(ids::add)
            assertNull(manager.getAppWidgetInfo(retired))
            @SuppressLint("RestrictedApi")
            val retiredGlanceId = AppWidgetId(retired)
            updateAppWidgetState(context, retiredGlanceId) { it[SELECTED_ENTITY_KEY] = "backup-driver" }
            val fromBackup = bind(WidgetKind.FAVOURITE_DRIVER)
            DriverSpotlightWidgetReceiver().onRestored(context, intArrayOf(retired), intArrayOf(fromBackup))
            waitFor("Unbound source selection was not migrated") { selection(fromBackup) == "backup-driver" }
            waitFor("Unbound source selection was not cleared") {
                getAppWidgetState(context, PreferencesGlanceStateDefinition, retiredGlanceId)[SELECTED_ENTITY_KEY] == null
            }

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
