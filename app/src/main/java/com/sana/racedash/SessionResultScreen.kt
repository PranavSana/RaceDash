package com.sana.racedash

import com.sana.racedash.ui.components.*
import androidx.compose.ui.graphics.Color
import com.sana.racedash.ui.components.readableTeamColor
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.QualiResult
import com.sana.racedash.data.computeDisplayPoints
import com.sana.racedash.data.computeSprintDisplayPoints
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.RoundResults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionResultScreen(
    race: Race,
    sessionName: String,
    roundResults: RoundResults?,
    onBack: () -> Unit,
    telemetry: kotlinx.coroutines.flow.Flow<com.sana.racedash.data.Result<com.sana.racedash.data.TelemetryData>>? = null
) {
    val analysisState = telemetry?.collectAsState(initial = com.sana.racedash.data.Result.Loading)?.value
    val standaloneTelemetry = (analysisState as? com.sana.racedash.data.Result.Success)?.data
    val analysis = standaloneTelemetry?.qualifying ?: roundResults?.telemetry?.qualifying
    val fastestLaps = standaloneTelemetry?.fastestLaps?.takeIf { it.isNotEmpty() }
        ?: roundResults?.telemetry?.fastestLaps?.takeIf { it.isNotEmpty() }
        ?: roundResults?.awardStats?.telemetry?.fastestLaps.orEmpty()
    val raceResults        = roundResults?.raceResults ?: emptyList()
    val qualiResults       = roundResults?.qualiResults ?: emptyList()
    val sprintResults      = roundResults?.sprintResults ?: emptyList()
    val sprintQualiResults = roundResults?.sprintQualiResults ?: emptyList()

    val practiceKey       = Regex("practice (\\d)", RegexOption.IGNORE_CASE).find(sessionName)?.let { "fp${it.groupValues[1]}" }
    val practiceRows      = practiceKey?.let { roundResults?.practiceResults?.get(it) }.orEmpty()
    val isRace            = sessionName.equals("Race", ignoreCase = true)
    val isQualifying      = sessionName.equals("Qualifying", ignoreCase = true)
    val isSprint          = sessionName.equals("Sprint", ignoreCase = true)
    val isSprintQualifying= sessionName.equals("Sprint Qualifying", ignoreCase = true)

    val raceIsCompleted = race.status == SessionStatus.COMPLETED || race.sessions.firstOrNull { it.name.equals(sessionName, true) }?.statusAt(java.time.LocalDateTime.now()) == SessionStatus.COMPLETED

    var shareResult by remember { mutableStateOf<RaceResult?>(null) }

    Scaffold(
        topBar = { RDTopBar("${race.shortName} · $sessionName", onBack) },
        containerColor = Color.Transparent
    ) { padding ->

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(bottom = 40.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            when {
                practiceKey != null -> {
                    if (practiceRows.isEmpty()) {
                        item { SessionEmptyState(raceIsCompleted) }
                    } else {
                        item { RDCard(Modifier.fillMaxWidth()) { practiceRows.forEach { PracticeResultRow(it) } } }
                    }
                }
                isRace -> {
                    if (raceResults.isEmpty()) {
                        item { SessionEmptyState(raceIsCompleted) }
                    } else {
                        val fastestLap = fastestLaps.firstOrNull()?.driverCode.orEmpty()
                        itemsIndexed(raceResults) { index, result ->
                            RaceResultRow(
                                result = result,
                                index = index,
                                pointsOverride = null,
                                fastestLapDriverCode = fastestLap,
                                onShareClick = { shareResult = result }
                            )
                        }
                    }
                }
                isQualifying -> {
                    if (qualiResults.isEmpty()) {
                        item { SessionEmptyState(raceIsCompleted) }
                    } else {
                        analysis?.let { item { QualifyingDeepDive(it) } }
                        itemsIndexed(qualiResults) { index, result ->
                            QualiResultRow(result = result, index = index)
                            val deleted = analysis?.events.orEmpty().count { it.kind == "lapDeletion" && it.driverCode == result.driverCode }
                            if (deleted > 0) Caption(plural(deleted, "lap deleted", "laps deleted"), Modifier.padding(start = 12.dp))
                        }
                    }
                }
                isSprint -> {
                    if (sprintResults.isEmpty()) {
                        item { SessionEmptyState(raceIsCompleted) }
                    } else {
                        itemsIndexed(sprintResults) { index, result ->
                            RaceResultRow(
                                result = result,
                                index = index,
                                pointsOverride = computeSprintDisplayPoints(result)
                            )
                        }
                    }
                }
                isSprintQualifying -> {
                    if (sprintQualiResults.isEmpty()) {
                        item { SessionEmptyState(raceIsCompleted) }
                    } else {
                        itemsIndexed(sprintQualiResults) { index, result ->
                            QualiResultRow(result = result, index = index)
                        }
                    }
                }
            }
        }
    }

    shareResult?.let { result ->
        val (points, _) = computeDisplayPoints(result, fastestLaps.firstOrNull()?.driverCode ?: "", null)
        com.sana.racedash.ui.share.SharePreviewDialog(
            fileLabel = "race_p${result.position}_${result.driverCode}",
            onDismiss = { shareResult = null },
            shareText = com.sana.racedash.ui.share.raceShareCaption(race)
        ) {
            com.sana.racedash.ui.share.DriverResultShareCard(
                com.sana.racedash.ui.share.driverResultShareData(race, result, points, fastestLaps)
            )
        }
    }
}

@Composable
fun SessionEmptyState(raceIsCompleted: Boolean) {
    RDState(if (raceIsCompleted) "Results not published" else "Future session", if (raceIsCompleted) "Results usually arrive about 75 min after the chequered flag." else "Results appear after this session takes place.")
}

/** Flat practice row: position, driver, best lap and gap to the fastest. */
@Composable
fun PracticeResultRow(r: com.sana.racedash.data.PracticeResult) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${r.position}", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                color = if (r.position == 1) com.sana.racedash.ui.theme.AccentRed else MaterialTheme.colorScheme.onBackground, modifier = Modifier.width(36.dp))
            Column(Modifier.weight(1f)) {
                ResultDriverIdentity(r.driverCode, r.driverName, getTeamColor(r.team))
                Text("${r.team} · ${r.laps} laps", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(r.time, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                if (r.gap.isNotBlank()) Text(r.gap, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
