package com.sana.racedash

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
import com.sana.racedash.ui.theme.DarkSurface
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
    onBack: () -> Unit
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

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(normalizedCode, fontWeight = FontWeight.Bold) },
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
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                DriverHeaderCard(
                    driverCode = normalizedCode,
                    fullName = displayName,
                    teamName = teamName,
                    position = standing?.position,
                    points = points,
                    teamColor = teamColor,
                    headshotUrl = profile?.headshotUrl,
                    number = profile?.number
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DriverStatCard(
                        label = "Races",
                        value = raceStarts.toString(),
                        icon = Icons.Filled.Flag,
                        modifier = Modifier.weight(1f)
                    )
                    DriverStatCard(
                        label = "Wins",
                        value = wins.toString(),
                        icon = Icons.Filled.EmojiEvents,
                        modifier = Modifier.weight(1f)
                    )
                    DriverStatCard(
                        label = "Podiums",
                        value = podiums.toString(),
                        icon = Icons.Filled.EmojiEvents,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DriverStatCard(
                        label = "Poles",
                        value = poles.toString(),
                        icon = Icons.Filled.Flag,
                        modifier = Modifier.weight(1f)
                    )
                    DriverStatCard(
                        label = "Best Finish",
                        value = bestFinish?.let { "P$it" } ?: "-",
                        icon = Icons.Filled.EmojiEvents,
                        modifier = Modifier.weight(1f)
                    )
                    DriverStatCard(
                        label = "DNFs",
                        value = retirements.toString(),
                        icon = Icons.Filled.Flag,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            val careerInfo = com.sana.racedash.data.DRIVER_CAREER_STATS[normalizedCode]
            if (careerInfo != null) {
                item { DriverSectionHeader("Career") }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DriverStatCard(
                            label = "F1 Debut",
                            value = careerInfo.debutYear.toString(),
                            icon = Icons.Filled.CalendarToday,
                            modifier = Modifier.weight(1f)
                        )
                        DriverStatCard(
                            label = "World Championships",
                            value = careerInfo.championships.toString(),
                            icon = Icons.Filled.EmojiEvents,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item { DriverSectionHeader("Race By Race") }
            if (raceEntries.isEmpty()) {
                item { DriverEmptyState("No race results yet") }
            } else {
                items(raceEntries, key = { "race-${it.round}" }) { entry ->
                    DriverRaceResultRow(entry)
                }
            }

            item { DriverSectionHeader("Qualifying") }
            if (qualifyingEntries.isEmpty()) {
                item { DriverEmptyState("No qualifying results yet") }
            } else {
                items(qualifyingEntries, key = { "quali-${it.round}" }) { entry ->
                    DriverQualifyingRow(entry)
                }
            }
        }
    }
}

@Composable
private fun DriverHeaderCard(
    driverCode: String,
    fullName: String,
    teamName: String,
    position: Int?,
    points: String,
    teamColor: Color,
    headshotUrl: String? = null,
    number: Int? = null
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = DarkSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(teamColor.copy(alpha = 0.15f))
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                DriverAvatar(headshotUrl, driverCode, teamColor, 72.dp, modifier = Modifier.padding(end = 14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = driverCode,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        lineHeight = 40.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = fullName,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (number != null) "$teamName · #$number" else teamName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = teamColor
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = teamColor.copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = position?.let { "P$it" } ?: "-",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = teamColor,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = points,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                    Text(
                        text = "POINTS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DriverStatCard(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label.uppercase(),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DriverSectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
    )
}

@Composable
private fun DriverRaceResultRow(entry: DriverRaceEntry) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DriverRoundBadge(entry.round)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${entry.flag} ${entry.raceShortName}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = listOf(
                        entry.result.time.ifBlank { entry.result.status.ifBlank { "-" } },
                        gridSummary(entry.result)
                    ).filter { it.isNotEmpty() }.joinToString("  ·  "),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DriverPositionChip(
                position = entry.result.position,
                label = if (entry.result.isClassifiedFinish) null else entry.result.status
            )
        }
    }
}

@Composable
private fun DriverQualifyingRow(entry: DriverQualifyingEntry) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DriverRoundBadge(entry.round)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${entry.flag} ${entry.raceShortName}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Qualifying",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
                DriverPositionChip(entry.result.position)
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QualifyingTimeBox("Q1", entry.result.q1, Modifier.weight(1f))
                QualifyingTimeBox("Q2", entry.result.q2, Modifier.weight(1f))
                QualifyingTimeBox("Q3", entry.result.q3, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DriverRoundBadge(round: Int) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    ) {
        Text(
            text = "R$round",
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun DriverPositionChip(position: Int, label: String? = null) {
    val color = if (label != null) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f) else positionColor(position)
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = color.copy(alpha = 0.16f)
    ) {
        Text(
            text = label ?: if (position > 0) "P$position" else "-",
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun QualifyingTimeBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
        modifier = modifier
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value.ifBlank { "-" },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DriverEmptyState(message: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun positionColor(position: Int): Color {
    return when (position) {
        1 -> Color(0xFFFFD700)
        2 -> Color(0xFFC0C0C0)
        3 -> Color(0xFFCD7F32)
        in 4..10 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    }
}

private fun formatDriverPoints(points: Float): String {
    return if (points % 1f == 0f) points.toInt().toString() else points.toString()
}
