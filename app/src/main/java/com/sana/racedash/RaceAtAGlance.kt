package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.RaceRecapData
import com.sana.racedash.ui.components.RD
import com.sana.racedash.ui.components.RDLabel

@Composable
internal fun RaceAtAGlance(recap: RaceRecapData, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(max = 720.dp).fillMaxWidth().testTag("race-at-a-glance").semantics { isTraversalGroup = true }.padding(vertical = 20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(14.dp).background(RD.Red))
            RDLabel("Race at a glance", Modifier.weight(1f).semantics { heading() })
        }
        Column(Modifier.padding(vertical = 16.dp).clearAndSetSemantics {
            contentDescription = listOf(recap.winner.driverName, "winner", recap.winner.team).filter { it.isNotBlank() }.joinToString(", ")
        }) {
            RDLabel("Winner · P1", Modifier.fillMaxWidth())
            Text(recap.winner.driverName, color = RD.ink, fontSize = 28.sp, lineHeight = 31.sp,
                fontWeight = FontWeight.Medium, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("glance-winner"))
            if (recap.winner.team.isNotBlank()) Text(recap.winner.team, Modifier.fillMaxWidth().padding(top = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        recap.podium.filter { it.position != 1 }.forEach {
            GlanceFact("P${it.position}", it.driverName, it.team,
                spoken = listOf(it.driverName, if (it.position == 2) "second place" else "third place", it.team).filter { part -> part.isNotBlank() }.joinToString(", "))
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = RD.hair)
        recap.pole?.let { GlanceFact("Pole", it.driverName, it.team) }
        recap.fastestLap?.let {
            val detail = listOfNotNull(it.driverName, it.lapNumber.takeIf { lap -> lap > 0 }?.let { lap -> "Lap $lap" }).joinToString(" · ")
            val (minutes, seconds) = it.lapTime.split(':')
            val time = "${minutes.toInt()} ${if (minutes.toInt() == 1) "minute" else "minutes"} $seconds seconds"
            GlanceFact("Fastest lap", it.lapTime, detail,
                spoken = listOfNotNull("Fastest lap", it.driverName, time, it.lapNumber.takeIf { lap -> lap > 0 }?.let { lap -> "lap $lap" }).joinToString(", "))
        }
        recap.biggestMover?.let { GlanceFact("Biggest mover", it.result.driverName, "+${it.positionsGained} places · P${it.result.grid} → P${it.result.position}",
            spoken = "Biggest mover, ${it.result.driverName}, gained ${it.positionsGained} positions, from position ${it.result.grid} to position ${it.result.position}") }
        val classification = buildList {
            add("${recap.classifiedFinishers} classified finishers")
            if (recap.dnfCount > 0) add("${recap.dnfCount} DNF")
            if (recap.dnsCount > 0) add("${recap.dnsCount} DNS")
            if (recap.dsqCount > 0) add("${recap.dsqCount} DSQ")
            if (recap.notClassifiedCount > 0) add("${recap.notClassifiedCount} not classified")
        }.joinToString(" · ")
        GlanceFact("Race", classification, spoken = "Race, " + classification.replace(" · ", ", ")
            .replace(" DNF", " did not finish").replace(" DNS", " did not start").replace(" DSQ", " disqualified"))
        if (recap.raceControl.isNotEmpty()) GlanceFact("Race control", recap.raceControl.joinToString(" · "))
        val conditions = listOfNotNull(recap.wasWetRace?.let { if (it) "Wet race" else "Dry race" },
            recap.maxTrackTemp?.let { "${recapNumber(it)}°C max track" })
        if (conditions.isNotEmpty()) GlanceFact("Conditions", conditions.joinToString(" · "),
            spoken = "Conditions, " + conditions.joinToString(", ").replace("°C max track", " degrees Celsius maximum track temperature"))
        recap.totalOvertakes?.let { count ->
            GlanceFact("Overtakes", count.toString(), recap.topOvertaker?.let { "Most · ${it.driverName} (${it.count})" },
                spoken = listOfNotNull("Overtakes", "$count total", recap.topOvertaker?.let { "${it.driverName}, most overtakes with ${it.count}" }).joinToString(", "))
        }
        if (recap.championshipImpact.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = RD.hair)
            RDLabel("Championship impact", Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics { heading() })
            recap.championshipImpact.forEach {
                GlanceFact("+${recapNumber(it.pointsGained)} pts", it.driverName,
                    spoken = "${it.driverName}, gained ${recapNumber(it.pointsGained)} championship points")
            }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp), color = RD.hair)
    }
}

@Composable
private fun GlanceFact(label: String, value: String, detail: String? = null,
    spoken: String = listOfNotNull(label, value, detail).filter { it.isNotBlank() }.joinToString(", ")) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp).clearAndSetSemantics { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Column(Modifier.weight(2.2f)) {
            Text(value, Modifier.fillMaxWidth(), color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (!detail.isNullOrBlank()) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
        }
    }
}

internal fun recapNumber(value: Double): String = value.toBigDecimal().stripTrailingZeros().toPlainString()
