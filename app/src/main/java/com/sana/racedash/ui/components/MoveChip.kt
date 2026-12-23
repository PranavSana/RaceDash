package com.sana.racedash.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Championship places gained (▲, green) or lost (▼, red) at the latest round; nothing when unchanged/unknown. */
@Composable
fun MoveChip(change: Int) {
    if (change == 0) return
    Text(
        text = if (change > 0) "▲$change" else "▼${-change}",
        color = if (change > 0) RD.gain else RD.loss,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold
    )
}
