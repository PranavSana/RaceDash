package com.sana.racedash

import com.sana.racedash.data.recapNumber
import com.sana.racedash.data.fmt
import com.sana.racedash.community.hasFinishedGrandPrix
import com.sana.racedash.data.OvertakesSummary
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.sana.racedash.ui.components.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.sana.racedash.data.QualiResult
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.RoundResults
import com.sana.racedash.data.TelemetryData
import com.sana.racedash.data.StintData
import com.sana.racedash.data.PitStopData
import com.sana.racedash.data.FastestLapData
import com.sana.racedash.data.RaceControlIncident
import com.sana.racedash.data.WeatherSummary
import com.sana.racedash.data.computeRaceRecap
import com.sana.racedash.data.racePoints
import com.sana.racedash.ui.share.RaceRecapShareCard
import com.sana.racedash.ui.share.RaceResultShareCard
import com.sana.racedash.ui.share.SharePreviewDialog
import com.sana.racedash.ui.share.raceResultShareData
import com.sana.racedash.ui.share.raceShareCaption
import com.sana.racedash.ui.theme.getTeamColorById
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class RaceDetailTab(val label: String) {
    Results("Results"),
    Schedule("Schedule"),
    Telemetry("Telemetry"),
    Timeline("Timeline")
}

/* ─────────────────────────────────────────────
   SCREEN
───────────────────────────────────────────── */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaceDetailScreen(
    race: Race,
    roundResults: RoundResults? = null,
    onSessionClick: (String) -> Unit = {},
    useLocalTime: Boolean = true,
    onCommunity: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onAddToCalendar: ((Session) -> Unit)? = null,
    onShareSchedule: (() -> Unit)? = null,
    onCopySchedule: (() -> Unit)? = null,
    onBack: () -> Unit,
    trackingActions: (@Composable () -> Unit)? = null,
    loadTelemetry: ((Int) -> kotlinx.coroutines.flow.Flow<com.sana.racedash.data.Result<TelemetryData>>)? = null,
    onCircuit: (() -> Unit)? = null,
    onFeature: OpenFeature? = null
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var selectedTab by androidx.compose.runtime.saveable.rememberSaveable(race.id) { mutableStateOf(if (race.status == SessionStatus.COMPLETED) RaceDetailTab.Results else RaceDetailTab.Schedule) }
    var timelineSection by remember { mutableStateOf(TimelineSection.RaceControl) }
    var showRaceRecap by remember { mutableStateOf(false) }

    // Session status is derived from the clock so LIVE / COMPLETED stay correct
    // between the backend's ~30-minute refreshes.
    val sessions = remember(race.sessions, now) {
        race.sessions.map { it.copy(status = it.statusAt(now)) }
    }

    val telemetryRequested = selectedTab == RaceDetailTab.Telemetry ||
        selectedTab == RaceDetailTab.Timeline || selectedTab == RaceDetailTab.Schedule
    val telemetryFlow = remember(race.round, telemetryRequested) {
        if (telemetryRequested) loadTelemetry?.invoke(race.round) else null
    }
    val lazyData by telemetryFlow?.collectAsState(initial = com.sana.racedash.data.Result.Loading)
        ?: remember { mutableStateOf(com.sana.racedash.data.Result.Loading) }
    val embedded = roundResults?.telemetry?.takeIf { it != TelemetryData() }
        ?: roundResults?.awardStats?.telemetry ?: TelemetryData()
    val telemetry = (lazyData as? com.sana.racedash.data.Result.Success<TelemetryData>)?.data
        ?.takeUnless { it == TelemetryData() } ?: embedded
    val recap = remember(race, roundResults, telemetry) { roundResults?.copy(telemetry = telemetry)?.let { computeRaceRecap(race, it) } }
    val raceIsCompleted = race.status == SessionStatus.COMPLETED ||
        (sessions.isNotEmpty() && sessions.all { it.status == SessionStatus.COMPLETED })

    val nextSession = if (raceIsCompleted) null
                     else sessions.firstOrNull { it.status != SessionStatus.COMPLETED }
    val liveSession = sessions.firstOrNull {
        it.status == SessionStatus.LIVE || it.status == SessionStatus.DELAYED
    }

    LaunchedEffect(Unit) {
        while (true) { now = LocalDateTime.now(); delay(30_000) }
    }

    fun isExpandable(sessionName: String): Boolean {
        return sessionName.startsWith("Practice", ignoreCase = true) ||
               sessionName.equals("Race", ignoreCase = true) ||
               sessionName.equals("Qualifying", ignoreCase = true) ||
               sessionName.equals("Sprint", ignoreCase = true) ||
               sessionName.equals("Sprint Qualifying", ignoreCase = true)
    }

    // Completed race with a classified result: the top-bar share offers the result card as well as the link.
    val resultCard = remember(race, roundResults, recap, raceIsCompleted) {
        if (!raceIsCompleted) null
        else roundResults?.let { raceResultShareData(race, it.raceResults, recap?.fastestLap ?: it.telemetry.fastestLaps.firstOrNull()) }
    }
    var shareMenu by remember { mutableStateOf(false) }
    var showResultCard by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Box {
                RDTopBar(if (raceIsCompleted) "Race results" else "Race preview", onBack,
                    onShare = if (resultCard != null) ({ shareMenu = true }) else onShare)
                Box(Modifier.align(Alignment.TopEnd).padding(end = 58.dp, top = 48.dp)) {
                    DropdownMenu(expanded = shareMenu, onDismissRequest = { shareMenu = false }) {
                        DropdownMenuItem(text = { Text("Share result card") }, onClick = { shareMenu = false; showResultCard = true })
                        onShare?.let { DropdownMenuItem(text = { Text("Share link") }, onClick = { shareMenu = false; it() }) }
                    }
                }
            }
        },
        containerColor = Color.Transparent
    ) { padding ->

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .testTag("race-detail-content"),
            contentPadding = PaddingValues(bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {

            item {
                RDLabel("Round ${race.round} · ${race.flagEmoji} ${race.name}", Modifier.padding(top = 16.dp, bottom = 10.dp))
                if (!raceIsCompleted) RDDisplay(race.shortName, Modifier.padding(top = 12.dp))
                RDCircuit(race.circuitName, Modifier.fillMaxWidth().height(if (raceIsCompleted) 168.dp else 236.dp)
                    .then(if (onCircuit == null) Modifier else Modifier.clickable(onClickLabel = "Open circuit archive", onClick = onCircuit)),
                    hero = !raceIsCompleted, results = true, unavailable = {
                        Icon(Icons.Outlined.Flag, "Circuit layout unavailable", Modifier.size(24.dp), tint = RD.tertiary)
                    })
            }

            if (onFeature != null && raceIsCompleted && race.meetingKey > 0) item(key = "race-extras") {
                RaceExtras(race.meetingKey, race.shortName, onFeature, Modifier.padding(top = 16.dp))
            }

            // ── Sprint Weekend Banner ──────────────────────────────────
            if (race.isSprintWeekend) {
                item { Spacer(Modifier.height(8.dp)) }
                item { SprintWeekendBanner() }
            }

            // ── Live Session Card ──────────────────────────────────────
            if (liveSession != null) {
                item { Spacer(Modifier.height(8.dp)) }
                item { LiveSessionCard(session = liveSession) }
            }

            // ── Schedule / Telemetry / Timeline ─────────────────────────
            item {
                Spacer(Modifier.height(24.dp))
                RDTabs(
                    labels = RaceDetailTab.values().map { it.label },
                    selected = selectedTab.ordinal,
                    onSelect = { selectedTab = RaceDetailTab.values()[it] }
                )
                Spacer(Modifier.height(16.dp))
            }

            // Results carry only a summary of the timing data, so wait for the full set instead of showing half of it.
            val waiting = telemetryFlow != null && lazyData is com.sana.racedash.data.Result.Loading
            if (waiting && (selectedTab == RaceDetailTab.Telemetry || selectedTab == RaceDetailTab.Timeline)) item {
                RDState("Loading race data", "Laps, stops and race control for this race.")
            } else when (selectedTab) {
                RaceDetailTab.Results -> {
                    recap?.let { data ->
                        item(key = "race-at-a-glance") { RaceAtAGlance(data) }
                        item(key = "share-race-recap") { PillButton("Share race recap", { showRaceRecap = true }) }
                    }

                    if (race.hasFinishedGrandPrix() && roundResults?.raceResults?.isNotEmpty() == true && onCommunity != null) item {
                        trackingActions?.invoke()
                        PillButton(if (trackingActions != null) "Race discussion" else "Community rating", onCommunity, Modifier.fillMaxWidth().padding(vertical = 12.dp), primary = false)
                    }
                    raceResultsTab(race, raceIsCompleted, roundResults, telemetry, onSessionClick)
                }
                RaceDetailTab.Schedule -> {
                    // ════════════════════════════════════════
                    // SCHEDULE VIEW
                    // ════════════════════════════════════════

                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { DetailSectionHeader("Weekend schedule") }
                            // One labelled menu for weekend-level actions instead of a row of icons.
                            if (!raceIsCompleted && (onShareSchedule != null || onCopySchedule != null)) {
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = rememberHapticClick(RDHaptic.Tick) { menu = true }, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Filled.MoreVert, "${race.name} schedule actions", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        onShareSchedule?.let { DropdownMenuItem(text = { Text("Share schedule") }, onClick = { menu = false; it() }) }
                                        onCopySchedule?.let { DropdownMenuItem(text = { Text("Copy schedule") }, onClick = { menu = false; it() }) }
                                    }
                                }
                            }
                        }
                    }
                    // The time zone is stated once here, not on every row.
                    item {
                        Text(RaceWeekend.timeZoneCaption(race, useLocalTime), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            modifier = Modifier.padding(bottom = 4.dp))
                    }

                    items(sessions.size) { i ->
                        val session = sessions[i]
                        val canExpand = isExpandable(session.name)

                        val canAddToCalendar = onAddToCalendar != null && (session.status == SessionStatus.SCHEDULED || session.status == SessionStatus.DELAYED)
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (canExpand) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = rememberHapticClick { onSessionClick(session.name) }) else Modifier)
                                    .heightIn(min = 60.dp).padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(session.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = RD.ink)
                                    Caption(formatDateTime(race.gmtOffsetSeconds?.takeIf { !useLocalTime }?.let { session.dateTime.toTrackTime(it) } ?: session.dateTime), Modifier.padding(top = 2.dp))
                                }
                                if (session == liveSession) {
                                    LiveBadge()
                                } else if (session == nextSession && liveSession == null &&
                                    session.status != SessionStatus.COMPLETED && race.status != SessionStatus.COMPLETED) {
                                    StatusPill("Next", highlighted = true)
                                } else if (session.status == SessionStatus.COMPLETED && canExpand) {
                                    Caption("Results")
                                    Icon(Icons.Filled.ChevronRight, null, Modifier.size(20.dp), tint = RD.secondary)
                                } else if (session.status == SessionStatus.COMPLETED) {
                                    Caption("Done")
                                } else if (session.status != SessionStatus.SCHEDULED) {
                                    StatusPill(session.status.name.lowercase().replaceFirstChar { it.uppercase() })
                                }
                                // Only sessions that can still be attended get a calendar action; each is named for screen readers.
                                if (canAddToCalendar) {
                                    IconButton(onClick = rememberHapticClick(RDHaptic.Tick) { onAddToCalendar?.invoke(session) }, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Filled.DateRange, "Add ${session.name} to calendar", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                                    }
                                }
                            }
                            HorizontalDivider(color = RD.hair)
                        }
                    }

                    telemetry.practicePace?.let { pace ->
                        item(key = "practice-long-run") { PracticePaceCard(pace) }
                    }
                    // Circuit Info
                    item { Spacer(Modifier.height(16.dp)) }
                    item { DetailSectionHeader("Circuit") }
                    item { AboutRaceCard(race, weather = telemetry.weather) }

                    // Only when last year's winner is actually known (new venues have none).
                    if (race.previousWinner.isNotBlank()) item {
                        val winner = roundResults?.raceResults?.firstOrNull { it.position == 1 }?.takeIf { raceIsCompleted }
                        DetailSectionHeader(if (winner != null) "Then and now" else "Last year's winner")
                        if (winner != null) ThenVsNowCard(race, winner) else PreviousWinnerCard(race)
                    }
                    val facts = trackFacts(race)
                    if (facts.isNotEmpty()) item { DetailSectionHeader("Circuit facts"); TrackFactsCard(facts) }
                    onCircuit?.let { open -> item { PillButton("Circuit history", open, Modifier.padding(top = 12.dp), primary = false) } }
                }

                RaceDetailTab.Telemetry -> raceTelemetryTab(telemetry, roundResults?.raceResults.orEmpty(), raceIsCompleted)

                RaceDetailTab.Timeline -> raceTimelineTab(telemetry, roundResults?.raceResults.orEmpty(), raceIsCompleted, race.laps, timelineSection) { timelineSection = it }
            }
        }

        if (showResultCard) {
            val card = resultCard
            if (card != null) {
                SharePreviewDialog(fileLabel = "race_result_${race.round}", onDismiss = { showResultCard = false }, shareText = raceShareCaption(race)) {
                    RaceResultShareCard(card)
                }
            } else showResultCard = false
        }

        if (showRaceRecap) {
            if (recap != null) {
                SharePreviewDialog(
                    fileLabel = "race_recap_${race.round}",
                    onDismiss = { showRaceRecap = false }
                ) {
                    RaceRecapShareCard(recap = recap)
                }
            } else {
                showRaceRecap = false
            }
        }
    }
}


