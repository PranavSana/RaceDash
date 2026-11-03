package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed
import com.sana.racedash.ui.theme.getTeamColorById

private data class DriverRaceEntry(
    val round: Int,
    val flag: String,
    val raceShortName: String,
    val result: RaceResult
)

private data class DriverQualifyingEntry(
    val round: Int,
    val flag: String,
    val raceShortName: String,
    val result: QualiResult
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DriverProfileScreen(
    driverCode: String,
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
    onCompareClick: () -> Unit = {},
    career: CareerProfile? = null,
    onRetry: () -> Unit = {},
    onCareerDriver: (String) -> Unit = {},
    onCareerConstructor: (String) -> Unit = {},
    onShare: (() -> Unit)? = null
) {
    val standings by viewModel.driverStandings.collectAsStateWithLifecycle()
    val standingsState by viewModel.standingsResult.collectAsStateWithLifecycle()
    val resultsState by viewModel.resultsByRoundResult.collectAsStateWithLifecycle()
    val resultsByRound by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val profile = viewModel.driverProfiles.collectAsStateWithLifecycle().value[driverCode.uppercase()]

    val normalizedCode = driverCode.uppercase()
    val standing = standings.find { it.driverCode.equals(normalizedCode, ignoreCase = true) }
    val publishedPoints = (standingsState as? Result.Success)?.data?.find { it.driverCode.equals(normalizedCode, true) }?.points
    val raceByRound = remember(races) { races.associateBy { it.round } }
    val teamColor = standing?.constructorId?.let { getTeamColorById(it) }
        ?: MaterialTheme.colorScheme.primary
    val identity = remember(normalizedCode) { get2026Drivers().firstOrNull { it.code == normalizedCode } }
    val displayName = career?.identity?.name ?: standing?.let { "${it.firstName} ${it.lastName}".trim() }
        ?: identity?.let { "${it.firstName} ${it.lastName}" } ?: normalizedCode

    val raceEntries = remember(resultsByRound, raceByRound, normalizedCode) {
        resultsByRound.toSortedMap().mapNotNull { (round, roundResults) ->
            val result = roundResults.raceResults.find {
                it.driverCode.equals(normalizedCode, ignoreCase = true)
            } ?: return@mapNotNull null
            val race = raceByRound[round]
            DriverRaceEntry(
                round = round,
                flag = race?.flagEmoji ?: "🏁",
                raceShortName = race?.shortName ?: race?.name ?: "Round $round",
                result = result
            )
        }
    }

    val qualifyingEntries = remember(resultsByRound, raceByRound, normalizedCode) {
        resultsByRound.toSortedMap().mapNotNull { (round, roundResults) ->
            val result = roundResults.qualiResults.find {
                it.driverCode.equals(normalizedCode, ignoreCase = true)
            } ?: return@mapNotNull null
            val race = raceByRound[round]
            DriverQualifyingEntry(
                round = round,
                flag = race?.flagEmoji ?: "🏁",
                raceShortName = race?.shortName ?: race?.name ?: "Round $round",
                result = result
            )
        }
    }

    // Finishing-position stats only count classified finishes; DNF/DNS/NC rows are
    // listed in the race-by-race section but say nothing about pace.
    val finishes = raceEntries.map { it.result }.filter { it.isClassifiedFinish && it.position > 0 }
    val bestFinish = finishes.minOfOrNull { it.position }
    val raceStarts = raceEntries.count { it.result.started }
    val wins = finishes.count { it.position == 1 }
    val podiums = finishes.count { it.position in 1..3 }
    val poles = qualifyingEntries.count { it.result.position == 1 }
    val retirements = raceEntries.count { it.result.status == "DNF" }

    var showQualifying by rememberSaveable(normalizedCode) { mutableStateOf(false) }
    val resolvedCareer = career ?: CareerProfile(
        kind = ProfileKind.DRIVER,
        identity = ProfileIdentity(normalizedCode.lowercase(), displayName, normalizedCode),
        seasons = emptyList(), coverageLabel = "Career history is loading", complete = false,
        loading = true, active = true
    )
    CareerProfileScreen(
        profile = resolvedCareer, onBack = onBack, onRetry = onRetry,
        onDriver = onCareerDriver, onConstructor = onCareerConstructor, onShare = onShare,
        imageUrls = profile?.headshots.orEmpty(),
        currentSummary = {
            Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 20.dp)) {
                RDLabel("Current season")
                if (standing == null) {
                    Text(if (standingsState is Result.Loading) "Loading current championship…" else "Current championship data is unavailable.", color = RD.secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                } else {
                    Text(listOfNotNull(standing.constructorName, (profile?.number ?: identity?.number)?.let { "#$it" }, identity?.nationalityFlag)
                        .joinToString(" · "), color = RD.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
                    ChampionshipSummary(standing.position, standingPointsLabel(publishedPoints))
                    listOfNotNull(
                        raceEntries.lastOrNull()?.let { "Last race · ${it.raceShortName}" to if (it.result.isClassifiedFinish) "P${it.result.position}" else it.result.status },
                        "Average finish" to if (finishes.isEmpty()) "—" else "P%.1f".format(finishes.map { it.position }.average())
                    ).forEach { (label, value) ->
                        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                            Text(value, color = RD.ink, style = MaterialTheme.typography.titleSmall)
                        }
                        HorizontalDivider(color = RD.hair)
                    }
                }
                TextButton(onClick = rememberHapticClick(onClick = onCompareClick), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp)) {
                    Text("Compare drivers", color = RD.ink)
                }
                HorizontalDivider(color = RD.hair, modifier = Modifier.padding(top = 16.dp))
            }
        },
        currentDetails = {
            Column {
                SectionHeader("Current season results")
                if (raceEntries.isNotEmpty() || qualifyingEntries.isNotEmpty()) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 12.dp), maxItemsInEachRow = 2,
                        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        listOf("Wins" to if (raceEntries.isEmpty()) "—" else "$wins", "Podiums" to if (raceEntries.isEmpty()) "—" else "$podiums",
                            "Qualifying P1s" to if (qualifyingEntries.isEmpty()) "—" else "$poles", "Best finish" to (bestFinish?.let { "P$it" } ?: "—"),
                            "DNFs" to if (raceEntries.isEmpty()) "—" else "$retirements", "Starts" to if (raceEntries.isEmpty()) "—" else "$raceStarts").forEach { (label, value) ->
                            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                                Text(value, color = RD.ink, style = MaterialTheme.typography.headlineMedium)
                                Text(label, color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    SectionHeader("Finishing position")
                    RDSeriesChart(
                        points = orderedSeriesPoints(
                            raceEntries.map { driverSeriesPoint(it.round, it.raceShortName, it.result) },
                            races.filter { it.status == SessionStatus.COMPLETED }.associate { it.round to it.shortName }
                        ), color = readableTeamColor(teamColor), description = "Finishing position by round", inverted = true
                    )
                    Row(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Races", "Qualifying").forEachIndexed { index, label ->
                            val selected = showQualifying == (index == 1)
                            val ink by animateColorAsState(if (selected) RD.ink else RD.secondary, tween(160), label = "results tab")
                            Column(Modifier.weight(1f).selectable(selected, role = Role.Tab, onClick = { showQualifying = index == 1 })
                                .heightIn(min = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(label, Modifier.padding(vertical = 14.dp, horizontal = 8.dp), color = ink, style = MaterialTheme.typography.titleSmall)
                                HorizontalDivider(color = if (selected) RD.ink else RD.hair, thickness = if (selected) 2.dp else 1.dp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (showQualifying) {
                        if (qualifyingEntries.isEmpty()) Caption("Current qualifying data is unavailable.", Modifier.padding(ScreenPadding), maxLines = 3)
                        qualifyingEntries.forEach { DriverQualiRow(it) }
                    } else {
                        if (raceEntries.isEmpty()) Caption("Current race data is unavailable.", Modifier.padding(ScreenPadding), maxLines = 3)
                        raceEntries.forEach { DriverRaceRow(it) }
                    }
                } else Caption(if (resultsState is Result.Loading) "Loading current race and qualifying results…" else "Current race and qualifying data is unavailable.", Modifier.padding(ScreenPadding), maxLines = Int.MAX_VALUE)
            }
        }
    )
}

@Composable
private fun ResultPosition(position: Int, label: String?) {
    Text(
        text = label ?: if (position > 0) "P$position" else "–",
        fontSize = 14.sp, fontWeight = FontWeight.Medium,
        color = when { label != null -> MaterialTheme.colorScheme.onSurfaceVariant; position == 1 -> AccentRed; else -> RD.ink }
    )
}

@Composable
private fun DriverRaceRow(entry: DriverRaceEntry) {
    Column {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 64.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("${entry.flag} ${entry.raceShortName}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground)
                Caption(listOf("R${entry.round}", entry.result.time.ifBlank { entry.result.status.ifBlank { "-" } }, gridSummary(entry.result)).filter { it.isNotEmpty() }.joinToString(" · "), maxLines = Int.MAX_VALUE)
            }
            ResultPosition(entry.result.position, if (entry.result.isClassifiedFinish) null else entry.result.status)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = ScreenPadding))
    }
}
@Composable
private fun DriverQualiRow(entry: DriverQualifyingEntry) {
    val r = entry.result
    Column {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 64.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("${entry.flag} ${entry.raceShortName}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground)
                Caption(listOf("Q1" to r.q1, "Q2" to r.q2, "Q3" to r.q3).filter { it.second != "—" && it.second.isNotBlank() }.joinToString("  ") { "${it.first} ${it.second}" }, maxLines = Int.MAX_VALUE)
            }
            Column(horizontalAlignment = Alignment.End) {
                ResultPosition(r.position, null)
                r.gapToPole?.takeIf { r.position > 1 }?.let { Caption("+%.3f".format(it)) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = ScreenPadding))
    }
}
