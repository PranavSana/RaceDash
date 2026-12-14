package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.DriverProfile
import com.sana.racedash.ui.components.Caption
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


internal fun pointsWithUnit(raw: String): String = when (val points = standingPointsLabel(raw)) {
    "—" -> "Points pending"
    "1" -> "1 point"
    else -> "$points points"
}

internal fun DriverProfile?.teamColorOrDefault(team: String): Color {
    val brand = ConstructorBrand.resolve(team)
    if (this != null && ConstructorBrand.resolve(teamName).id == brand.id) {
        teamColour.trim().removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)
            ?.let { return Color((0xFF000000 or it).toInt()) }
    }
    return brand.color
}

@Composable
internal fun TeamCaption(name: String, color: Color, details: List<String> = emptyList()) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 14.dp).background(color))
        Caption((listOf(name) + details).filter(String::isNotBlank).joinToString(" · "),
            Modifier.padding(start = 6.dp), maxLines = 3)
    }
}
