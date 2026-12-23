package com.sana.racedash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.community.LocalTracking
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*

/** One circuit across every season it hosted. */
internal data class CircuitSummary(val ref: String, val name: String, val country: String, val races: Int, val from: Int, val to: Int, val outline: String?)

internal fun circuitSummaries(races: List<ArchiveRace>): List<CircuitSummary> = races.filter { it.circuitRef != null }.distinctBy { it.id }
    .groupBy { it.circuitRef.orEmpty() }.map { (ref, editions) ->
        val latest = editions.maxBy { it.date }
        // A Grand Prix can be hosted outside its own country (Bahrain at Sepang, 2026), so the usual country names the place.
        val country = mostFrequent(editions.map { it.country })?.key.orEmpty()
        CircuitSummary(ref, latest.circuit, country, editions.count { it.completed }, editions.minOf { it.identity.season }, latest.identity.season,
            editions.filter { it.outlineKey != null }.maxByOrNull { it.date }?.outlineKey)
    }.sortedBy { it.name }

@Composable
internal fun CircuitArchiveScreen(
    ref: String?, catalog: RaceCatalogRepository, current: CatalogSeason?, onBack: () -> Unit,
    onCircuit: (String) -> Unit, onRace: (String) -> Unit
) {
    val state by produceState<Result<List<ArchiveRace>>>(Result.Loading, ref, current?.season, current?.races?.count { it.completed }) {
        value = try {
            Result.Success(if (ref == null) (catalog.archive() + catalog.modernSeasons().flatMap(::archiveRaces) + current?.let(::archiveRaces).orEmpty()).filter { it.completed || it.identity.season == current?.season }
                else catalog.circuitArchive(ref, current))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.Error("Couldn’t open this part of the archive.")
        }
    }
    val tracking = LocalTracking.current
    Column(Modifier.fillMaxSize()) {
        RDTopBar(if (ref == null) "Circuits" else "Circuit", onBack)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp)) {
            when (val result = state) {
                Result.Loading -> item { RDState("Loading circuits", "Opening the race archive.") }
                is Result.Error -> item { RDState("Circuit archive unavailable", result.message) }
                is Result.Success -> if (ref == null) {
                    val (active, past) = circuitSummaries(result.data).partition { it.to == current?.season }
                    listOf("On the ${current?.season} calendar" to active, "Past circuits" to past).filter { it.second.isNotEmpty() }.forEach { (title, circuits) ->
                        item(key = title) { Text(title, Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() }, color = RD.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
                        items(circuits, key = { it.ref }) { CircuitRow(it) { onCircuit(it.ref) } }
                    }
                } else circuitEditions(result.data, tracking?.let { model -> { id -> model.obscured(id, protectUnknown = false) } } ?: { false },
                    tracking?.snapshot?.let { snapshot -> result.data.count { it.id in snapshot.byRace } }, onRace)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.circuitEditions(rows: List<ArchiveRace>, hidden: (String) -> Boolean, watched: Int?, onRace: (String) -> Unit) {
    val latest = rows.firstOrNull()
    if (latest == null) { item { RDState("No editions found", "Published Grands Prix appear here.") }; return }
    item(key = "circuit") {
        RDLabel(listOf(mostFrequent(rows.map { it.country })?.key.orEmpty(), "${rows.last().identity.season}–${latest.identity.season}").filter { it.isNotBlank() }.joinToString(" · "))
        RDDisplay(latest.circuit, Modifier.padding(top = 8.dp), size = 32)
        rows.firstNotNullOfOrNull { it.outlineKey }?.let { RDCircuit(it, Modifier.fillMaxWidth().padding(top = 14.dp).height(190.dp), results = true) }
        val facts = buildList {
            add("Grands Prix" to rows.size.toString())
            latest.circuitType.takeIf { it.isNotBlank() }?.let { add("Track type" to it.removePrefix("Temporary - ")) }
            // A total would give away a result the fan is still avoiding.
            if (rows.none { hidden(it.id) }) {
                mostFrequent(rows.flatMap { race -> race.winners.map { it.second } })?.let { add("Most wins" to "${it.key} (${it.value})") }
                mostFrequent(rows.flatMap { it.winningConstructors })?.let { add("Top team" to "${it.key} (${it.value})") }
            }
            watched?.let { add("You’ve watched" to "$it of ${rows.size}") }
        }
        Column(Modifier.padding(top = 10.dp)) {
            facts.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(label, color = RD.secondary, fontSize = 14.sp)
                    Text(value, Modifier.weight(1f), color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                HorizontalDivider(color = RD.hair)
            }
        }
        Text("Every edition", Modifier.padding(top = 24.dp, bottom = 4.dp).semantics { heading() }, color = RD.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
    items(rows, key = { it.id }) { row ->
        val winner = row.winners.map { it.second }.filter { it.isNotBlank() }.joinToString(" / ").takeUnless { hidden(row.id) || it.isBlank() }
        ArchiveRow({ onRace(row.id) }, leading = {
            Text(row.identity.season.toString(), Modifier.width(52.dp), color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }, title = winner ?: row.name, detail = if (winner != null) listOfNotNull(row.name, row.winningConstructors.firstOrNull { it.isNotBlank() }).joinToString(" · ") else "Round ${row.identity.round}")
    }
}

@Composable
private fun CircuitRow(circuit: CircuitSummary, onClick: () -> Unit) = ArchiveRow(onClick, leading = {
    Box(Modifier.size(52.dp, 40.dp).clearAndSetSemantics {}, Alignment.Center) {
        if (circuit.outline != null) RDCircuit(circuit.outline, Modifier.fillMaxSize()) else Icon(Icons.Outlined.Flag, null, Modifier.size(22.dp), tint = RD.tertiary)
    }
}, title = circuit.name, detail = listOf(circuit.country, if (circuit.from == circuit.to) "${circuit.from}" else "${circuit.from}–${circuit.to}", plural(circuit.races, "race")).filter { it.isNotBlank() }.joinToString(" · "))

@Composable
private fun ArchiveRow(onClick: () -> Unit, leading: @Composable () -> Unit, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = rememberHapticClick(onClick = onClick)).heightIn(min = 64.dp).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Caption(detail, maxLines = 2)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = RD.tertiary)
    }
    HorizontalDivider(color = RD.hair)
}

private fun mostFrequent(names: List<String>) =
    names.filter { it.isNotBlank() }.groupingBy { it }.eachCount().maxByOrNull { it.value }
