package com.sana.racedash

import android.appwidget.AppWidgetManager
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import com.sana.racedash.widget.DriverSpotlightConfigActivity
import com.sana.racedash.widget.TeamSpotlightConfigActivity

class WidgetIntentSecurityTest {
    @Test fun unknownWidgetIdsFinishWithoutOpeningConfiguration() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (activity in listOf(DriverSpotlightConfigActivity::class.java, TeamSpotlightConfigActivity::class.java)) {
            for (id in listOf(AppWidgetManager.INVALID_APPWIDGET_ID, Int.MAX_VALUE)) {
                val intent = Intent(context, activity).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                ActivityScenario.launch<androidx.activity.ComponentActivity>(intent).use { scenario ->
                    assertEquals(Lifecycle.State.DESTROYED, scenario.state)
                }
            }
        }
    }
}
