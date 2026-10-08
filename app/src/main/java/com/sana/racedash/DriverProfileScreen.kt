package com.sana.racedash

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import coil.compose.AsyncImage
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.sana.racedash.ui.components.DriverAvatar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.QualiResult
import com.sana.racedash.data.RaceResult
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriverProfileScreen(
    driverCode: String,
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
    onCompareClick: () -> Unit = {}
) {
    val standings by viewModel.driverStandings.collectAsStateWithLifecycle()
    val resultsByRound by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val profile = viewModel.driverProfiles.collectAsStateWithLifecycle().value[driverCode.uppercase()]

    val normalizedCode = driverCode.uppercase()
    val standing = standings.find { it.driverCode.equals(normalizedCode, ignoreCase = true) }
    val raceByRound = remember(races) { races.associateBy { it.round } }
    val teamColor = standing?.constructorId?.let { getTeamColorById(it) }
        ?: MaterialTheme.colorScheme.primary
    val displayName = standing?.let { "${it.firstName} ${it.lastName}".trim() }
        ?: normalizedCode
    val teamName = standing?.constructorName ?: "Unknown Team"
    val points = standing?.points?.let { formatDriverPoints(it) } ?: "0"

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

    var showQualifying by remember { mutableStateOf(false) }
    val career = com.sana.racedash.data.DRIVER_CAREER_STATS[normalizedCode]

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .background(Brush.verticalGradient(listOf(teamColor.copy(alpha = 0.55f), MaterialTheme.colorScheme.background), endY = 1500f))
    ) {
        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp), modifier = Modifier.fillMaxSize()) {
            // Hero: portrait on a team-colour wash, name, one line of context, the key action
            item {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(240.dp).clip(RoundedCornerShape(6.dp))
                            .background(Brush.verticalGradient(listOf(teamColor.copy(alpha = 0.9f), teamColor.copy(alpha = 0.3f), Color(0xFF111111)))),
                        contentAlignment = Alignment.Center
                    ) {
                        HeadshotImage(
                            profile?.headshots.orEmpty(), displayName, Modifier.fillMaxSize(),
                            fallback = { Text(normalizedCode, fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.3f)) }
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(displayName, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                    Spacer(Modifier.height(4.dp))
                    Caption(listOfNotNull(teamName, profile?.number?.let { "#$it" }).joinToString(" · "))
                    Caption(listOfNotNull(standing?.position?.let { "P$it" }, "$points pts").joinToString(" · "))
                    Spacer(Modifier.height(16.dp))
                    PillButton("Compare", onCompareClick)
                }
            }

            // The few numbers that matter, large; everything else is one quiet line
            item {
                Spacer(Modifier.height(32.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding), horizontalArrangement = Arrangement.SpaceEvenly) {
                    BigStat(wins.toString(), "Wins", highlight = wins > 0)
                    BigStat(podiums.toString(), "Podiums")
                    BigStat(poles.toString(), "Poles")
                }
                Spacer(Modifier.height(16.dp))
                Caption(
                    listOfNotNull("$raceStarts starts", bestFinish?.let { "Best P$it" }, "$retirements DNF").joinToString(" · "),
                    modifier = Modifier.padding(horizontal = ScreenPadding), maxLines = 2
                )
                Spacer(Modifier.height(24.dp))
                // About: identity facts that don't change race to race
                val identity = remember(normalizedCode) { get2026Drivers().firstOrNull { it.code == normalizedCode } }
                SectionHeader("About")
                listOfNotNull(
                    identity?.let { "Nationality" to "${it.nationalityFlag} ${it.nationality}" },
                    "Team" to teamName,
                    (profile?.number ?: identity?.number)?.let { "Number" to "#$it" },
                    standing?.position?.let { "Championship" to "P$it · $points pts" },
                    career?.let { "F1 debut" to it.debutYear.toString() },
                    career?.let { "World championships" to it.championships.toString() }
                ).forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = ScreenPadding), verticalAlignment = Alignment.CenterVertically) {
                        Caption(label, modifier = Modifier.weight(1f))
                        Text(value, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = ScreenPadding))
                }
                Spacer(Modifier.height(24.dp))
            }

            // Race / Qualifying toggle: one list at a time instead of two long ones
            item {
                Row(Modifier.padding(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Races", { showQualifying = false }, primary = !showQualifying)
                    PillButton("Qualifying", { showQualifying = true }, primary = showQualifying)
                }
                Spacer(Modifier.height(8.dp))
            }
            if (!showQualifying) {
                if (raceEntries.isEmpty()) item { Caption("No race results yet", modifier = Modifier.padding(ScreenPadding)) }
                items(raceEntries, key = { "race-${it.round}" }) { entry -> DriverRaceRow(entry) }
            } else {
                if (qualifyingEntries.isEmpty()) item { Caption("No qualifying results yet", modifier = Modifier.padding(ScreenPadding)) }
                items(qualifyingEntries, key = { "quali-${it.round}" }) { entry -> DriverQualiRow(entry) }
            }
        }

        // Back: a 48dp round button over the artwork
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(8.dp).size(48.dp).background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
    }
}

@Composable
private fun BigStat(value: String, label: String, highlight: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = if (highlight) AccentRed else MaterialTheme.colorScheme.onBackground)
        Caption(label)
    }
}

@Composable
private fun ResultPosition(position: Int, label: String?) {
    Text(
        text = label ?: if (position > 0) "P$position" else "–",
        fontSize = 16.sp, fontWeight = FontWeight.Bold,
        color = when { label != null -> MaterialTheme.colorScheme.onSurfaceVariant; position == 1 -> AccentRed; else -> Color.White }
    )
}

@Composable
private fun DriverRaceRow(entry: DriverRaceEntry) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${entry.flag} ${entry.raceShortName}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                Text("${entry.flag} ${entry.raceShortName}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

private fun formatDriverPoints(points: Float): String {
    return if (points % 1f == 0f) points.toInt().toString() else points.toString()
}
