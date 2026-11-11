package com.sana.racedash.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.lifecycleScope
import com.sana.racedash.SettingsPreferences
import com.sana.racedash.ThemeMode
import com.sana.racedash.SessionStatus
import com.sana.racedash.ui.theme.RaceDashTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class WidgetOption(val id: String, val name: String, val detail: String)

internal fun widgetOptions(kind: WidgetKind, snapshot: WidgetSnapshot, now: Long): List<WidgetOption> = when (kind.selection) {
    WidgetSelection.DRIVER -> snapshot.drivers.map { WidgetOption(it.id, it.name, it.team) }
    WidgetSelection.TEAM -> snapshot.teams.map { WidgetOption(it.id, it.name, it.drivers.joinToString(" · ")) }
    WidgetSelection.CHAMPION -> snapshot.champions.map { WidgetOption(it.id, it.name, it.coverage) }
    WidgetSelection.RACE -> listOf(WidgetOption("", "Follow the next Grand Prix", "Automatically follows the next valid upcoming race")) +
        snapshot.races.filter { it.start > now && it.status !in setOf(SessionStatus.CANCELLED, SessionStatus.POSTPONED, SessionStatus.COMPLETED) }
            .sortedBy { it.start }.map { WidgetOption(it.id.toString(), it.name, "Round " + it.round + " · " + it.venue) }
    null -> emptyList()
}

/** The host's widget ID selects the provider; external callers cannot configure another component. */
open class WidgetConfigActivity : ComponentActivity() {
    protected open val expectedKind: WidgetKind? = null
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var kind: WidgetKind
    private var options by mutableStateOf<List<WidgetOption>>(emptyList())
    private var loading by mutableStateOf(true)
    private var saving by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var selected by mutableStateOf<String?>(null)
    private var theme by mutableStateOf(ThemeMode.SYSTEM)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        val found = WidgetKind.entries.firstOrNull { info?.provider == ComponentName(this, packageName + ".widget." + it.providerName) }
        if (found?.selection == null || (expectedKind != null && found != expectedKind)) {
            finish()
            return
        }
        kind = found
        setContent {
            RaceDashTheme(theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp)) {
                        Text(kind.title, style = MaterialTheme.typography.headlineSmall)
                        Text("Choose this widget’s selection", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
                        if (loading) {
                            CircularProgressIndicator()
                            Text("Loading available selections", Modifier.padding(top = 12.dp))
                        } else {
                            message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp)) }
                            if (options.isEmpty()) {
                                Text("No supported selections are available. Connect and refresh RaceDash, then try again.")
                                Button(onClick = { loadOptions(refresh = true) }, modifier = Modifier.padding(top = 16.dp)) { Text("Retry") }
                            } else {
                                LazyColumn(Modifier.weight(1f)) {
                                    items(options, key = { it.id }) { option ->
                                        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                            .selectable(selected == option.id, enabled = !saving, role = Role.RadioButton,
                                                onClick = { saveSelection(option.id) }).padding(vertical = 12.dp)) {
                                            Text(option.name, style = MaterialTheme.typography.titleMedium)
                                            if (option.detail.isNotBlank()) Text(option.detail, style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        HorizontalDivider()
                                    }
                                }
                            }
                            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        TextButton(onClick = { finish() }, enabled = !saving, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                    }
                }
            }
        }
        loadOptions(refresh = false)
    }

    private fun loadOptions(refresh: Boolean) {
        lifecycleScope.launch {
            loading = true
            message = null
            try {
                val appSettings = SettingsPreferences(this@WidgetConfigActivity).settings.first()
                theme = appSettings.themeMode
                val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(appWidgetId)
                selected = selectionForWidget(getAppWidgetState(this@WidgetConfigActivity, PreferencesGlanceStateDefinition, glanceId), kind)
                var snapshot = withContext(Dispatchers.IO) { WidgetData.read(this@WidgetConfigActivity) }
                if (refresh || (widgetOptions(kind, snapshot, System.currentTimeMillis()).isEmpty() && kind.selection != WidgetSelection.CHAMPION)) {
                    withTimeoutOrNull(15_000) { WidgetData.refresh(this@WidgetConfigActivity) }
                    snapshot = withContext(Dispatchers.IO) { WidgetData.read(this@WidgetConfigActivity) }
                }
                options = widgetOptions(kind, snapshot, System.currentTimeMillis())
                // A new (unconfigured) driver/team widget starts from the user's favourite; a saved selection always wins.
                if (selected == null) defaultSelectionFor(kind, appSettings.favorites, snapshot)?.takeIf { fav -> options.any { it.id == fav } }?.let {
                    selected = it
                    message = "Your favourite is preselected. Tap it to confirm, or choose another."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Selections could not be loaded. Try again when connected."
            } finally {
                loading = false
            }
        }
    }

    private fun saveSelection(id: String) {
        if (saving || options.none { it.id == id }) return
        saving = true
        lifecycleScope.launch {
            try {
                val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(appWidgetId)
                updateAppWidgetState(this@WidgetConfigActivity, glanceId) { preferences ->
                    if (id.isEmpty()) preferences.remove(SELECTED_ENTITY_KEY) else preferences[SELECTED_ENTITY_KEY] = id
                    preferences.remove(SELECTED_DRIVER_CODE_KEY)
                    preferences.remove(SELECTED_TEAM_ID_KEY)
                }
                CollectionWidget(kind).update(this@WidgetConfigActivity, glanceId)
                WidgetRefresh.ensureScheduled(this@WidgetConfigActivity)
                WidgetRefresh.request(this@WidgetConfigActivity)
                setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                finish()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "The selection could not be saved. Please try again."
                saving = false
            }
        }
    }
}
