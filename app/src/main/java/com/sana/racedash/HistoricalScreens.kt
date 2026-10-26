package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed

/** Loading / error / content wrapper for one OpenF1 request, with a retry. */
@Composable
private fun <T> Loaded(key: Any, load: suspend () -> T, content: @Composable (T) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var data by remember(key, attempt) { mutableStateOf<T?>(null) }
    var error by remember(key, attempt) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, attempt) {
        try { data = load() } catch (e: Exception) { error = e.message ?: "Couldn't load this data" }
    }
    val value = data
    when {
        value != null -> content(value)
        error != null -> Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Caption(error.orEmpty(), maxLines = 2)
            Spacer(Modifier.height(12.dp))
            PillButton("Try again", { attempt++ }, primary = false)
        }
        else -> Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), Alignment.Center) { CircularProgressIndicator(color = AccentRed, strokeWidth = 3.dp) }
    }
}

/** Season body shown on the Races tab for a past year: standings, then every round. */
@Composable
fun HistoricalSeason(year: Int, onRaceClick: (HistMeeting) -> Unit) {
    var teams by remember(year) { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionHeader("$year standings")
            Row(Modifier.padding(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Drivers", { teams = false }, primary = !teams, selected = !teams)
                PillButton("Teams", { teams = true }, primary = teams, selected = teams)
            }
            Spacer(Modifier.height(8.dp))
            Loaded(year to teams, { if (teams) HistoricalRepository.teamStandings(year) else HistoricalRepository.driverStandings(year) }) { rows ->
                if (rows.isEmpty()) Caption("Standings aren't available for $year", modifier = Modifier.padding(ScreenPadding))
                RDCard(Modifier.padding(horizontal = ScreenPadding).fillMaxWidth()) {
                    rows.take(10).forEach { s ->
                        Column {
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${s.position}", fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                    color = if (s.position == 1) AccentRed else MaterialTheme.colorScheme.onBackground, modifier = Modifier.width(36.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (s.code.isNotEmpty()) Caption(s.team)
                                }
                                Text("%.0f pts".format(s.points), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = ScreenPadding))
                        }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            SectionHeader("$year races")
            Loaded(year, { HistoricalRepository.meetings(year) }) { meetings ->
                if (meetings.isEmpty()) Caption("No races found for $year", modifier = Modifier.padding(ScreenPadding))
                meetings.forEach { m -> HistMeetingRow(m) { onRaceClick(m) } }
            }
        }
    }
}

@Composable
private fun HistMeetingRow(m: HistMeeting, onClick: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = rememberHapticClick(onClick = onClick)).heightIn(min = 72.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).padding(6.dp), Alignment.Center) {
                SubcomposeAsyncImage(
                    model = m.circuitImage.ifBlank { null }, contentDescription = "${m.circuit} layout", contentScale = ContentScale.Fit,
                    loading = {}, error = { Text("🏁", fontSize = 24.sp) }, modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Caption("R${m.round} · ${m.circuit} · ${m.date}")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = ScreenPadding + 72.dp))
    }
}

/** A past race weekend: session pills (practice, qualifying, sprint, race) and the classification for the chosen one. */
@Composable
fun HistoricalRaceScreen(meetingKey: Int, title: String, onBack: () -> Unit, onCommunity: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Historical results", onBack)
        RDDisplay(title, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), size = 28)
        if (onCommunity != null) PillButton("Community rating", onCommunity, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), primary = false)
        Loaded(meetingKey, { HistoricalRepository.sessions(meetingKey) }) { sessions ->
            if (sessions.isEmpty()) { Caption("No sessions found", modifier = Modifier.padding(ScreenPadding)); return@Loaded }
            var selectedKey by rememberSaveable(meetingKey) { mutableIntStateOf((sessions.firstOrNull { it.name == "Race" } ?: sessions.last()).key) }
            val selected = sessions.firstOrNull { it.key == selectedKey } ?: sessions.last()
            ScrollablePills(sessions.map { it.name }, sessions.indexOf(selected), { selectedKey = sessions[it].key }, Modifier.padding(horizontal = ScreenPadding))
            Spacer(Modifier.height(8.dp))
            Loaded(selected.key, { HistoricalRepository.results(selected) }) { rows ->
                RDCard(Modifier.padding(horizontal = ScreenPadding).fillMaxWidth()) {
                    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                        if (rows.isEmpty()) item { Caption("No results for this session", modifier = Modifier.padding(ScreenPadding)) }
                        items(rows, key = { "${selected.key}-${it.position}-${it.code}" }) { r ->
                            Column {
                                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${r.position}", fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                        color = if (r.position == 1) AccentRed else MaterialTheme.colorScheme.onBackground, modifier = Modifier.width(36.dp))
                                    Column(Modifier.weight(1f)) {
                                        ResultDriverIdentity(r.code, r.name, getTeamColor(r.team))
                                        Caption(listOf(r.team, r.note).filter { it.isNotBlank() }.joinToString(" · "))
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(r.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground)
                                        if (r.secondary.isNotBlank()) Caption(r.secondary)
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
