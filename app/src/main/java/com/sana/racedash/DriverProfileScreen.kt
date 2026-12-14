package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed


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

@OptIn(ExperimentalMaterial3Api::class)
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
    val resultsByRound by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val profile = viewModel.driverProfiles.collectAsStateWithLifecycle().value[driverCode.uppercase()]

    val normalizedCode = driverCode.uppercase()
    val standing = standings.find { it.driverCode.equals(normalizedCode, ignoreCase = true) }
    val raceByRound = remember(races) { races.associateBy { it.round } }
    val activeYear = viewModel.raceCatalog.seasonUpdates?.collectAsStateWithLifecycle()?.value
        ?: viewModel.raceCatalog.activeSeason
    val current = career?.seasons?.firstOrNull { it.year == activeYear }
    val teamName = standing?.constructorName?.takeIf { it.isNotBlank() }
        ?: profile?.teamName?.takeIf { it.isNotBlank() } ?: current?.teams?.lastOrNull()?.name.orEmpty()
    val teamColor = profile.teamColorOrDefault(teamName)
    val identity = remember(normalizedCode, activeYear) { get2026Drivers().firstOrNull { activeYear == 2026 && it.code == normalizedCode } }
    val displayName = career?.identity?.name ?: standing?.let { "${it.firstName} ${it.lastName}".trim() }
        ?: profile?.fullName?.takeIf { it.isNotBlank() } ?: identity?.let { "${it.firstName} ${it.lastName}" } ?: normalizedCode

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
        imageUrls = profile?.headshots ?: HeadshotUrls.candidates(teamName, "", activeYear, displayName),
        teamColor = teamColor,
        currentSummary = {
            Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 20.dp)) {
                RDLabel(if (current?.completed == true) "$activeYear · Final standings" else "$activeYear season")
                val position = current?.position ?: standing?.position?.takeIf { it > 0 }
                if (position == null) {
                    Text("$activeYear standings pending", color = RD.secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
                } else {
                    TeamCaption(teamName, teamColor, listOfNotNull((profile?.number ?: identity?.number)?.let { "#$it" }, identity?.nationalityFlag))
                    val points = current?.points ?: standing?.points?.toString().orEmpty()
                    Text("P$position · ${pointsWithUnit(points)}", color = RD.ink, fontSize = 24.sp, modifier = Modifier.padding(top = 6.dp))
                    raceEntries.lastOrNull()?.let { SettingFact("Last race · ${it.raceShortName}", if (it.result.isClassifiedFinish) "P${it.result.position}" else it.result.status) }
                    if (finishes.isNotEmpty()) SettingFact("Average finish", "P%.1f".format(finishes.map { it.position }.average()))
                }
                PillButton("Compare drivers", onCompareClick, Modifier.fillMaxWidth().padding(top = 12.dp))
                HorizontalDivider(color = RD.hair, modifier = Modifier.padding(top = 16.dp))
            }
        },
        currentDetails = {
            Column {
                SectionHeader("$activeYear results")
                if (raceEntries.isNotEmpty() || qualifyingEntries.isNotEmpty()) {
                    RDStatGrid(listOf(
                        "Wins" to (current?.wins ?: wins).toString(),
                        "Podiums" to (current?.podiums ?: podiums).toString(),
                        "Qualifying P1s" to (current?.qualifyingFirsts?.toString() ?: if (qualifyingEntries.isEmpty()) "—" else "$poles"),
                        "Best" to (bestFinish?.let { "P$it" } ?: "—"),
                        "DNFs" to "$retirements",
                        "Starts" to "$raceStarts"
                    ))
                    SectionHeader("Finishing position")
                    RDSeriesChart(
                        points = orderedSeriesPoints(
                            raceEntries.map { driverSeriesPoint(it.round, it.raceShortName, it.result) },
                            races.filter { it.status == SessionStatus.COMPLETED }.associate { it.round to it.shortName }
                        ), color = teamColor, description = "Finishing position by round", inverted = true
                    )
                    Row(Modifier.padding(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Races", { showQualifying = false }, primary = !showQualifying, selected = !showQualifying)
                        PillButton("Qualifying", { showQualifying = true }, primary = showQualifying, selected = showQualifying)
                    }
                    Spacer(Modifier.height(8.dp))
                    if (showQualifying) {
                        if (qualifyingEntries.isEmpty()) Caption("No published qualifying results for this driver in $activeYear.", Modifier.padding(ScreenPadding), maxLines = 3)
                        qualifyingEntries.forEach { DriverQualiRow(it) }
                    } else {
                        if (raceEntries.isEmpty()) Caption("No published race results for this driver in $activeYear.", Modifier.padding(ScreenPadding), maxLines = 3)
                        raceEntries.forEach { DriverRaceRow(it) }
                    }
                } else Caption("Round-by-round results for $activeYear are unavailable.", Modifier.padding(ScreenPadding), maxLines = 3)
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
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${entry.flag} ${entry.raceShortName}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Caption(listOf("R${entry.round}", entry.result.time.ifBlank { entry.result.status.ifBlank { "-" } }, gridSummary(entry.result)).filter { it.isNotEmpty() }.joinToString(" · "))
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
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${entry.flag} ${entry.raceShortName}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Caption(listOf("Q1" to r.q1, "Q2" to r.q2, "Q3" to r.q3).filter { it.second != "—" && it.second.isNotBlank() }.joinToString("  ") { "${it.first} ${it.second}" }, maxLines = 2)
            }
            Column(horizontalAlignment = Alignment.End) {
                ResultPosition(r.position, null)
                r.gapToPole?.takeIf { r.position > 1 }?.let { Caption("+%.3f".format(it)) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = ScreenPadding))
    }
}
