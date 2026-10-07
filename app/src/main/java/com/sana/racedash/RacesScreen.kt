package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.saveable.rememberSaveable
import com.sana.racedash.data.HistMeeting
import com.sana.racedash.data.HistoricalRepository
import java.time.format.DateTimeFormatter

private val RowDate = DateTimeFormatter.ofPattern("d MMM")

/** The whole season at a glance: the next/live race up top, then upcoming and completed rounds with winners. */
@Composable
fun RacesScreen(
    viewModel: DashboardViewModel, onRaceClick: (Int) -> Unit, spoilerFreeMode: Boolean,
    onHistoricalRaceClick: (HistMeeting, Int) -> Unit = { _, _ -> }
) {
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val results by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = LocalDateTime.now() } }

    // The live season is whatever year the calendar is in; older seasons come from OpenF1 history.
    val currentSeason = remember(races) { races.firstOrNull()?.raceDateTime?.year ?: LocalDate.now().year }
    var season by rememberSaveable(currentSeason) { mutableIntStateOf(currentSeason) }

    Column(Modifier.fillMaxSize()) {
        LargeTitle("Races")
        LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(HistoricalRepository.seasons(currentSeason)) { y ->
                PillButton(y.toString(), { season = y }, primary = y == season)
            }
        }
        if (season != currentSeason) {
            HistoricalSeason(season) { m -> onHistoricalRaceClick(m, season) }
            return@Column
        }
        if (races.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Caption("Loading the calendar…") }
            return@Column
        }
        val sorted = remember(races) { races.sortedBy { it.round } }
        val upcoming = sorted.filter { r -> r.status != SessionStatus.COMPLETED && r.raceDateTime.isAfter(now.minusHours(3)) }
        val done = sorted.filterNot { it in upcoming }.reversed()

        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (upcoming.isNotEmpty()) {
                item { SectionHeader("Upcoming") }
                items(upcoming, key = { it.id }) { race ->
                    RaceRow(race, now, winnerCode = null, headshot = null, highlight = race == upcoming.first()) { onRaceClick(race.id) }
                }
            }
            if (done.isNotEmpty()) {
                item { SectionHeader("Results") }
                items(done, key = { it.id }) { race ->
                    val winner = results[race.round]?.raceResults?.firstOrNull { it.position == 1 }
                    RaceRow(
                        race, now,
                        winnerCode = winner?.driverCode.takeIf { !spoilerFreeMode },
                        headshot = winner?.let { profiles[it.driverCode]?.headshots }.takeIf { !spoilerFreeMode },
                        highlight = false
                    ) { onRaceClick(race.id) }
                }
            }
        }
    }
}

@Composable
private fun RaceRow(race: Race, now: LocalDateTime, winnerCode: String?, headshot: List<String>?, highlight: Boolean, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = ScreenPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Circuit icons are dark outlines on transparent, so they sit on a light tile.
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(6.dp), Alignment.Center) {
                // Some circuit icons 404 upstream: fall back to the flag so the tile is never blank.
                SubcomposeAsyncImage(
                    model = race.circuitImageUrl.ifBlank { null }, contentDescription = "${race.circuitName} layout", contentScale = ContentScale.Fit,
                    loading = {}, error = { Box(Modifier.fillMaxSize(), Alignment.Center) { Text(race.flagEmoji, fontSize = 24.sp) } },
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(race.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Caption("R${race.round} · ${race.city.ifBlank { race.country }} · ${race.raceDateTime.format(RowDate)}")
            }
            Spacer(Modifier.width(12.dp))
            when {
                winnerCode != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    DriverAvatar(headshot.orEmpty(), winnerCode, MaterialTheme.colorScheme.onBackground, 40.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(winnerCode, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                }
                highlight -> StatusPill("NEXT", highlighted = true)
                race.raceDateTime.isAfter(now) -> Caption(daysAway(race, now))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = ScreenPadding + 72.dp))
    }
}

internal fun daysAway(race: Race, now: LocalDateTime): String {
    val d = java.time.Duration.between(now, race.raceDateTime)
    return when {
        d.toDays() >= 1 -> "in ${d.toDays()}d"
        d.toHours() >= 1 -> "in ${d.toHours()}h"
        else -> "soon"
    }
}
