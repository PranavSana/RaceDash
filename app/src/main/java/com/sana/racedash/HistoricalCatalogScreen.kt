package com.sana.racedash

import com.sana.racedash.community.RaceTrackingActions
import com.sana.racedash.community.TrackingRacePageGate
import com.sana.racedash.community.trackingRace
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

class HistoricalCatalogViewModel(
    private val id: String,
    private val repository: RaceCatalogRepository,
    private val checkCommunity: Boolean = true
) : ViewModel() {
    val historical = repository.historical
    fun telemetry(race: CatalogRace) = repository.telemetry(race)
    private val mutable = MutableStateFlow<Result<CatalogRaceDetail>>(Result.Loading)
    val state = mutable.asStateFlow()
    private val available = MutableStateFlow(false)
    val communityAvailable = available.asStateFlow()
    private var job: Job? = null
    init { load() }
    fun load() {
        job?.cancel()
        job = viewModelScope.launch {
            mutable.value = Result.Loading
            try {
                mutable.value = Result.Success(repository.race(id))
                if (checkCommunity) {
                    available.value = communityResult { CommunityRepository().hasCompletedRace(id) }.getOrDefault(false)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutable.value = Result.Error("Couldn’t load this race. Check your connection and try again.") }
        }
    }
}

@Composable
fun HistoricalCatalogScreen(viewModel: HistoricalCatalogViewModel, onBack: () -> Unit, onCommunity: ((String) -> Unit)?, onRate: ((String) -> Unit)? = null, onCircuit: ((String) -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val communityAvailable by viewModel.communityAvailable.collectAsStateWithLifecycle()
    when (val result = state) {
        Result.Loading -> Column { RDTopBar("Race results", onBack); RDState("Loading race", "Loading race history.") }
        is Result.Error -> Column { RDTopBar("Race results", onBack); RDState("Race unavailable", result.message, viewModel::load) }
        is Result.Success -> {
            val detail = result.data
            val race = detail.race
            val community: (() -> Unit)? = if (race.completed && communityAvailable && onCommunity != null) ({ onCommunity(race.id) }) else null
            val metadata = race.trackingRace()
            val rate = { onRate?.invoke(race.id); Unit }
            val actions: (@Composable () -> Unit)? = if (race.completed && communityAvailable && onRate != null) {
                { RaceTrackingActions(metadata, rate) }
            } else null
            TrackingRacePageGate(metadata.takeIf { actions != null }, race.id, onBack, rate) {
                val circuit = race.circuit.ref?.let { ref -> onCircuit?.let { open -> { open(ref) } } }
                val telemetry = viewModel.telemetry(race)
                if (race.source == RaceCatalogSource.RTDB_ARCHIVE && race.currentRace != null) {
                    var session by remember { mutableStateOf<String?>(null) }
                    val selected = session
                    if (selected != null) SessionResultScreen(race.currentRace, selected, detail.bffResults, { session = null }, telemetry)
                    else RaceDetailScreen(race.currentRace, detail.bffResults, onSessionClick = { session = it }, onCommunity = community,
                        onBack = onBack, trackingActions = actions, loadTelemetry = telemetry?.let { flow -> { _ -> flow } }, onCircuit = circuit)
                } else if (race.meetingKey != null) {
                    HistoricalRaceScreen(viewModel.historical, race.meetingKey, "${race.name} ${race.season}", onBack, community, race, actions,
                        loadTelemetry = telemetry?.let { { it } }, onCircuit = circuit)
                } else LegacyRaceDetail(detail, onBack, community, actions, circuit)
            }
        }
    }
}

@Composable
private fun LegacyRaceDetail(detail: CatalogRaceDetail, onBack: () -> Unit, onCommunity: (() -> Unit)?, trackingActions: (@Composable () -> Unit)?, onCircuit: (() -> Unit)?) {
    val race = detail.race
    val podium = remember(detail) { detail.classification.filter { it.position?.let { position -> position in 1..3 } == true } }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Race results", onBack)
        Box(Modifier.fillMaxWidth().weight(1f), Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("archive-results-list"),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    RDLabel("${race.season} · Round ${race.round}")
                    RDDisplay(race.name, Modifier.padding(vertical = 12.dp), size = 32)
                    Caption(race.date.format(DateTimeFormatter.ofPattern("d MMM yyyy")), maxLines = 2)
                    RDCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            CatalogCircuitThumbnail(race, Modifier.size(56.dp), allowEraPlate = false)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(race.circuit.name, color = RD.ink, fontWeight = FontWeight.Medium)
                                Caption(listOf(race.circuit.location, race.circuit.country)
                                    .filter { it.isNotBlank() }.joinToString(" · "), maxLines = 3)
                                onCircuit?.let { TextButton(onClick = it) { Text("Circuit history") } }
                            }
                        }
                    }
                }
                if (trackingActions != null) item("race-actions") { trackingActions() }
                if (onCommunity != null) item { PillButton(if (trackingActions != null) "Race discussion" else "Community rating", onCommunity, Modifier.fillMaxWidth(), primary = false) }
                if (podium.isNotEmpty()) item {
                    RDLabel("Podium", Modifier.padding(vertical = 8.dp))
                    RDCard(Modifier.fillMaxWidth()) {
                        podium.forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("P${row.position}", Modifier.width(40.dp), color = RD.ink, fontWeight = FontWeight.SemiBold)
                                Column(Modifier.weight(1f)) { Text(row.driverName, color = RD.ink); Caption(row.constructorName, maxLines = 2) }
                            }
                            HorizontalDivider(color = RD.hair)
                        }
                    }
                }
                item { RDLabel("Classification", Modifier.padding(vertical = 8.dp)) }
                items(detail.classification, key = { it.id }) { row -> LegacyClassificationRow(row) }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun LegacyClassificationRow(row: CatalogClassification) {
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(row.positionText ?: row.position?.toString() ?: "—", Modifier.width(32.dp), color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Column(Modifier.weight(1f)) {
                    if (row.driverCode != null) ResultDriverIdentity(row.driverCode, row.driverName, RD.secondary)
                    else Text(row.driverName, color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Caption(row.constructorName, maxLines = 2)
                }
            }
            val context = listOfNotNull(row.status, row.grid?.takeIf { it > 0 }?.let { "Grid $it" }, row.laps?.let { "$it laps" })
            if (context.isNotEmpty()) Caption(context.joinToString(" · "), maxLines = 3)
            val timing = listOfNotNull(row.time, row.points?.let { "$it pts" })
            if (timing.isNotEmpty()) Text(timing.joinToString(" · "), color = RD.ink, fontSize = 13.sp)
            val fastest = listOfNotNull(row.fastestLapTime?.let { "Fastest lap $it" }, row.fastestLap?.let { "Lap $it" }, row.fastestLapSpeed?.let { "$it km/h" })
            if (fastest.isNotEmpty()) Caption(fastest.joinToString(" · "), maxLines = 3)
        }
    }
}
