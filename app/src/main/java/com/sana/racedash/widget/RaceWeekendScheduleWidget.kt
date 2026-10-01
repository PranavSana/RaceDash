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
import com.sana.racedash.Race
import com.sana.racedash.Session
import com.sana.racedash.SessionStatus
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.ui.theme.AccentRed
import com.sana.racedash.ui.theme.DarkSurface
import com.sana.racedash.ui.theme.TextPrimary
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class RaceWeekendScheduleWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val race = FirebaseRepository().getNextRaceOnce()
        provideContent {
            ScheduleContent(race)
        }
    }

    @Composable
    private fun ScheduleContent(race: Race?) {
        val modifier = if (race != null) {
            GlanceModifier
                .fillMaxSize()
                .background(DarkSurface)
                .padding(14.dp)
                .clickable(
                    actionStartActivity<com.sana.racedash.MainActivity>(
                        parameters = actionParametersOf(
                            WIDGET_DESTINATION_KEY to "race_detail",
                            WIDGET_RACE_ID_KEY to race.id
                        )
                    )
                )
        } else {
            GlanceModifier
                .fillMaxSize()
                .background(DarkSurface)
                .padding(14.dp)
        }

        Column(
            modifier = modifier
        ) {
            if (race == null) {
                Text(
                    text = "No upcoming race schedule",
                    style = TextStyle(color = ColorProvider(TextPrimary), fontSize = 13.sp)
                )
                return@Column
            }

            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                Text(text = race.flagEmoji, style = TextStyle(fontSize = 16.sp))
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = race.shortName.uppercase(),
                    style = TextStyle(
                        color = ColorProvider(AccentRed),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            val now = LocalDateTime.now()
            val nextSession = race.sessions.firstOrNull { it.status != SessionStatus.COMPLETED }
            if (nextSession != null) {
                val duration = Duration.between(now, nextSession.dateTime)
                if (!duration.isNegative) {
                    val days = duration.toDays()
                    val hours = duration.toHours() % 24
                    val minutes = duration.toMinutes() % 60
                    Text(
                        text = "Next: ${nextSession.name} in ${days}d ${hours}h ${minutes}m",
                        style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 10.sp)
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(8.dp))

            race.sessions.forEach { session ->
                SessionRowGlance(session, isNext = session == nextSession)
            }
        }
    }

    @Composable
    private fun SessionRowGlance(session: Session, isNext: Boolean) {
        val dayFormatter = DateTimeFormatter.ofPattern("EEE")
        val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val endTime = session.dateTime.plusMinutes(session.durationMinutes)

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Text(
                text = session.name.uppercase(),
                style = TextStyle(
                    color = ColorProvider(if (isNext) AccentRed else TextPrimary),
                    fontSize = 11.sp,
                    fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal
                ),
                modifier = GlanceModifier.width(90.dp)
            )
            Text(
                text = session.dateTime.format(dayFormatter).uppercase(),
                style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 10.sp),
                modifier = GlanceModifier.width(36.dp)
            )
            Text(
                text = "${session.dateTime.format(timeFormatter)}-${endTime.format(timeFormatter)}",
                style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 10.sp)
            )
        }
    }
}
