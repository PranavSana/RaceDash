package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed
import java.time.format.DateTimeFormatter

/** One request's value or error, with a retry that bypasses the cache. */
internal class Load<T>(val value: T?, val error: String?, val retry: () -> Unit)

@Composable
internal fun <T> rememberLoad(key: Any?, load: suspend (Boolean) -> T): Load<T> {
    var attempt by remember(key) { mutableIntStateOf(0) }
    var data by remember(key, attempt) { mutableStateOf<T?>(null) }
    var error by remember(key, attempt) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, attempt) {
        try { data = load(attempt > 0) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: java.net.UnknownHostException) { error = "You're offline. Connect and try again." }
        catch (e: Exception) { error = e.message ?: "Couldn't load this data" }
    }
    return Load(data, error) { attempt++ }
}

@Composable
internal fun LoadStatus(load: Load<*>, waiting: String = "Loading") {
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (load.error != null) {
            Caption(load.error, maxLines = 3)
            Spacer(Modifier.height(12.dp))
            PillButton("Try again", load.retry, primary = false)
        } else {
            CircularProgressIndicator(color = AccentRed, strokeWidth = 3.dp)
            Caption(waiting, Modifier.padding(top = 14.dp))
        }
    }
}

@Composable
internal fun <T> Loaded(key: Any, load: suspend (Boolean) -> T, waiting: String = "Loading", content: @Composable (T) -> Unit) {
    val state = rememberLoad(key, load)
    val value = state.value
    if (value != null) content(value) else LoadStatus(state, waiting)
}

/** A past race weekend as one scrolling page: the race, then every session's classification, the race's charts and its timeline. */
@Composable
fun HistoricalRaceScreen(repository: HistoricalRepository, meetingKey: Int, title: String, onBack: () -> Unit, onCommunity: (() -> Unit)? = null, catalogRace: CatalogRace? = null, trackingActions: (@Composable () -> Unit)? = null,
    loadTelemetry: (() -> kotlinx.coroutines.flow.Flow<Result<TelemetryData>>)? = null,
    onCircuit: (() -> Unit)? = null, onFeature: OpenFeature? = null
) {
    val sessions = rememberLoad(meetingKey) { refresh -> repository.sessions(meetingKey, refresh, catalogRace?.season) }
    val listed = sessions.value.orEmpty()
    val raceSession = listed.firstOrNull { it.name == "Race" }
    var selectedKey by rememberSaveable(meetingKey) { mutableIntStateOf(0) }
    var tab by rememberSaveable(meetingKey) { mutableIntStateOf(0) }
    var section by rememberSaveable(meetingKey) { mutableStateOf(TimelineSection.RaceControl) }
    val selected = listed.firstOrNull { it.key == selectedKey } ?: raceSession ?: listed.lastOrNull()
    val rows = rememberLoad(selected?.key) { refresh -> selected?.let { repository.results(it, refresh) }.orEmpty() }
    // The charts order drivers and colour teams from the race itself, whichever session is on show.
    val raceRows = rememberLoad(raceSession?.key.takeIf { tab != 0 }) { refresh -> raceSession?.takeIf { tab != 0 }?.let { repository.results(it, refresh) }.orEmpty() }
    val results = raceRows.value.orEmpty().map { RaceResult(it.position, it.code, it.name, it.team, it.primary, "", 0, it.primary.takeIf { p -> p in setOf("DNF", "DNS", "DSQ") } ?: "Finished") }
    val analysed = selected != null && (selected.name == "Qualifying" || selected.name.startsWith("Practice"))
    val flow = remember(meetingKey, loadTelemetry != null && (tab != 0 || analysed)) { if (tab != 0 || analysed) loadTelemetry?.invoke() else null }
    val analytics = flow?.collectAsState(initial = Result.Loading)?.value
    val telemetry = (analytics as? Result.Success)?.data

    Column(Modifier.fillMaxSize()) {
        RDTopBar("Race results", onBack)
        LazyColumn(Modifier.fillMaxSize().testTag("historical-race-content"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            item(key = "race") {
                if (catalogRace != null) RDLabel("Round ${catalogRace.round} · ${catalogRace.date.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}", Modifier.padding(top = 16.dp))
                RDDisplay(title, Modifier.padding(top = 8.dp), size = 28)
                if (catalogRace != null) {
                    Caption(listOf(catalogRace.circuit.name, catalogRace.circuit.location).filter { it.isNotBlank() }.distinct().joinToString(" · "), Modifier.padding(top = 4.dp), maxLines = 3)
                    catalogRace.circuit.outlineKey?.let { RDCircuit(it, Modifier.fillMaxWidth().padding(top = 14.dp).height(168.dp), results = true) }
                }
                if (onFeature != null) RaceExtras(meetingKey, title, onFeature, Modifier.padding(top = 14.dp))
                if (trackingActions != null) Box(Modifier.padding(top = 14.dp)) { trackingActions() }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onCommunity != null) PillButton(if (trackingActions != null) "Race discussion" else "Community rating", onCommunity, Modifier.weight(1f), primary = false)
                    if (onCircuit != null) PillButton("Circuit history", onCircuit, Modifier.weight(1f), primary = false)
                }
                if (loadTelemetry != null) RDTabs(listOf("Results", "Telemetry", "Timeline"), tab, { tab = it }, Modifier.padding(top = 20.dp, bottom = 12.dp))
                else Spacer(Modifier.height(20.dp))
            }
            if (tab != 0) when (analytics) {
                is Result.Success -> if (tab == 1) raceTelemetryTab(analytics.data, results, true)
                    else raceTimelineTab(analytics.data, results, true, analytics.data.stints.maxOfOrNull { it.lapEnd } ?: 0, section) { section = it }
                is Result.Error -> item(key = "analytics-error") { RDState("Race data unavailable", "Connect to load laps, stops and race control.") }
                else -> item(key = "analytics-loading") { RDState("Loading race data", "Laps, stops and race control for this race.") }
            } else if (selected == null) item(key = "sessions") {
                if (sessions.value == null) LoadStatus(sessions, "Finding the sessions") else Caption("No sessions found for this weekend")
            } else {
                item(key = "session-picker") {
                    ScrollablePills(listed.map { it.name }, listed.indexOf(selected), { selectedKey = listed[it].key }, Modifier.padding(bottom = 8.dp))
                }
                val qualifying = telemetry?.qualifying?.takeIf { selected.name == "Qualifying" }
                val practice = telemetry?.practicePace?.takeIf { it.session == selected.name }
                if (qualifying != null) item(key = "qualifying") { QualifyingDeepDive(qualifying) }
                if (practice != null) item(key = "practice") { PracticePaceCard(practice) }
                val classification = rows.value
                if (classification == null) item(key = "classification-loading") { LoadStatus(rows) }
                else if (classification.isEmpty()) item(key = "classification-empty") { Caption("No results for this session", Modifier.padding(vertical = 24.dp)) }
                else items(classification, key = { "${selected.key}-${it.position}-${it.code}" }) { row ->
                    val deleted = qualifying?.events.orEmpty().count { it.kind == "lapDeletion" && it.driverCode == row.code }
                    ResultLine(row.position, row.code, row.name, row.team, listOf(row.team, row.note).filter { it.isNotBlank() }.joinToString("  ·  "),
                        below = if (deleted == 0) null else ({ Caption(plural(deleted, "lap deleted", "laps deleted")) })) {
                        Text(row.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
                        if (row.secondary.isNotBlank()) Caption(row.secondary)
                    }
                }
            }
        }
    }
}
