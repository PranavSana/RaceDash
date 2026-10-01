package com.sana.racedash.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.background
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sana.racedash.data.DriverStanding
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.mapConstructorId
import com.sana.racedash.ui.theme.DarkSurface
import com.sana.racedash.ui.theme.TextPrimary
import com.sana.racedash.ui.theme.getTeamColorById

class StandingsWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val standings = FirebaseRepository().getStandingsOnce().take(5)
        provideContent {
            StandingsWidgetContent(standings)
        }
    }

    @Composable
    private fun StandingsWidgetContent(standings: List<DriverStanding>) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(DarkSurface)
                .padding(12.dp)
                .clickable(
                    actionStartActivity<com.sana.racedash.MainActivity>(
                        parameters = actionParametersOf(WIDGET_DESTINATION_KEY to "drivers")
                    )
                )
        ) {
            Text(
                text = "DRIVERS' CHAMPIONSHIP",
                style = TextStyle(
                    color = ColorProvider(Color.Gray),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(modifier = GlanceModifier.height(6.dp))

            if (standings.isEmpty()) {
                Text(
                    text = "Standings unavailable",
                    style = TextStyle(color = ColorProvider(TextPrimary), fontSize = 13.sp)
                )
            } else {
                standings.forEachIndexed { index, standing ->
                    val teamColor = getTeamColorById(mapConstructorId(standing.team))
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = Alignment.Vertical.CenterVertically
                    ) {
                        Box(
                            modifier = GlanceModifier.width(4.dp).height(20.dp).background(teamColor)
                        ) {}
                        Spacer(modifier = GlanceModifier.width(8.dp))
                        Text(
                            text = "${index + 1}",
                            style = TextStyle(
                                color = ColorProvider(Color.Gray),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = GlanceModifier.width(16.dp)
                        )
                        Text(
                            text = standing.driverCode,
                            style = TextStyle(
                                color = ColorProvider(TextPrimary),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = GlanceModifier.width(40.dp)
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = "${standing.points} PTS",
                            style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 12.sp)
                        )
                    }
                }
            }
        }
    }
}
