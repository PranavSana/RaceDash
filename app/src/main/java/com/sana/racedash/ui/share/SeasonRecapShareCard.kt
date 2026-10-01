package com.sana.racedash.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.sana.racedash.data.SeasonRecapData
import com.sana.racedash.ui.theme.getTeamColorById

@Composable
fun SeasonRecapShareCard(recap: SeasonRecapData) {
    val leaderColor = getTeamColorById(recap.leaderConstructorId)

    Box(
        modifier = Modifier
            .width(340.dp)
            .height(520.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(leaderColor.copy(alpha = 0.5f), Color(0xFF0D0F12))
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "2026 SEASON RECAP",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.6f),
                letterSpacing = 1.sp
            )
            Text(
                text = "Round ${recap.completedRounds}/${recap.totalRounds}",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Spacer(Modifier.height(24.dp))

            RecapStatBlock(
                label = "CHAMPIONSHIP LEADER",
                primary = recap.leaderName,
                secondary = "${recap.leaderTeam} · ${recap.leaderPoints} PTS",
                accent = leaderColor,
                extra = if (recap.pointsGapToSecond > 0) "+${recap.pointsGapToSecond} pts ahead" else null
            )

            Spacer(Modifier.height(20.dp))

            RecapStatBlock(
                label = "MOST WINS",
                primary = recap.mostWinsDriverName,
                secondary = "${recap.mostWinsCount} race win${if (recap.mostWinsCount == 1) "" else "s"}",
                accent = Color(0xFFFFD700)
            )

            Spacer(Modifier.height(20.dp))

            RecapStatBlock(
                label = "BIGGEST MOVER",
                primary = recap.biggestMoverDriverName,
                secondary = if (recap.biggestMoverPositionsGained > 0)
                    "+${recap.biggestMoverPositionsGained} positions gained this season"
                else "No standout mover yet",
                accent = Color(0xFF4CAF50)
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

@Composable
private fun RecapStatBlock(
    label: String,
    primary: String,
    secondary: String,
    accent: Color,
    extra: String? = null
) {
    Column {
        Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent, letterSpacing = 1.sp)
        Spacer(Modifier.height(4.dp))
        Text(text = primary, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(text = secondary, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
        if (extra != null) {
            Text(text = extra, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accent)
        }
    }
}
