package com.sana.racedash.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.RaceRecapData
import com.sana.racedash.getTeamColor

@Composable
fun RaceRecapShareCard(recap: RaceRecapData) {
    val teamColor = getTeamColor(recap.winnerTeam)

    Box(
        modifier = Modifier
            .width(320.dp)
            .height(460.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(teamColor.copy(alpha = 0.55f), Color(0xFF0D0F12))
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = recap.race.flagEmoji, fontSize = 22.sp)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = recap.race.shortName.uppercase(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "RACE RECAP · ROUND ${recap.race.round}",
                        fontSize = 9.sp,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "🏆 WINNER",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFFD700),
                letterSpacing = 1.sp
            )
            Text(
                text = recap.winnerName,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = recap.winnerTeam,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.7f)
            )

            Spacer(Modifier.height(16.dp))

            RecapRow(label = "⚡ FASTEST LAP", value = "${recap.fastestLapDriver} · ${recap.fastestLapTime}")
            if (recap.biggestMoverGain > 0) {
                RecapRow(label = "📈 BIGGEST MOVER", value = "${recap.biggestMoverName} +${recap.biggestMoverGain}")
            }
            if (recap.totalOvertakes > 0) {
                RecapRow(label = "🔄 OVERTAKES", value = "${recap.totalOvertakes} total")
            }
            if (recap.incidentCount > 0) {
                RecapRow(label = "🚨 INCIDENTS", value = "${recap.incidentCount} flagged moments")
            }
            if (recap.maxTrackTemp > 0) {
                RecapRow(
                    label = if (recap.wasWetRace) "🌧️ CONDITIONS" else "☀️ CONDITIONS",
                    value = "${if (recap.wasWetRace) "Wet" else "Dry"} · ${"%.0f".format(recap.maxTrackTemp)}°C track"
                )
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = "🏁 RaceDash",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun RecapRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(text = label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f), letterSpacing = 0.5.sp)
        Text(text = value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}
