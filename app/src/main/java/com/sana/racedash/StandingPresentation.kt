package com.sana.racedash

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import com.sana.racedash.ui.components.RD
import java.math.BigDecimal

private fun standingPoints(raw: String?): BigDecimal? = raw?.trim()?.replace(",", "")?.toBigDecimalOrNull()

internal fun standingPointsLabel(raw: String?): String =
    standingPoints(raw)?.stripTrailingZeros()?.toPlainString() ?: "—"

@Composable
internal fun StandingRank(position: Int) {
    val width = with(LocalDensity.current) { MaterialTheme.typography.titleLarge.fontSize.toDp() * 2.5f }
    Text(if (position > 0) position.toString().padStart(2, '0') else "—",
        Modifier.width(width).clearAndSetSemantics { contentDescription = if (position > 0) "Position $position" else "Position unavailable" },
        color = if (position == 1) RD.ink else RD.secondary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = if (position == 1) FontWeight.Bold else FontWeight.Medium)
}
