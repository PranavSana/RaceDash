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
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.get2026Teams
import com.sana.racedash.ui.theme.DarkSurface
import com.sana.racedash.ui.theme.TextPrimary

val SELECTED_TEAM_ID_KEY = stringPreferencesKey("selected_team_id")

class TeamSpotlightWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val standings = FirebaseRepository().getConstructorStandingsOnce()
        provideContent {
            val prefs = currentState<Preferences>()
            val selectedTeamId = prefs[SELECTED_TEAM_ID_KEY]
            val team = get2026Teams().find { it.id == selectedTeamId } ?: get2026Teams().firstOrNull()
            val standing = standings.find { s ->
                team != null && (s.teamName.contains(team.shortName, ignoreCase = true) ||
                        team.name.contains(s.teamName, ignoreCase = true))
            }
            TeamSpotlightContent(team, standing)
        }
    }

    @Composable
    private fun TeamSpotlightContent(
        team: com.sana.racedash.Team?,
        standing: ConstructorStanding?
    ) {
        if (team == null) {
            Box(
                modifier = GlanceModifier.fillMaxSize().background(DarkSurface).padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Pick a team from the widget settings",
                    style = TextStyle(color = ColorProvider(TextPrimary), fontSize = 13.sp)
                )
            }
            return
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(team.color.copy(alpha = 0.18f))
                .padding(16.dp)
                .clickable(
                    actionStartActivity<com.sana.racedash.MainActivity>(
                        parameters = actionParametersOf(WIDGET_DESTINATION_KEY to "teams")
                    )
                )
        ) {
            Text(
                text = team.shortName.uppercase(),
                style = TextStyle(color = ColorProvider(team.color), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
            Spacer(modifier = GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                SpotlightStat("POS", standing?.position?.toString() ?: "—")
                Spacer(modifier = GlanceModifier.width(16.dp))
                SpotlightStat("PTS", standing?.points ?: "0")
                Spacer(modifier = GlanceModifier.width(16.dp))
                SpotlightStat("WINS", standing?.wins ?: "0")
            }
            Spacer(modifier = GlanceModifier.height(10.dp))
            team.drivers.forEach { driverName ->
                Text(
                    text = driverName,
                    style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 11.sp)
                )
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
