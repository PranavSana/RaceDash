package com.sana.racedash.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.mapConstructorId
import com.sana.racedash.ui.theme.DarkSurface
import com.sana.racedash.ui.theme.TextPrimary
import com.sana.racedash.ui.theme.getTeamColorById

val SELECTED_DRIVER_CODE_KEY = stringPreferencesKey("selected_driver_code")

class DriverSpotlightWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val standings = FirebaseRepository().getStandingsOnce()
        provideContent {
            val prefs = currentState<Preferences>()
            val selectedCode = prefs[SELECTED_DRIVER_CODE_KEY]
            val standing = standings.find { it.driverCode == selectedCode }
                ?: standings.firstOrNull()
            DriverSpotlightContent(standing)
        }
    }

    @Composable
    private fun DriverSpotlightContent(standing: com.sana.racedash.data.DriverStanding?) {
        if (standing == null) {
            androidx.glance.layout.Box(
                modifier = GlanceModifier.fillMaxSize().background(DarkSurface).padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Pick a driver from the widget settings",
                    style = TextStyle(color = ColorProvider(TextPrimary), fontSize = 13.sp)
                )
            }
            return
        }

        val teamColor = getTeamColorById(mapConstructorId(standing.team))

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(teamColor.copy(alpha = 0.18f))
                .padding(16.dp)
                .clickable(
                    actionStartActivity<com.sana.racedash.MainActivity>(
                        parameters = actionParametersOf(WIDGET_DESTINATION_KEY to "drivers")
                    )
                )
        ) {
            Text(
                text = standing.team.uppercase(),
                style = TextStyle(color = ColorProvider(teamColor), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            )
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = standing.driverCode,
                style = TextStyle(color = ColorProvider(TextPrimary), fontSize = 32.sp, fontWeight = FontWeight.Bold)
            )
            Text(
                text = standing.driverName,
                style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 12.sp)
            )
            Spacer(modifier = GlanceModifier.height(10.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                SpotlightStat("POS", "${standing.position}")
                Spacer(modifier = GlanceModifier.width(16.dp))
                SpotlightStat("PTS", standing.points)
                Spacer(modifier = GlanceModifier.width(16.dp))
                SpotlightStat("WINS", standing.wins)
            }
        }
    }

    @Composable
    private fun SpotlightStat(label: String, value: String) {
        Column {
            Text(text = value, style = TextStyle(color = ColorProvider(TextPrimary), fontSize = 18.sp, fontWeight = FontWeight.Bold))
            Text(text = label, style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 9.sp))
        }
    }
}
