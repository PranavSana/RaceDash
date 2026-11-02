package com.sana.racedash.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.lifecycleScope
import com.sana.racedash.get2026Drivers
import com.sana.racedash.ui.theme.RaceDashTheme
import kotlinx.coroutines.launch

class DriverSpotlightConfigActivity : ComponentActivity() {
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID ||
            AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)?.provider !=
            android.content.ComponentName(this, DriverSpotlightWidgetReceiver::class.java)) {
            finish()
            return
        }

        setContent {
            RaceDashTheme {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DriverPickerScreen(onDriverSelected = { driverCode -> saveSelectionAndFinish(driverCode) })
                }
            }
        }
    }

    private fun saveSelectionAndFinish(driverCode: String) {
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@DriverSpotlightConfigActivity)
                .getGlanceIdBy(appWidgetId)
            updateAppWidgetState(
                this@DriverSpotlightConfigActivity,
                PreferencesGlanceStateDefinition,
                glanceId
            ) { prefs: Preferences ->
                prefs.toMutablePreferences().apply {
                    this[SELECTED_DRIVER_CODE_KEY] = driverCode
                }
            }
            DriverSpotlightWidget().update(this@DriverSpotlightConfigActivity, glanceId)

            val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            setResult(Activity.RESULT_OK, resultValue)
            finish()
        }
    }
}

@Composable
private fun DriverPickerScreen(onDriverSelected: (String) -> Unit) {
    val drivers = get2026Drivers()
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Choose your driver", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(16.dp))
        LazyColumn {
            items(drivers) { driver ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDriverSelected(driver.code) }
                        .padding(vertical = 12.dp)
                ) {
                    Text("${driver.firstName} ${driver.lastName}", style = MaterialTheme.typography.bodyLarge)
                    Text(driver.team, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
