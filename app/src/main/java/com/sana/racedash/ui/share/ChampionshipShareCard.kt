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

/** A snapshot, not a table: the top three with official points. */
@Composable
fun ChampionshipShareCard(data: ChampionshipShareData) {
    ShareCardBase(accent = getTeamColor(data.rows.first().team)) {
        ShareHeader(kicker = "${data.season} Formula 1", title = data.title)
        Spacer(Modifier.height(8.dp))
        data.rows.forEach { Standing(it) }
        data.footer?.let { Text(it.uppercase(), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1, modifier = Modifier.padding(top = 12.dp)) }
    }
}

@Composable
private fun Standing(row: ChampionshipRow) {
    Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${row.position}", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = if (row.position == 1) 1f else 0.7f), modifier = Modifier.width(36.dp))
        Box(Modifier.width(3.dp).height(36.dp).background(getTeamColor(row.team)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(row.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(row.team, fontSize = 12.sp, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(row.points, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            row.gap?.let { Text(it, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1) }
        }
    }
}