/* ─────────────────────────────────────────────
   SPRINT WEEKEND BANNER
───────────────────────────────────────────── */

@Composable
fun SprintWeekendBanner() {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFFFF9800).copy(alpha = 0.13f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Bolt, null, tint = Color(0xFFFF9800), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Sprint weekend", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
                Caption("A shorter race for points, the day before the Grand Prix", maxLines = 2)
            }
        }
    }
}

/* ─────────────────────────────────────────────
   LIVE SESSION CARD
───────────────────────────────────────────── */

@Composable
fun LiveSessionCard(session: Session) {
    val alpha = if (rememberMotionEnabled()) rememberInfiniteTransition(label = "lp")
        .animateFloat(0.7f, 1f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a") else rememberUpdatedState(1f)
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = when (session.status) {
            SessionStatus.DELAYED -> Color(0xFFFF9800).copy(alpha = 0.13f)
            else -> Color(0xFFE10600).copy(alpha = 0.13f)
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(10.dp).clip(RoundedCornerShape(50))
                    .background(
                        when (session.status) {
                            SessionStatus.DELAYED -> Color(0xFFFF9800)
                            else -> Color(0xFFE10600).copy(alpha = alpha.value)
                        }
                    )
            )
            Spacer(Modifier.width(12.dp))
            Column {
                val label = when (session.status) {
                    SessionStatus.DELAYED -> "DELAYED"
                    else -> "LIVE NOW"
                }
                Text("${session.name}  ·  $label", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (session.status == SessionStatus.DELAYED) Color(0xFFFF9800) else Color(0xFFE10600))
                Text(
                    if (session.status == SessionStatus.DELAYED) "Session start time has been moved back" 
                    else "Results usually arrive about 75 min after the chequered flag",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }
    }
}

/* ─────────────────────────────────────────────
   RACE RESULT ROW
───────────────────────────────────────────── */

/** "Grid P5 ▲2" for a classified finisher; "Grid P5" otherwise; empty when the grid is unknown. */
internal fun gridSummary(result: RaceResult): String {
    if (result.grid <= 0) return ""
    val delta = result.grid - result.position
    val movement = when {
        !result.isClassifiedFinish -> ""
        delta > 0 -> " ▲$delta"
        delta < 0 -> " ▼${-delta}"
        else -> ""
    }
    return "Grid P${result.grid}$movement"
}

/** Winner in red, podium in ink, the rest quieter: legible on every theme, unlike gold and silver. */
@Composable
internal fun positionColor(position: Int): Color = when (position) { 1 -> RD.Red; 2, 3 -> RD.ink; else -> RD.secondary }

@Composable
internal fun ResultLine(position: Int, code: String, name: String, team: String, detail: String, below: (@Composable () -> Unit)? = null, trailing: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$position", Modifier.width(34.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = positionColor(position))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                ResultDriverIdentity(code, name, getTeamColor(team))
                Caption(detail)
                below?.invoke()
            }
            Column(horizontalAlignment = Alignment.End, content = trailing)
        }
        HorizontalDivider(color = RD.hair)
    }
}

