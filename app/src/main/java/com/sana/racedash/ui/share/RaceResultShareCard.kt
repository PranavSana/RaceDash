package com.sana.racedash.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.getTeamColor

/** The race outcome at a glance: the real top finishers in order, plus the fastest lap only when it is known. */
@Composable
fun RaceResultShareCard(data: RaceResultShareData) {
    ShareCardBase(accent = getTeamColor(data.podium.first().team)) {
        ShareHeader(kicker = data.kicker, title = data.raceName, subtitle = "Race result")
        Spacer(Modifier.height(8.dp))
        data.podium.forEach { PodiumRow(it) }
        data.fastestLap?.let {
            Spacer(Modifier.height(8.dp))
            ShareStat("Fastest lap", it)
        }
    }
}

@Composable
private fun PodiumRow(row: SharePodiumRow) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${row.position}", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = if (row.position == 1) 1f else 0.7f), modifier = Modifier.width(36.dp))
        Box(Modifier.width(3.dp).height(34.dp).background(getTeamColor(row.team)))
        Column(Modifier.padding(start = 12.dp)) {
            Text(row.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${row.code} · ${row.team}", fontSize = 12.sp, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
