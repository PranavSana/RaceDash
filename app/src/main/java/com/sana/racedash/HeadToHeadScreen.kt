package com.sana.racedash

import com.sana.racedash.ui.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.RaceResult
import com.sana.racedash.ui.theme.getTeamColorById

private data class DriverH2HStats(
    val racesCompleted: Int,
    val wins: Int,
    val podiums: Int,
    val bestFinish: Int?,
    val averageFinish: Double?
)

private data class RoundComparison(
    val round: Int,
    val flag: String,
    val raceShortName: String,
    val leftResult: RaceResult?,
    val rightResult: RaceResult?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeadToHeadScreen(
    viewModel: DashboardViewModel,
    onBack: () -> Unit
) {
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    val standings by viewModel.driverStandings.collectAsStateWithLifecycle()
    val resultsByRound by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()

    var leftDriver by remember { mutableStateOf<DashboardStanding?>(null) }
    var rightDriver by remember { mutableStateOf<DashboardStanding?>(null) }

    LaunchedEffect(standings) {
        if (standings.isNotEmpty()) {
            if (leftDriver == null || standings.none { it.driverCode == leftDriver?.driverCode }) {
                leftDriver = standings.minByOrNull { it.position }
            }
            if (rightDriver == null || standings.none { it.driverCode == rightDriver?.driverCode }) {
                rightDriver = standings.sortedBy { it.position }.drop(1).firstOrNull()
            }
        }
    }

    val raceByRound = remember(races) { races.associateBy { it.round } }
    val left = leftDriver
    val right = rightDriver
    val leftColor = left?.let { getTeamColorById(it.constructorId) } ?: MaterialTheme.colorScheme.primary
    val rightColor = right?.let { getTeamColorById(it.constructorId) } ?: MaterialTheme.colorScheme.primary
    val allRaceResults = resultsByRound.values.flatMap { it.raceResults }
    val leftStats = left?.let { buildDriverStats(allRaceResults, it.driverCode) }
    val rightStats = right?.let { buildDriverStats(allRaceResults, it.driverCode) }
    val qualifyingH2H = if (left != null && right != null) {
        buildQualifyingH2HByRound(resultsByRound, left.driverCode, right.driverCode)
    } else {
        Pair(0, 0)
    }
    val roundComparisons = if (left != null && right != null) {
        resultsByRound.toSortedMap().mapNotNull { (round, roundResults) ->
            val leftResult = roundResults.raceResults.find {
                it.driverCode.equals(left.driverCode, ignoreCase = true)
            }
            val rightResult = roundResults.raceResults.find {
                it.driverCode.equals(right.driverCode, ignoreCase = true)
            }
            if (leftResult == null && rightResult == null) return@mapNotNull null
            val race = raceByRound[round]
            RoundComparison(
                round = round,
                flag = race?.flagEmoji ?: "🏁",
                raceShortName = race?.shortName ?: race?.name ?: "Round $round",
                leftResult = leftResult,
                rightResult = rightResult
            )
        }
    } else {
        emptyList()
    }

    Scaffold(
        topBar = { RDTopBar("Head to head", onBack) },
        containerColor = Color.Transparent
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DriverSelectorDropdown(
                        label = "Driver A",
                        selected = left,
                        drivers = standings,
                        onSelected = { leftDriver = it },
                        modifier = Modifier.weight(1f)
                    )
                    DriverSelectorDropdown(
                        label = "Driver B",
                        selected = right,
                        drivers = standings,
                        onSelected = { rightDriver = it },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (standings.isEmpty()) {
                item {
                    HeadToHeadEmptyState("Driver standings aren't available yet — check your connection and try again")
                }
            } else if (left != null && right != null) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RDPortrait(profiles[left.driverCode]?.headshots.orEmpty(), left.driverCode, leftColor, Modifier.size(110.dp))
                        RDPortrait(profiles[right.driverCode]?.headshots.orEmpty(), right.driverCode, rightColor, Modifier.size(110.dp))
                    }
                    HeadToHeadVsDivider(left, right, leftColor, rightColor)
                }

                item { HeadToHeadSectionHeader("Stats Comparison") }
                item {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            ComparisonStatRow("Championship Position", "P${left.position}", "P${right.position}", left.position < right.position, right.position < left.position)
                            ComparisonStatRow("Total Points", formatPoints(left.points), formatPoints(right.points), left.points > right.points, right.points > left.points)
                            ComparisonStatRow("Races Completed", (leftStats?.racesCompleted ?: 0).toString(), (rightStats?.racesCompleted ?: 0).toString(), (leftStats?.racesCompleted ?: 0) > (rightStats?.racesCompleted ?: 0), (rightStats?.racesCompleted ?: 0) > (leftStats?.racesCompleted ?: 0))
                            ComparisonStatRow("Wins", (leftStats?.wins ?: 0).toString(), (rightStats?.wins ?: 0).toString(), (leftStats?.wins ?: 0) > (rightStats?.wins ?: 0), (rightStats?.wins ?: 0) > (leftStats?.wins ?: 0))
                            ComparisonStatRow("Podiums", (leftStats?.podiums ?: 0).toString(), (rightStats?.podiums ?: 0).toString(), (leftStats?.podiums ?: 0) > (rightStats?.podiums ?: 0), (rightStats?.podiums ?: 0) > (leftStats?.podiums ?: 0))
                            ComparisonStatRow("Best Finish", leftStats?.bestFinish?.let { "P$it" } ?: "-", rightStats?.bestFinish?.let { "P$it" } ?: "-", compareNullableLowerWins(leftStats?.bestFinish, rightStats?.bestFinish), compareNullableLowerWins(rightStats?.bestFinish, leftStats?.bestFinish))
                            ComparisonStatRow("Avg Finish Position", leftStats?.averageFinish?.let { "%.1f".format(it) } ?: "-", rightStats?.averageFinish?.let { "%.1f".format(it) } ?: "-", compareNullableLowerWins(leftStats?.averageFinish, rightStats?.averageFinish), compareNullableLowerWins(rightStats?.averageFinish, leftStats?.averageFinish))
                            ComparisonStatRow("Qualifying H2H", qualifyingH2H.first.toString(), qualifyingH2H.second.toString(), qualifyingH2H.first > qualifyingH2H.second, qualifyingH2H.second > qualifyingH2H.first)
                        }
                    }
                }

                item { HeadToHeadSectionHeader("Round By Round") }
                if (roundComparisons.isEmpty()) {
                    item { HeadToHeadEmptyState("No shared race results yet") }
                } else {
                    items(roundComparisons, key = { it.round }) { comparison ->
                        RoundComparisonRow(
                            comparison = comparison,
                            leftCode = left.driverCode,
                            rightCode = right.driverCode,
                            leftColor = leftColor,
                            rightColor = rightColor
                        )
                    }
                }
            } else {
                item { HeadToHeadEmptyState("Driver standings unavailable") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DriverSelectorDropdown(
    label: String,
    selected: DashboardStanding?,
    drivers: List<DashboardStanding>,
    onSelected: (DashboardStanding) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label + (selected?.let { " · ${it.driverCode}" } ?: ""), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selected?.let { "${it.firstName} ${it.lastName}" } ?: "Select driver",
                        fontSize = 13.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            }
        }
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            drivers.sortedBy { it.position }.forEach { driver ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "${driver.driverCode} - ${driver.firstName} ${driver.lastName}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = rememberHapticClick(RDHaptic.Tick) {
                        onSelected(driver)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun HeadToHeadVsDivider(
    left: DashboardStanding,
    right: DashboardStanding,
    leftColor: Color,
    rightColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(left.driverCode, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = leftColor)
        Spacer(Modifier.width(18.dp))
        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface) {
            Text(
                "VS",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        Spacer(Modifier.width(18.dp))
        Text(right.driverCode, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = rightColor)
    }
}

@Composable
private fun HeadToHeadSectionHeader(title: String) {
    Text(
        text = title.lowercase().replaceFirstChar { it.uppercase() },
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 16.dp)
    )
}

@Composable
private fun ComparisonStatRow(
    label: String,
    leftValue: String,
    rightValue: String,
    leftWins: Boolean,
    rightWins: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = leftValue,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (leftWins) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.weight(1.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = rightValue,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (rightWins) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

@Composable
private fun RoundComparisonRow(
    comparison: RoundComparison,
    leftCode: String,
    rightCode: String,
    leftColor: Color,
    rightColor: Color
) {
    // A classified finisher beats a driver who retired; two retirements are a draw.
    fun rank(r: RaceResult?): Int? = r?.takeIf { it.started }?.let {
        if (it.isClassifiedFinish) it.position else Int.MAX_VALUE
    }
    val leftRank = rank(comparison.leftResult)
    val rightRank = rank(comparison.rightResult)
    val leftWins = leftRank != null && rightRank != null && leftRank < rightRank
    val rightWins = leftRank != null && rightRank != null && rightRank < leftRank
    val leftPosition = comparison.leftResult?.takeIf { it.isClassifiedFinish }?.position
    val rightPosition = comparison.rightResult?.takeIf { it.isClassifiedFinish }?.position
    val leftLabel = comparison.leftResult?.let { raceChipLabel(it) }
    val rightLabel = comparison.rightResult?.let { raceChipLabel(it) }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "R${comparison.round}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(34.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${comparison.flag} ${comparison.raceShortName}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$leftCode vs $rightCode",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                )
            }
            FinishPositionChip(leftPosition, leftLabel, leftWins, leftColor)
            Spacer(Modifier.width(8.dp))
            FinishPositionChip(rightPosition, rightLabel, rightWins, rightColor)
        }
    }
}