@Composable
fun RaceResultRow(
    result: RaceResult,
    index: Int,
    points: Double = racePoints(result),
    fastestLapDriverCode: String = "",
    onShareClick: (() -> Unit)? = null
) {
    val fastest = fastestLapDriverCode.isNotEmpty() && result.driverCode.equals(fastestLapDriverCode, ignoreCase = true)
    ResultLine(result.position, result.driverCode, result.driverName, result.team, listOf(result.team, gridSummary(result)).filter { it.isNotEmpty() }.joinToString("  ·  "),
        below = if (!fastest) null else ({ Text("Fastest lap", color = RD.fastest, fontSize = 12.sp, fontWeight = FontWeight.Medium) })) {
        Text(if (result.time.equals("WINNER", ignoreCase = true)) "Winner" else result.time, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
        if (points > 0) Text("+${recapNumber(points)} pts", fontSize = 12.sp, color = RD.secondary)
        if (onShareClick != null) IconButton(onClick = rememberHapticClick(onClick = onShareClick)) { Icon(Icons.Filled.Share, "Share result", Modifier.size(18.dp), tint = RD.secondary) }
    }
}

@Composable
fun QualiResultRow(result: QualiResult, index: Int) {
    val times = listOf("Q1" to result.q1, "Q2" to result.q2, "Q3" to result.q3).filter { it.second.isNotBlank() && it.second != "—" }
    ResultLine(result.position, result.driverCode, result.driverName, result.team, result.team, below = {
        if (times.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            times.forEach { (label, time) -> Column { Text(label, fontSize = 11.sp, color = RD.secondary); Text(time, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = RD.ink) } }
        }
    }) {
        if (result.position == 1) Text("Pole", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
        else result.gapToPole?.let { Text("+%.3f".fmt(it), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RD.ink) }
        if (result.eliminatedIn.isNotBlank()) Caption("Out in ${result.eliminatedIn}")
    }
}

/* ─────────────────────────────────────────────
   TELEMETRY COMPONENTS
───────────────────────────────────────────── */

@Composable
fun TelemetrySectionHeader(title: String) {
    Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
}

fun compoundColor(compound: String): Color = when (compound.uppercase()) {
    "SOFT"         -> Color(0xFFE8002D)
    "MEDIUM"       -> Color(0xFFFFF200)
    "HARD"         -> Color(0xFFFFFFFF)
    "INTERMEDIATE" -> Color(0xFF39B54A)
    "WET"          -> Color(0xFF0067FF)
    else           -> Color(0xFF888888)
}

fun compoundForeground(compound: String): Color =
    if (compoundColor(compound).luminance() > 0.179f) Color.Black else Color.White

fun compoundInitial(compound: String): String = when (compound.uppercase()) {
    "SOFT"         -> "S"
    "MEDIUM"       -> "M"
    "HARD"         -> "H"
    "INTERMEDIATE" -> "I"
    "WET"          -> "W"
    else           -> "?"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FastestLapCard(lap: FastestLapData) {
    val splits = listOf("S1" to lap.sector1, "S2" to lap.sector2, "S3" to lap.sector3).filter { it.second.isNotBlank() && it.second != "—" }
        .map { (label, time) -> label to time.removePrefix("0:") } +
        if (lap.speedTrap > 0) listOf("Trap" to "${lap.speedTrap} km/h") else emptyList()
    ResultLine(lap.rank, lap.driverCode, lap.driverName, lap.team, lap.team, below = if (splits.isEmpty()) null else ({
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            splits.forEach { (label, value) -> Column { Text(label, fontSize = 11.sp, color = RD.secondary); Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = RD.ink) } }
        }
    })) {
        Text(lap.lapTime, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (lap.rank == 1) RD.fastest else RD.ink)
        Caption("Lap ${lap.lapNumber}")
    }
}

/** Every driver's stints on one lap axis, in finishing order. Segments show the compound and stint length. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TyreStrategyChart(stints: List<StintData>, raceResults: List<RaceResult>, totalLaps: Int) {
    val laps = maxOf(totalLaps, stints.maxOfOrNull { it.lapEnd } ?: 0, 1)
    val finish = raceResults.associate { it.driverCode.uppercase() to it.position }
    val drivers = stints.filter { it.driverCode.isNotBlank() }.groupBy { it.driverCode }.entries
        .sortedWith(compareBy({ finish[it.key.uppercase()] ?: Int.MAX_VALUE }, { it.key }))
    RDCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Tyre strategy", color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            FlowRow(Modifier.padding(top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("SOFT", "MEDIUM", "HARD", "INTERMEDIATE", "WET").filter { c -> stints.any { it.compound.equals(c, true) } }.forEach { compound ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CompoundDot(compound, 12.dp)
                        Text(compound.lowercase().replaceFirstChar { it.uppercase() }, Modifier.padding(start = 6.dp), color = RD.secondary, fontSize = 12.sp)
                    }
                }
            }
            drivers.forEach { (code, rows) ->
                val ordered = rows.sortedBy { it.lapStart }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).semantics(mergeDescendants = true) {
                    contentDescription = "$code: " + ordered.joinToString { "${it.compound.lowercase()} laps ${it.lapStart} to ${it.lapEnd}" }
                }, verticalAlignment = Alignment.CenterVertically) {
                    Text(code, Modifier.width(44.dp), color = RD.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.weight(1f).height(22.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        var next = 1
                        ordered.forEach { stint ->
                            val from = stint.lapStart.coerceIn(next, laps)
                            val length = (stint.lapEnd.coerceAtMost(laps) - from + 1)
                            if (length <= 0) return@forEach
                            if (from > next) Spacer(Modifier.weight((from - next).toFloat()))
                            Box(Modifier.weight(length.toFloat()).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(compoundColor(stint.compound))
                                .border(1.dp, RD.hair, RoundedCornerShape(4.dp)), Alignment.Center) {
                                if (length * 10 >= laps) Text("$length", color = compoundForeground(stint.compound), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            next = from + length
                        }
                        if (next <= laps) Spacer(Modifier.weight((laps - next + 1).toFloat()))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 44.dp, top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Caption("Lap 1"); Caption("Lap $laps")
            }
        }
    }
}

@Composable
internal fun CompoundDot(compound: String, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(compoundColor(compound)).border(1.dp, RD.tertiary, CircleShape))
}

@Composable
fun RaceIncidentRow(incident: RaceControlIncident) {
    val (icon, iconColor) = when {
        incident.flag == "RED" -> Icons.Filled.Warning to Color(0xFFE10600)
        incident.category == "SafetyCar" -> Icons.Filled.LocalShipping to Color(0xFFFFB300)
        incident.flag == "CHEQUERED" -> Icons.Filled.Flag to MaterialTheme.colorScheme.onBackground
        incident.message.uppercase().contains("DISQUALIFI") -> Icons.Filled.Block to Color(0xFFE10600)
        else -> Icons.Filled.Info to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("L${incident.lap}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(44.dp))
            Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(incident.message.ifEmpty { incident.flag.ifEmpty { incident.category } }, fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Every recorded change of place, with gains and losses per driver as bars either side of a centre line. */
@Composable
fun OvertakesCard(o: OvertakesSummary) {
    val rows = o.breakdown.filter { it.gained > 0 || it.lost > 0 }.sortedByDescending { it.gained }
    val most = rows.maxOfOrNull { maxOf(it.gained, it.lost) }?.coerceAtLeast(1) ?: 1
    RDCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(plural(o.totalOvertakes, "position change"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
            Caption("On track and through pit stops. Some may be missing from the timing feed.", maxLines = 3)
            if (rows.isEmpty()) o.topOvertakers.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ResultDriverIdentity(t.driverCode, t.driverName, getTeamColor(t.team), Modifier.weight(1f))
                    Text("${t.count}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, start = 44.dp)) { Caption("Lost", Modifier.weight(1f)); Caption("Gained") }
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clearAndSetSemantics { contentDescription = "${row.driverCode}, ${row.gained} gained, ${row.lost} lost" },
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(row.driverCode, Modifier.width(44.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
                        Text("${row.lost}", Modifier.width(28.dp), fontSize = 13.sp, color = RD.secondary)
                        Box(Modifier.weight(1f).height(8.dp), contentAlignment = Alignment.CenterEnd) {
                            Box(Modifier.fillMaxWidth(row.lost / most.toFloat()).fillMaxHeight().background(RD.loss, RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp)))
                        }
                        Spacer(Modifier.width(2.dp))
                        Box(Modifier.weight(1f).height(8.dp)) {
                            Box(Modifier.fillMaxWidth(row.gained / most.toFloat()).fillMaxHeight().background(RD.gain, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                        }
                        Text("${row.gained}", Modifier.width(28.dp), textAlign = TextAlign.End, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
                    }
                }
            }
        }
    }
}

@Composable
fun TimelinePitStopRow(pit: PitStopData) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(52.dp)) { Caption("Lap"); Text("${pit.lap}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = RD.ink) }
        Column(Modifier.weight(1f)) { ResultDriverIdentity(pit.driverCode, pit.driverName, getTeamColor(pit.team)); Caption(pit.team) }
        Column(horizontalAlignment = Alignment.End) {
            Text(if (pit.stopDuration > 0) "%.1fs".fmt(pit.stopDuration) else "—", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
            Caption(if (pit.laneDuration > 0) "%.1fs in pit lane".fmt(pit.laneDuration) else if (pit.stopDuration > 0) "Stationary" else "Not timed")
        }
    }
    HorizontalDivider(color = RD.hair)
}

@Composable
fun PitStopLeaderboard(pitStops: List<PitStopData>) {
    val ranked = pitStops.filter { it.stopDuration > 0 }.sortedBy { it.stopDuration }.take(3)
    if (ranked.isEmpty()) return
    RDCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Fastest pit stops", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
            ranked.forEachIndexed { index, pit ->
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}", Modifier.width(26.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = positionColor(index + 1))
                    Column(Modifier.weight(1f)) { ResultDriverIdentity(pit.driverCode, pit.driverName, getTeamColor(pit.team)); Caption("Lap ${pit.lap}") }
                    Text("%.1fs".fmt(pit.stopDuration), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (index == 0) RD.fastest else RD.ink)
                }
            }
        }
    }
}

