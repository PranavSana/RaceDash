package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sana.racedash.community.LocalTracking
import com.sana.racedash.community.TrackingRaceRow
import com.sana.racedash.community.trackingRace
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*

@Composable
internal fun CircuitArchiveScreen(
    ref: String?, catalog: RaceCatalogRepository, current: CatalogSeason?, onBack: () -> Unit,
    onCircuit: (String) -> Unit, onRace: (String) -> Unit
) {
    val state by produceState<Result<List<ArchiveRace>>>(Result.Loading, ref, current?.season, current?.races?.count { it.completed }) {
        value = try {
            Result.Success(if (ref == null) catalog.archive() + current?.let(::archiveRaces).orEmpty()
                else catalog.circuitArchive(ref, current))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.Error("Couldn’t open this part of the archive.")
        }
    }
    val tracking = LocalTracking.current
    Column(Modifier.fillMaxSize()) {
        RDTopBar(if (ref == null) "Circuits" else "", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val result = state) {
                Result.Loading -> item { RDState("Loading circuits", "Opening the race archive.") }
                is Result.Error -> item { RDState("Circuit archive unavailable", result.message) }
                is Result.Success -> {
                    val rows = result.data
                    if (ref == null) {
                        val venues = rows.filter { it.circuitRef != null }.distinctBy { it.circuitRef }.sortedBy { it.circuit }
                        items(venues, key = { it.circuitRef.orEmpty() }) { venue ->
                            PillButton(venue.circuit, { onCircuit(requireNotNull(venue.circuitRef)) }, Modifier.fillMaxWidth(), primary = false)
                        }
                    } else {
                        val latest = rows.firstOrNull()
                        if (latest == null) item { RDState("No editions found", "Published Grands Prix appear here.") }
                        else {
                            item {
                                RDDisplay(latest.circuit, size = 32)
                                RDLabel(listOf(latest.country, "${rows.last().identity.season}–${latest.identity.season}")
                                    .filter { it.isNotBlank() }.joinToString(" · "))
                                latest.circuitType.takeIf { it.isNotBlank() }?.let {
                                    Caption(it.removePrefix("Temporary - ") + " circuit")
                                }
                                latest.outlineKey?.let { RDCircuit(it, Modifier.fillMaxWidth().height(160.dp)) }
                                Caption(plural(rows.size, "Grand Prix", "Grands Prix"))
                                tracking?.snapshot?.let { snapshot ->
                                    val watched = rows.count { it.id in snapshot.byRace }
                                    Caption("You’ve watched $watched of ${rows.size}")
                                }
                                val safe = rows.filterNot { tracking?.obscured(it.id, protectUnknown = false) == true }
                                if (safe.size == rows.size) {
                                    val driver = mostFrequent(rows.flatMap { race -> race.winners.map { it.second } })
                                    val team = mostFrequent(rows.flatMap { it.winningConstructors })
                                    driver?.let { Text("Most wins · ${it.key} (${it.value})", color = RD.ink) }
                                    team?.let { Caption("Most constructor wins · ${it.key} (${it.value})", maxLines = 2) }
                                }
                            }
                            items(rows, key = { it.id }) { row ->
                                TrackingRaceRow(row.id, row.trackingRace(), row.identity.season.toString(),
                                    onClick = { onRace(row.id) })
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun mostFrequent(names: List<String>) =
    names.filter { it.isNotBlank() }.groupingBy { it }.eachCount().maxByOrNull { it.value }