private fun raceChipLabel(result: RaceResult): String =
    if (result.isClassifiedFinish) "P${result.position}" else result.status

@Composable
private fun FinishPositionChip(position: Int?, label: String?, isWinner: Boolean, teamColor: Color) {
    val color = when (position) {
        1 -> Color(0xFFFFD700)
        2 -> Color(0xFFC0C0C0)
        3 -> Color(0xFFCD7F32)
        in 4..10 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (isWinner) teamColor.copy(alpha = 0.18f) else color.copy(alpha = 0.1f)
    ) {
        Text(
            text = label ?: "-",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isWinner) teamColor else color,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun HeadToHeadEmptyState(message: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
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

private fun buildDriverStats(results: List<RaceResult>, driverCode: String): DriverH2HStats {
    val driverResults = results.filter {
        it.driverCode.equals(driverCode, ignoreCase = true) && it.position > 0 && it.started
    }
    // Only classified finishes count towards finishing-position stats.
    val finishes = driverResults.filter { it.isClassifiedFinish }
    return DriverH2HStats(
        racesCompleted = finishes.size,
        wins = finishes.count { it.position == 1 },
        podiums = finishes.count { it.position in 1..3 },
        bestFinish = finishes.minOfOrNull { it.position },
        averageFinish = finishes.takeIf { it.isNotEmpty() }?.map { it.position }?.average()
    )
}

private fun buildQualifyingH2HByRound(
    resultsByRound: Map<Int, com.sana.racedash.data.RoundResults>,
    leftCode: String,
    rightCode: String
): Pair<Int, Int> {
    var leftWins = 0
    var rightWins = 0
    resultsByRound.values.forEach { roundResults ->
        val left = roundResults.qualiResults.find { it.driverCode.equals(leftCode, ignoreCase = true) }
        val right = roundResults.qualiResults.find { it.driverCode.equals(rightCode, ignoreCase = true) }
        if (left != null && right != null && left.position > 0 && right.position > 0) {
            if (left.position < right.position) leftWins++
            if (right.position < left.position) rightWins++
        }
    }
    return Pair(leftWins, rightWins)
}

private fun formatPoints(points: Float): String {
    return if (points % 1f == 0f) points.toInt().toString() else "%.1f".format(points)
}

private fun <T : Comparable<T>> compareNullableLowerWins(left: T?, right: T?): Boolean {
    return left != null && (right == null || left < right)
}