/* ─────────────────────────────────────────────
   CIRCUIT & ABOUT CARDS
───────────────────────────────────────────── */

@Composable
fun AboutRaceCard(race: Race, weather: WeatherSummary? = null) {
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(race.circuitName, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(
                listOf(race.country, race.circuitType).filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            Spacer(Modifier.height(12.dp))
            com.sana.racedash.ui.components.CircuitInfoMap(race.circuitName, race.raceDateTime.year)
            if (race.laps > 0 && race.circuitLengthKm > 0.0) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    AboutStat("First race", race.firstRaceYear.toString())
                    AboutStat("Laps", race.laps.toString())
                    AboutStat("Length", "${"%.3f".fmt(race.circuitLengthKm)} km")
                    AboutStat("Distance", "${"%.0f".fmt(race.laps * race.circuitLengthKm)} km")
                }
            }

            if (weather != null) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (weatherIcon, weatherLabel) = if (weather.wasWetRace) {
                        Icons.Filled.Umbrella to "Wet race"
                    } else {
                        Icons.Filled.WbSunny to "Dry race"
                    }
                    Icon(
                        weatherIcon,
                        contentDescription = null,
                        tint = if (weather.wasWetRace) Color(0xFF4FC3F7) else Color(0xFFFFA726),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "$weatherLabel · ${"%.0f".fmt(weather.maxTrackTemp)}°C track · ${"%.0f".fmt(weather.avgAirTemp)}°C air",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
fun AboutStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Caption(label)
    }
}

