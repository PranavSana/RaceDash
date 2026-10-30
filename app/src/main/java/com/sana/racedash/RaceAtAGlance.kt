package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.RaceRecapData
import com.sana.racedash.ui.components.RD
import com.sana.racedash.ui.components.RDLabel

@Composable
internal fun RaceAtAGlance(recap: RaceRecapData, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(max = 720.dp).fillMaxWidth().testTag("race-at-a-glance").padding(vertical = 20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(3.dp).height(14.dp).background(RD.Red))
            RDLabel("Race at a glance", Modifier.weight(1f).semantics { heading() })
        }
        Column(Modifier.padding(vertical = 16.dp).semantics(mergeDescendants = true) {}) {
            RDLabel("Winner · P1", Modifier.fillMaxWidth())
            Text(recap.winner.driverName, color = RD.ink, fontSize = 28.sp, lineHeight = 31.sp,
                fontWeight = FontWeight.Medium, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("glance-winner"))
            if (recap.winner.team.isNotBlank()) Text(recap.winner.team, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        recap.podium.filter { it.position != 1 }.forEach {
            GlanceFact("P${it.position}", it.driverName, it.team)
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = RD.hair)
        recap.pole?.let { GlanceFact("Pole", it.driverName, it.team) }
        recap.fastestLap?.let {
            val detail = listOfNotNull(it.driverName, it.lapNumber.takeIf { lap -> lap > 0 }?.let { lap -> "Lap $lap" }).joinToString(" · ")
            GlanceFact("Fastest lap", it.lapTime, detail)
        }
        recap.biggestMover?.let { GlanceFact("Biggest mover", it.result.driverName, "+${it.positionsGained} places · P${it.result.grid} → P${it.result.position}") }
        val classification = buildList {
            add("${recap.classifiedFinishers} classified finishers")
            if (recap.dnfCount > 0) add("${recap.dnfCount} DNF")
            if (recap.dnsCount > 0) add("${recap.dnsCount} DNS")
            if (recap.dsqCount > 0) add("${recap.dsqCount} DSQ")
            if (recap.notClassifiedCount > 0) add("${recap.notClassifiedCount} not classified")
        }.joinToString(" · ")
        GlanceFact("Race", classification)
        if (recap.raceControl.isNotEmpty()) GlanceFact("Race control", recap.raceControl.joinToString(" · "))
        val conditions = listOfNotNull(recap.wasWetRace?.let { if (it) "Wet race" else "Dry race" },
            recap.maxTrackTemp?.let { "${recapNumber(it)}°C max track" })
        if (conditions.isNotEmpty()) GlanceFact("Conditions", conditions.joinToString(" · "))
        recap.totalOvertakes?.let { count ->
            GlanceFact("Overtakes", count.toString(), recap.topOvertaker?.let { "Most · ${it.driverName} (${it.count})" })
        }
        if (recap.championshipImpact.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = RD.hair)
            RDLabel("Championship impact", Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics { heading() })
            recap.championshipImpact.forEach {
                GlanceFact("+${recapNumber(it.pointsGained)} pts", it.driverName)
            }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp), color = RD.hair)
    }
}

@Composable
private fun GlanceFact(label: String, value: String, detail: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Column(Modifier.weight(2.2f)) {
            Text(value, Modifier.fillMaxWidth(), color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (!detail.isNullOrBlank()) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
        }
    }
}

internal fun recapNumber(value: Double): String = value.toBigDecimal().stripTrailingZeros().toPlainString()
