package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
private fun <T> Loaded(key: Any, load: suspend (Boolean) -> T, content: @Composable (T) -> Unit) {
    var attempt by remember(key) { mutableIntStateOf(0) }
    var data by remember(key, attempt) { mutableStateOf<T?>(null) }
    var error by remember(key, attempt) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, attempt) {
        try { data = load(attempt > 0) } catch (e: Exception) { error = e.message ?: "Couldn't load this data" }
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

/** A past race weekend: session pills (practice, qualifying, sprint, race) and the classification for the chosen one. */
@Composable
fun HistoricalRaceScreen(repository: HistoricalRepository, meetingKey: Int, title: String, onBack: () -> Unit, onCommunity: (() -> Unit)? = null, catalogRace: CatalogRace? = null, trackingActions: (@Composable () -> Unit)? = null,
    loadTelemetry: (() -> kotlinx.coroutines.flow.Flow<Result<TelemetryData>>)? = null,
    onCircuit: (() -> Unit)? = null
) {
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Historical results", onBack)
        RDDisplay(title, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), size = 28)
        if (catalogRace != null) {
            RDLabel("Round ${catalogRace.round} · ${catalogRace.date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy"))}", Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CatalogCircuitThumbnail(catalogRace, Modifier.size(48.dp), allowEraPlate = false)
                Caption(listOf(catalogRace.circuit.name, catalogRace.circuit.location, catalogRace.circuit.country)
                    .filter { it.isNotBlank() }.joinToString(" · "), Modifier.weight(1f).padding(start = 10.dp), maxLines = 3)
            }
        }
        if (onCircuit != null) PillButton("Circuit history", onCircuit, Modifier.padding(horizontal = 16.dp), primary = false)
        if (trackingActions != null) Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { trackingActions() }
        if (onCommunity != null) PillButton(if (trackingActions != null) "Race discussion" else "Community rating", onCommunity, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), primary = false)
        var raceTab by rememberSaveable(meetingKey) { mutableIntStateOf(0) }
        if (loadTelemetry != null) {
            RDTabs(listOf("Results", "Telemetry", "Timeline"), raceTab, { raceTab = it }, Modifier.padding(horizontal = 16.dp))
            if (raceTab != 0) {
                val flow = remember(meetingKey) { loadTelemetry() }
                val data by flow.collectAsState(initial = Result.Loading)
                var section by remember { mutableStateOf(TimelineSection.RaceControl) }
                LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                    when (val state = data) {
                        Result.Loading -> item { RDState("Loading race analytics", "Checking archived telemetry.") }
                        is Result.Error -> item { RDState("Race analytics unavailable", "Reconnect to load the archived telemetry.") }
                        is Result.Success -> {
                            val telemetry = state.data
                            val laps = telemetry.stints.maxOfOrNull { it.lapEnd } ?: 0
                            if (raceTab == 1) raceTelemetryTab(telemetry, emptyList(), true)
                            else raceTimelineTab(telemetry, emptyList(), true, laps, section) { section = it }
                        }
                    }
                }
                return@Column
            }
        }
        Loaded(meetingKey, { refresh -> repository.sessions(meetingKey, refresh, catalogRace?.season) }) { sessions ->
            if (sessions.isEmpty()) { Caption("No sessions found", modifier = Modifier.padding(ScreenPadding)); return@Loaded }
            var selectedKey by rememberSaveable(meetingKey) { mutableIntStateOf((sessions.firstOrNull { it.name == "Race" } ?: sessions.last()).key) }
            val selected = sessions.firstOrNull { it.key == selectedKey } ?: sessions.last()
            ScrollablePills(sessions.map { it.name }, sessions.indexOf(selected), { selectedKey = sessions[it].key }, Modifier.padding(horizontal = ScreenPadding))
            Spacer(Modifier.height(8.dp))
            Loaded(selected.key, { refresh -> repository.results(selected, refresh) }) { rows ->
                RDCard(Modifier.padding(horizontal = ScreenPadding).fillMaxWidth()) {
                    val sessionAnalytics = if (loadTelemetry != null &&
                        (selected.name == "Qualifying" || selected.name.startsWith("Practice"))) {
                        val flow = remember(meetingKey) { loadTelemetry() }
                        val state by flow.collectAsState(initial = Result.Loading)
                        state
                    } else null
                    val telemetry = (sessionAnalytics as? Result.Success)?.data
                    val qualifying = telemetry?.qualifying?.takeIf { selected.name == "Qualifying" }
                    val practice = telemetry?.practicePace?.takeIf { it.session == selected.name }
                    val classificationList = key(selected.key) { rememberLazyListState() }
                    LazyColumn(state = classificationList, contentPadding = PaddingValues(bottom = 24.dp)) {
                        item("session-analytics") {
                            when {
                                sessionAnalytics is Result.Loading -> Caption(
                                    "Loading session analytics", Modifier.padding(ScreenPadding))
                                qualifying != null -> QualifyingDeepDive(qualifying)
                                practice != null -> PracticePaceCard(practice)
                                else -> Unit
                            }
                        }
                        if (rows.isEmpty()) item { Caption("No results for this session", modifier = Modifier.padding(ScreenPadding)) }
                        items(rows, key = { "${selected.key}-${it.position}-${it.code}" }) { r ->
                            Column {
                                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${r.position}", fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                        color = if (r.position == 1) AccentRed else MaterialTheme.colorScheme.onBackground, modifier = Modifier.width(36.dp))
                                    Column(Modifier.weight(1f)) {
                                        ResultDriverIdentity(r.code, r.name, getTeamColor(r.team))
                                        Caption(listOf(r.team, r.note).filter { it.isNotBlank() }.joinToString(" · "))
                                        val deleted = qualifying?.events.orEmpty().count {
                                            it.kind == "lapDeletion" && it.driverCode == r.code
                                        }
                                        if (deleted > 0) Caption(plural(deleted, "lap deleted", "laps deleted"))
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