@Composable
fun PreviousWinnerCard(race: Race) {
    RDCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.EmojiEvents, null, Modifier.size(24.dp), tint = RD.Red)
            Column(Modifier.padding(start = 14.dp)) {
                Caption("${race.previousWinnerYear} winner")
                Text(race.previousWinner, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = RD.ink)
            }
        }
    }
}

@Composable
private fun ThenVsNowCard(race: Race, winner: RaceResult) {
    val repeat = winner.driverName.equals(race.previousWinner, ignoreCase = true)
    val season = race.sourceSeason ?: race.raceDateUtc?.year ?: race.raceDateTime.year
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf(race.previousWinnerYear to race.previousWinner, season to winner.driverName).forEach { (year, name) ->
                    Column(Modifier.weight(1f)) { Caption("$year winner"); Text(name, Modifier.padding(top = 2.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = RD.ink) }
                }
            }
            Caption(if (repeat) "Won here two years running" else "A different winner this time", Modifier.padding(top = 10.dp), maxLines = 2)
        }
    }
}

/** Only facts that say something about this circuit; nothing is shown when there are none. */
internal fun trackFacts(race: Race): List<String> = buildList {
    if (race.circuitLengthKm > 6.0) add("One of the longest laps on the calendar at ${"%.3f".fmt(race.circuitLengthKm)} km")
    if (race.circuitLengthKm in .1..4.0) add("One of the shortest laps on the calendar at ${"%.3f".fmt(race.circuitLengthKm)} km")
    if (race.laps > 65) add("${race.laps} laps, so tyre life decides a lot here")
    if (race.firstRaceYear in 1..1969) add("Has hosted Grands Prix since ${race.firstRaceYear}")
    if (race.firstRaceYear > 0 && race.firstRaceYear == (race.sourceSeason ?: race.raceDateTime.year)) add("First Formula 1 race at this circuit")
    if (race.isSprintWeekend) add("Sprint weekend, with only one practice before qualifying")
}

@Composable
fun TrackFactsCard(facts: List<String>) {
    RDCard(Modifier.fillMaxWidth()) {
        facts.forEachIndexed { i, text ->
            if (i > 0) HorizontalDivider(color = RD.hair)
            Text(text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), fontSize = 14.sp, color = RD.ink)
        }
    }
}

@Composable
fun DetailSectionHeader(text: String) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
}

fun getTeamColor(team: String): Color = ConstructorBrand.resolve(team).color

fun teamNameToConstructorId(team: String): String = ConstructorBrand.resolve(team).id
