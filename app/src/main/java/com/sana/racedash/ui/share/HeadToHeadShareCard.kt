package com.sana.racedash.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.H2HSide
import com.sana.racedash.getTeamColor

/** Two drivers, one season. Values come straight from the H2H comparison; unavailable ones read "—", never 0. */
@Composable
fun HeadToHeadShareCard(data: HeadToHeadShareData) {
    val leftColor = getTeamColor(data.left.team.orEmpty())
    val rightColor = getTeamColor(data.right.team.orEmpty())
    ShareCardBase(accent = leftColor, accentRight = rightColor) {
        Text("HEAD TO HEAD · ${data.season}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            Side(data.left, leftColor, Alignment.Start, TextAlign.Start, Modifier.weight(1f))
            Side(data.right, rightColor, Alignment.End, TextAlign.End, Modifier.weight(1f))
        }
        data.raceScore?.let { (l, r) ->
            Column(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$l — $r", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                data.raceScoreCaption?.let { Text(it.uppercase(), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1) }
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
        data.metrics.forEach { Metric(it) }
    }
}

@Composable
private fun Side(side: ShareSide, color: Color, align: Alignment.Horizontal, textAlign: TextAlign, modifier: Modifier) {
    Column(modifier, horizontalAlignment = align) {
        Text(side.code, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        Box(Modifier.padding(vertical = 4.dp).width(28.dp).height(3.dp).background(color)) // team colour as a quiet marker, not text
        // One line keeps the card height deterministic however long a name is.
        Text(side.name, fontSize = 13.sp, color = Color.White.copy(alpha = 0.85f), textAlign = textAlign, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Metric(m: ShareMetric) {
    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), Alignment.CenterStart) { Value(m.left, m.better == H2HSide.LEFT) }
        Text(m.label.uppercase(), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1.6f))
        Box(Modifier.weight(1f), Alignment.CenterEnd) { Value(m.right, m.better == H2HSide.RIGHT) }
    }
}

/** The leading side is bold and fully white; everything else steps down. No red/green. */
@Composable
private fun Value(text: String?, leads: Boolean) {
    when {
        text == null -> Text("—", fontSize = 17.sp, color = Color.White.copy(alpha = 0.45f))
        leads -> Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        else -> Text(text, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.72f), maxLines = 1)
    }
}
