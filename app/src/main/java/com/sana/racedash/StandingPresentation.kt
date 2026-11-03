package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.components.*
import java.math.BigDecimal

private fun standingPoints(raw: String?): BigDecimal? = raw?.trim()?.replace(",", "")?.toBigDecimalOrNull()

internal fun standingPointsLabel(raw: String?): String =
    standingPoints(raw)?.stripTrailingZeros()?.toPlainString() ?: "—"

internal fun standingGapLabel(points: String?, leaderPoints: String?): String? {
    val value = standingPoints(points) ?: return null
    val leader = standingPoints(leaderPoints) ?: return null
    val gap = leader - value
    return when {
        gap.signum() < 0 -> null
        gap.signum() == 0 -> "Level on points"
        else -> "${gap.stripTrailingZeros().toPlainString()} behind"
    }
}

@Composable
internal fun StandingsHeading(title: String, context: String) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) {
        Text(context, color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
        Text(title, Modifier.padding(top = 6.dp).semantics { heading() },
            color = RD.ink, style = MaterialTheme.typography.headlineLarge)
    }
}

@Composable
internal fun StandingsState(title: String, detail: String, loading: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 20.dp), color = RD.ink, trackColor = RD.hair)
        Text(title, color = RD.ink, style = MaterialTheme.typography.titleLarge)
        Text(detail, Modifier.padding(top = 8.dp), color = RD.secondary, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun StandingRank(position: Int) {
    val width = with(LocalDensity.current) { MaterialTheme.typography.titleLarge.fontSize.toDp() * 2.5f }
    Text(if (position > 0) position.toString().padStart(2, '0') else "—",
        Modifier.width(width).clearAndSetSemantics { contentDescription = if (position > 0) "Position $position" else "Position unavailable" },
        color = if (position == 1) RD.ink else RD.secondary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = if (position == 1) FontWeight.Bold else FontWeight.Medium)
}

@Composable
internal fun StandingPoints(points: String, context: String? = null) {
    val width = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.toDp() * 5.5f }
    Column(Modifier.widthIn(min = width), horizontalAlignment = Alignment.End) {
        Text(points, color = RD.ink, style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.clearAndSetSemantics { contentDescription = if (points == "—") "Points unavailable" else "$points points" })
        Text(context ?: "Points", color = RD.secondary, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun DriverStandingRow(
    standing: DashboardStanding,
    headshots: List<String>,
    teamColor: Color,
    points: String,
    gap: String? = null,
    onClick: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth / LocalDensity.current.fontScale < 300.dp
        Row(Modifier.fillMaxWidth()
            .background(if (standing.position == 1) RD.ink.copy(alpha = .035f) else Color.Transparent)
            .combinedClickable(role = Role.Button, onClickLabel = "Open driver profile", onClick = rememberHapticClick(onClick = onClick),
                onLongClickLabel = if (onShare != null) "Share driver standing" else null, onLongClick = onShare)
            .heightIn(min = 80.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            StandingRank(standing.position)
            Box(Modifier.width(3.dp).height(32.dp).background(readableTeamColor(teamColor)))
            if (!compact) RDPortrait(headshots, standing.driverCode, teamColor,
                Modifier.padding(start = 10.dp).size(40.dp).clearAndSetSemantics {})
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("${standing.firstName} ${standing.lastName}".trim(), color = RD.ink, style = MaterialTheme.typography.titleMedium)
                Text(standing.constructorName, Modifier.padding(top = 3.dp), color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                if (compact) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) { StandingPoints(points, gap) }
                }
            }
            if (!compact) StandingPoints(points, gap)
        }
    }
    HorizontalDivider(color = RD.hair)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChampionshipSummary(position: Int, points: String) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(if (position > 0) "P$position" else "—", color = RD.ink, style = MaterialTheme.typography.headlineMedium)
            Text("Championship", color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
        }
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(points, color = RD.ink, style = MaterialTheme.typography.headlineMedium)
            Text(if (points == "—") "Points unavailable" else "Points", color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
