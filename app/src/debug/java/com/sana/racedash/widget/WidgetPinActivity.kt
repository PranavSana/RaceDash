package com.sana.racedash.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.theme.RaceDashTheme

/** Debug-only launcher QA entry point: adb am start --es kind next_race. Never shipped in release. */
class WidgetPinActivity : ComponentActivity() {
    private var requested = false
    private var kind: WidgetKind? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = WidgetKind.entries.firstOrNull { it.key == intent.getStringExtra("kind") }
        val selected = kind ?: run { finish(); return }
        requested = savedInstanceState?.getBoolean("requested") ?: false
        setContent {
            RaceDashTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp)) {
                        Text(selected.title, style = MaterialTheme.typography.headlineMedium)
                        Text("Launcher verification · " + selected.spanX + " × " + selected.spanY, Modifier.padding(top = 12.dp))
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            Button(onClick = { pin(selected) }, modifier = Modifier.padding(top = 24.dp)) {
                                Text("Add to home screen")
                            }
                        } else {
                            Text("Add this widget from your launcher.", Modifier.padding(top = 24.dp))
                        }
                        TextButton(onClick = { finish() }) { Text("Close") }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!requested) window.decorView.postDelayed({ kind?.let(::pin) }, 300)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("requested", requested)
        super.onSaveInstanceState(outState)
    }

    private fun pin(selected: WidgetKind) {
        requested = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = AppWidgetManager.getInstance(this)
        if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(ComponentName(this, packageName + ".widget." + selected.providerName), null, null)
        }
    }
}
