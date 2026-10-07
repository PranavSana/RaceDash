package com.sana.racedash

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
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.RoundResults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionResultScreen(
    race: Race,
    sessionName: String,
    roundResults: RoundResults?,
    onBack: () -> Unit
) {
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

    val raceIsCompleted = race.status == SessionStatus.COMPLETED

    var shareResult by remember { mutableStateOf<RaceResult?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = sessionName,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${race.flagEmoji} ${race.name}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(bottom = 40.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                practiceKey != null -> {
                    if (practiceRows.isEmpty()) {
                        item { SessionEmptyState(raceIsCompleted) }
                    } else {
                        itemsIndexed(practiceRows) { _, row -> PracticeResultRow(row) }
                    }
                }
                isRace -> {
                    if (raceResults.isEmpty()) {
                        item { SessionEmptyState(raceIsCompleted) }
                    } else {
                        val fastestLap = roundResults?.telemetry
                            ?.fastestLaps?.firstOrNull()?.driverCode ?: ""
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
                        itemsIndexed(qualiResults) { index, result ->
                            QualiResultRow(result = result, index = index)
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
        val fastestLap = roundResults?.telemetry?.fastestLaps?.firstOrNull()?.driverCode ?: ""
        val (points, hasBonus) = computeDisplayPoints(result, fastestLap, null)
        com.sana.racedash.ui.share.SharePreviewDialog(
            fileLabel = "race_p${result.position}_${result.driverCode}",
            onDismiss = { shareResult = null }
        ) {
            com.sana.racedash.ui.share.RaceResultShareCard(
                race = race,
                result = result,
                points = points,
                hasFastestLapBonus = hasBonus
            )
        }
    }
}

@Composable
fun SessionEmptyState(raceIsCompleted: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (raceIsCompleted) "Results not yet available"
                   else "Session hasn't happened yet",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
        )
    }
}

/** Flat practice row: position, driver, best lap and gap to the fastest. */
@Composable
fun PracticeResultRow(r: com.sana.racedash.data.PracticeResult) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${r.position}", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                color = if (r.position == 1) com.sana.racedash.ui.theme.AccentRed else MaterialTheme.colorScheme.onBackground, modifier = Modifier.width(36.dp))
            Column(Modifier.weight(1f)) {
                Text("${r.driverCode}  ${r.driverName}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = readableTeamColor(getTeamColor(r.team)), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
