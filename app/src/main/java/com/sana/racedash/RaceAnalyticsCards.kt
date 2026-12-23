package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import java.util.Locale

@Composable
internal fun PenaltyDigestCard(digest: PenaltyDigest) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    RDCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            RDLabel("Penalties and track limits")
            Caption("${plural(digest.timePenalties, "time penalty", "time penalties")} · ${plural(digest.lapDeletions, "lap deletion")}", maxLines = 3)
            if (digest.events.isNotEmpty()) {
                TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) { Text(if (expanded) "Hide decisions" else "Show decisions") }
                if (expanded) digest.events.forEach { event ->
                    RaceIncidentRow(RaceControlIncident(event.lap ?: 0, event.kind, "", event.message))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QualifyingDeepDive(analysis: QualifyingAnalysis) {
    val phases = analysis.phaseLaps.map { it.phase }.distinct().sorted()
    var selectedPhase by rememberSaveable { mutableIntStateOf(phases.lastOrNull() ?: 3) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    RDCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RDLabel("Qualifying")
            val weather = listOfNotNull(analysis.trackTemperature?.let { "Track up to ${it}°C" },
                analysis.wasWet?.let { if (it) "Rain recorded" else "No rain recorded" })
            if (weather.isNotEmpty()) Caption(weather.joinToString(" · "), maxLines = 3)
            if (analysis.poleSectors.isNotEmpty()) {
                Caption("Pole lap by mini-sector. Purple is the fastest of anyone, green a personal best.", maxLines = 3)
                analysis.poleSectors.forEach { sector ->
                    Row(Modifier.fillMaxWidth().semantics {
                        contentDescription = "Sector ${sector.sector}: ${sector.segments.count { it == 2051 }} purple, ${sector.segments.count { it == 2049 }} green"
                    }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        sector.segments.forEach { value ->
                            val color = when (value) {
                                2051 -> RD.fastest
                                2049 -> RD.gain
                                else -> RD.hair
                            }
                            Box(Modifier.weight(1f).height(5.dp).background(color, RoundedCornerShape(2.dp)))
                        }
                    }
                }
            }
            if (phases.isNotEmpty() || analysis.speedTraces.isNotEmpty() || analysis.sectorBests.isNotEmpty()) {
                TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) { Text(if (expanded) "Hide lap analysis" else "See lap analysis") }
            }
            if (!expanded) return@Column
            if (phases.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    phases.forEach { phase ->
                        PillButton("Q$phase", { selectedPhase = phase }, selected = selectedPhase == phase,
                            primary = selectedPhase == phase)
                    }
                }
                Caption("Sector gaps are to the pole sitter's best lap in each phase", maxLines = 3)
                val laps = analysis.phaseLaps.filter { it.phase == selectedPhase }.sortedBy { it.duration }
                StatTable(listOf("Driver", "Lap", "S1", "S2", "S3"), laps.map { lap ->
                    listOf(lap.driverCode, lapLabel(lap.duration)) + (1..3).map { n -> lap.sectors.firstOrNull { it.sector == n }?.let { String.format(Locale.ROOT, "%+.3f", it.seconds) } ?: "—" }
                })
            }
            if (analysis.sectorBests.isNotEmpty()) {
                RDLabel("Sector bests and ideal lap", Modifier.padding(top = 10.dp))
                SectorBestsCard(analysis.sectorBests, framed = false)
            }
            if (analysis.topSpeeds.isNotEmpty()) {
                RDLabel("Qualifying top speeds", Modifier.padding(top = 10.dp))
                TopSpeedsCard(analysis.topSpeeds, framed = false)
            }
            if (analysis.speedTraces.isNotEmpty()) {
                var metres by remember { mutableStateOf<Float?>(null) }
                val colours = chartSlots
                fun lines(value: (SpeedSample) -> Float?) = analysis.speedTraces.take(colours.size).mapIndexed { i, trace ->
                    ChartSeries(trace.driverCode, colours[i], trace.points.map { ChartPoint(it.metres.toFloat(), value(it)) }) }
                RDLabel("Fastest laps · speed", Modifier.padding(top = 8.dp))
                RDChart(lines { it.speed }, "Speed versus distance", { "%.1f km".fmt(it / 1000) }, { "${it.toInt()}" }, xTitle = { "${it.toInt()} m" },
                    value = { _, p -> p.y?.let { "%.0f km/h".fmt(it) } ?: "—" }, noun = "sample", cursor = metres, onCursor = { metres = it })
                if (analysis.speedTraces.any { trace -> trace.points.any { it.throttle != null } }) {
                    RDLabel("Fastest laps · throttle", Modifier.padding(top = 8.dp))
                    RDChart(lines { it.throttle }, "Throttle versus distance", { "%.1f km".fmt(it / 1000) }, { "${it.toInt()}%" }, xTitle = { "${it.toInt()} m" },
                        yRange = 0f..100f, yTicks = listOf(0f, 50f, 100f), noun = "sample", height = 130.dp, cursor = metres, onCursor = { metres = it })
                }
            }
        }
    }
}

@Composable
internal fun PracticePaceCard(pace: PracticePace) {
    RDCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RDLabel("Race pace preview")
            Caption("${pace.session} · median of six or more consecutive non-pit laps. Fuel loads are unknown.", maxLines = 4)
            StatTable(listOf("Driver", "Median", "Laps", "Tyre"), pace.drivers.map { row ->
                listOf(row.driverCode, lapLabel(row.medianSeconds), row.laps.toString(), row.compound.lowercase().replaceFirstChar { it.uppercase() }.ifBlank { "—" })
            })
        }
    }
}
