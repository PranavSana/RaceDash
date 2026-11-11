package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.TelemetryData
import com.sana.racedash.ui.components.Caption
import com.sana.racedash.ui.components.RD
import com.sana.racedash.ui.components.RDCard
import com.sana.racedash.ui.components.RDLabel
import com.sana.racedash.ui.components.ResultDriverIdentity
import com.sana.racedash.ui.components.rememberHapticClick

/** Racing numbers are only known from telemetry rows (stints / pit stops); absent for races without telemetry. */
internal fun driverNumbers(telemetry: TelemetryData): Map<String, String> =
    (telemetry.stints.map { it.driverCode to it.driverNumber } + telemetry.pitStops.map { it.driverCode to it.driverNumber })
        .filter { it.first.isNotBlank() && it.second.isNotBlank() }.toMap()

private const val FRONT_ROWS = 4

/**
 * "Starting grid" block for Race detail → Results, sitting directly above the classification.
 * Collapsed it shows the front two rows; the toggle reveals the whole published grid.
 */
internal fun LazyListScope.startingGridItems(grid: StartingGrid, numbers: Map<String, String>, expanded: Boolean, onToggle: () -> Unit) {
    item(key = "grid-header", contentType = "grid-header") {
        Column(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
            RDLabel("Starting grid")
            Caption(
                if (grid.published == 0) "No official grid published for this race"
                else "Official grid position · ${grid.published} of ${grid.rows.size} drivers published",
                Modifier.padding(top = 4.dp), maxLines = 2
            )
            if (grid.duplicateSlots.isNotEmpty()) Caption("Some grid slots are shared in the source data", Modifier.padding(top = 2.dp), maxLines = 2)
        }
    }
    if (grid.rows.isEmpty()) return
    val shown = if (expanded) grid.rows else grid.rows.take(FRONT_ROWS)
    item(key = "grid-card", contentType = "grid-card") {
        RDCard(Modifier.fillMaxWidth()) {
            shown.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = RD.hair)
                GridRowView(row, numbers[row.driverCode])
            }
        }
    }
    if (grid.rows.size > FRONT_ROWS) item(key = "grid-toggle", contentType = "grid-toggle") {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics { stateDescription = if (expanded) "Full grid shown" else "Front of the grid shown" }
                .clickable(role = Role.Button, onClick = rememberHapticClick(onClick = onToggle)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (expanded) "Show less" else "Show full grid (${grid.rows.size})", color = RD.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
    item(key = "grid-gap", contentType = "grid-gap") { Spacer(Modifier.height(16.dp)) }
}

@Composable
private fun GridRowView(row: GridRow, number: String?) {
    val slotText = row.slot?.let { "P$it" } ?: "—"
    val finish = when {
        row.finishPosition <= 0 -> row.status.takeIf { it != "Finished" }.orEmpty()
        row.placesGained == null -> if (row.status == "Finished") "Finished P${row.finishPosition}" else row.status
        row.placesGained > 0 -> "Finished P${row.finishPosition} ▲${row.placesGained}"
        row.placesGained < 0 -> "Finished P${row.finishPosition} ▼${-row.placesGained}"
        else -> "Finished P${row.finishPosition}"
    }
    val spoken = buildString {
        append(row.slot?.let { "Grid position $it" } ?: "No grid position published")
        append(", ${row.driverName.ifBlank { row.driverCode }}")
        number?.let { append(", number $it") }
        if (row.team.isNotBlank()) append(", ${row.team}")
        if (finish.isNotBlank()) append(", $finish")
    }
    val teamColor = getTeamColor(row.team)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(slotText, Modifier.width(34.dp), color = if (row.slot == null) RD.tertiary else RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.width(3.dp).height(30.dp).background(teamColor))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            ResultDriverIdentity(row.driverCode.ifBlank { "—" }, row.driverName, teamColor)
            Text(
                listOfNotNull(number?.let { "#$it" }, row.team.takeIf { it.isNotBlank() }).joinToString("  ·  "),
                color = RD.secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (finish.isNotBlank()) Text(finish, color = RD.secondary, fontSize = 11.sp, maxLines = 1)
    }
}
