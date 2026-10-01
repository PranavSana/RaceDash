package com.sana.racedash.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sana.racedash.SessionStatus
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.ui.theme.DarkSurface
import com.sana.racedash.ui.theme.TextPrimary

class SeasonProgressWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val races = FirebaseRepository().getCalendarOnce()
        provideContent {
            SeasonProgressContent(races)
        }
    }

    @Composable
    private fun SeasonProgressContent(races: List<com.sana.racedash.Race>) {
        val total = races.size
        val completed = races.count { it.status == SessionStatus.COMPLETED }
        val percent = if (total > 0) (completed * 100 / total) else 0

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(DarkSurface)
                .padding(14.dp)
                .clickable(
                    actionStartActivity<com.sana.racedash.MainActivity>(
                        parameters = actionParametersOf(WIDGET_DESTINATION_KEY to "home")
                    )
                )
        ) {
            Text(
                text = "SEASON PROGRESS",
                style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            )
            Spacer(modifier = GlanceModifier.height(8.dp))

            // Dot grid — 6 dots per row
            val chunks = races.indices.chunked(6)
            chunks.forEach { rowIndices ->
                Row(modifier = GlanceModifier.padding(bottom = 4.dp)) {
                    rowIndices.forEach { idx ->
                        val isDone = races[idx].status == SessionStatus.COMPLETED
                        Box(
                            modifier = GlanceModifier
                                .size(10.dp)
                                .background(if (isDone) Color(0xFF43B02A) else Color(0xFF3A3D42))
                                .cornerRadius(5.dp)
                        ) {}
                        Spacer(modifier = GlanceModifier.width(5.dp))
                    }
                }
            }

            Spacer(modifier = GlanceModifier.height(6.dp))

            Text(
                text = "$percent%",
                style = TextStyle(color = ColorProvider(TextPrimary), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            )
            Text(
                text = "$completed/$total Grand Prix Completed",
                style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 10.sp)
            )
        }
    }
}
