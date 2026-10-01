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
import com.sana.racedash.Team
import com.sana.racedash.data.ConstructorStanding

@Composable
fun ConstructorShareCard(team: Team, standing: ConstructorStanding?) {
    val posColor = when (standing?.position) {
        1 -> Color(0xFFFFD700); 2 -> Color(0xFFC0C0C0); 3 -> Color(0xFFCD7F32)
        else -> Color.White
    }

    Box(
        modifier = Modifier
            .width(320.dp)
            .height(420.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(team.color.copy(alpha = 0.55f), Color(0xFF0D0F12))
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = team.nationalityFlag, fontSize = 22.sp)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = "CONSTRUCTORS' CHAMPIONSHIP",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                    Text(
                        text = "2026 SEASON",
                        fontSize = 9.sp,
                        color = Color.White.copy(alpha = 0.5f)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = if (standing != null) "P${standing.position}" else "—",
                fontSize = 64.sp,
                fontWeight = FontWeight.Black,
                color = posColor
            )

            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = team.shortName,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                if (team.championships > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${team.championships}✕ Champions",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFD700)
                    )
                }
            }
            Text(
                text = team.powerUnit,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.7f)
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = "${standing?.points ?: "0"} PTS",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF4CAF50)
            )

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
