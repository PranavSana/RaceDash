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
import com.sana.racedash.Race
import com.sana.racedash.data.RaceResult
import com.sana.racedash.getTeamColor

@Composable
fun RaceResultShareCard(
    race: Race,
    result: RaceResult,
    points: Int,
    hasFastestLapBonus: Boolean
) {
    val teamColor = getTeamColor(result.team)
    val posColor = when (result.position) {
        1 -> Color(0xFFFFD700)
        2 -> Color(0xFFC0C0C0)
        3 -> Color(0xFFCD7F32)
        else -> Color.White
    }

    Box(
        modifier = Modifier
            .width(320.dp)
            .height(420.dp)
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
                Text(text = race.flagEmoji, fontSize = 22.sp)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = race.shortName.uppercase(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "2026 SEASON • ROUND ${race.round}",
                        fontSize = 9.sp,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = "P${result.position}",
                fontSize = 64.sp,
                fontWeight = FontWeight.Black,
                color = posColor
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = result.driverName,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = result.team,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.7f)
            )

            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${points} PTS",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF4CAF50)
                )
                if (hasFastestLapBonus) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "⚡ Fastest Lap",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFAB20FD)
                    )
                }
                if (result.status == "DNF") {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "DNF",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE10600)
                    )
                }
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
