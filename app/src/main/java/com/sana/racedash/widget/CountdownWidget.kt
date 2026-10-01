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
import com.sana.racedash.widget.WIDGET_DESTINATION_KEY
import com.sana.racedash.widget.WIDGET_RACE_ID_KEY
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.ui.theme.AccentRed
import com.sana.racedash.ui.theme.DarkSurface
import com.sana.racedash.ui.theme.TextPrimary
import java.time.Duration
import java.time.LocalDateTime

class CountdownWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val race = FirebaseRepository().getNextRaceOnce()
        provideContent {
            CountdownWidgetContent(race)
        }
    }

    @Composable
    private fun CountdownWidgetContent(race: com.sana.racedash.Race?) {
        val modifier = if (race != null) {
            GlanceModifier
                .fillMaxSize()
                .background(DarkSurface)
                .padding(16.dp)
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
                .padding(16.dp)
        }

        Column(
            modifier = modifier,
            verticalAlignment = Alignment.Vertical.CenterVertically,
            horizontalAlignment = Alignment.Horizontal.Start
        ) {
            if (race == null) {
                Text(
                    text = "No upcoming race",
                    style = TextStyle(color = ColorProvider(TextPrimary), fontSize = 14.sp)
                )
                return@Column
            }

            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                Text(
                    text = race.flagEmoji,
                    style = TextStyle(fontSize = 20.sp)
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = race.shortName.uppercase(),
                    style = TextStyle(
                        color = ColorProvider(AccentRed),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            Spacer(modifier = GlanceModifier.height(8.dp))

            val now = LocalDateTime.now()
            val duration = Duration.between(now, race.raceDateTime)
            val isPast = duration.isNegative
            val safeDuration = if (isPast) Duration.ZERO else duration
            val days = safeDuration.toDays()
            val hours = safeDuration.toHours() % 24
            val minutes = safeDuration.toMinutes() % 60

            if (isPast) {
                Text(
                    text = "LIGHTS OUT",
                    style = TextStyle(
                        color = ColorProvider(TextPrimary),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            } else {
                Row(verticalAlignment = Alignment.Vertical.Bottom) {
                    CountdownUnitGlance(days.toString(), "D")
                    Spacer(modifier = GlanceModifier.width(10.dp))
                    CountdownUnitGlance(hours.toString(), "H")
                    Spacer(modifier = GlanceModifier.width(10.dp))
                    CountdownUnitGlance(minutes.toString(), "M")
                }
            }

            Spacer(modifier = GlanceModifier.height(6.dp))

            Text(
                text = race.circuitName,
                style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 11.sp)
            )
        }
    }

    @Composable
    private fun CountdownUnitGlance(value: String, label: String) {
        Column(horizontalAlignment = Alignment.Horizontal.CenterHorizontally) {
            Text(
                text = value,
                style = TextStyle(
                    color = ColorProvider(TextPrimary),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Text(
                text = label,
                style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 10.sp)
            )
        }
    }
}
