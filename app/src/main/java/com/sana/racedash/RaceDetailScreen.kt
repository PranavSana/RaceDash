package com.sana.racedash

import com.sana.racedash.data.OvertakesSummary
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.sana.racedash.ui.components.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.sana.racedash.data.ErgastRepository
import com.sana.racedash.data.QualiResult
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.QualifyingResult
import com.sana.racedash.data.RoundResults
import com.sana.racedash.data.TelemetryData
import com.sana.racedash.data.StintData
import com.sana.racedash.data.PitStopData
import com.sana.racedash.data.FastestLapData
import com.sana.racedash.data.RaceControlIncident
import com.sana.racedash.data.WeatherSummary
import com.sana.racedash.data.computeRaceRecap
import com.sana.racedash.ui.share.RaceRecapShareCard
import com.sana.racedash.ui.share.SharePreviewDialog
import com.sana.racedash.ui.theme.getTeamColorById
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun calculateF1Points(position: Int, isDnf: Boolean, totalDrivers: Int): Int {
    if (isDnf) return 0
    return when (position) {
        1  -> 25
        2  -> 18
        3  -> 15
        4  -> 12
        5  -> 10
        6  -> 8
        7  -> 6
        8  -> 4
        9  -> 2
        10 -> 1
        else -> 0
    }
}

fun calculateSprintPoints(position: Int, isDnf: Boolean): Int {
    if (isDnf) return 0
    return when (position) {
        1  -> 8
        2  -> 7
        3  -> 6
        4  -> 5
        5  -> 4
        6  -> 3
        7  -> 2
        8  -> 1
        else -> 0
    }
}

/**
 * Points for a Grand Prix classification row. Uses the official points reported by
 * OpenF1 when available; otherwise falls back to the standard table. There is no
 * fastest-lap bonus point — the FIA abolished it from 2025 — so the second value
 * is always false (kept so existing call sites keep their shape).
 */
fun computeDisplayPoints(
    result: RaceResult,
    @Suppress("UNUSED_PARAMETER") fastestLapDriverCode: String,
    pointsOverride: Int?
): Pair<Int, Boolean> {
    val points = pointsOverride
        ?: result.officialPoints
        ?: calculateF1Points(
            position = result.position,
            isDnf = !result.isClassifiedFinish,
            totalDrivers = 20
        )
    return Pair(points, false)
}

/** Points for a sprint classification row (official points first, then the sprint table). */
fun computeSprintDisplayPoints(result: RaceResult): Int =
    result.officialPoints ?: calculateSprintPoints(result.position, !result.isClassifiedFinish)

private enum class RaceDetailTab(val label: String) {
    Results("Results"),
    Schedule("Schedule"),
    Telemetry("Telemetry"),
    Timeline("Timeline")
}

/** Timeline sub-sections: each kind of event gets its own view instead of one mixed list. */
private enum class TimelineSection(val label: String) {
    RaceControl("Race control"), PitStops("Pit stops"), Overtakes("Overtakes"), Weather("Weather"), Strategy("Strategy")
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
    spoilerFree: Boolean = false,
    onBack: () -> Unit
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var selectedTab by remember { mutableStateOf(if (race.status == SessionStatus.COMPLETED) RaceDetailTab.Results else RaceDetailTab.Schedule) }
    var timelineSection by remember { mutableStateOf(TimelineSection.RaceControl) }
    var showRaceRecap by remember { mutableStateOf(false) }

    // Session status is derived from the clock so LIVE / COMPLETED stay correct
    // between the backend's ~30-minute refreshes.
    val sessions = remember(race.sessions, now) {
        race.sessions.map { it.copy(status = it.statusAt(now)) }
    }

    val telemetry       = roundResults?.telemetry ?: TelemetryData()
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

    Scaffold(
        topBar = { RDTopBar(if (raceIsCompleted) "Race results" else "Race preview", onBack) },
        containerColor = Color.Transparent
    ) { padding ->

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {

            item {
                if (raceIsCompleted && !spoilerFree) roundResults?.raceResults?.firstOrNull { it.position == 1 }?.let { winner ->
                    RDFooter("${winner.driverName} · ${winner.time}")
                }
                RDLabel("Round ${race.round} · ${race.flagEmoji} ${race.name}", Modifier.padding(top = 16.dp))
                if (!raceIsCompleted) RDDisplay(race.shortName, Modifier.padding(top = 12.dp))
                RDCircuit(race.circuitName, Modifier.fillMaxWidth().height(if (raceIsCompleted) 220.dp else 236.dp), hero = !raceIsCompleted)
                if (raceIsCompleted && !spoilerFree) {
                    val fastest = telemetry.fastestLaps.firstOrNull()
                    RDCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            RDLabel("Fastest lap")
                            RDDisplay(fastest?.lapTime?.takeIf { it.isNotBlank() } ?: "—", size = 56)
                        }
                        HorizontalDivider(color = RD.hair)
                        Caption(fastest?.let { "${it.driverName} · Lap ${it.lapNumber}" } ?: "Fastest lap not published for this round", Modifier.padding(14.dp), maxLines = 2)
                    }
                    if (roundResults?.raceResults?.isNotEmpty() == true) PillButton("Share race recap", { showRaceRecap = true }, Modifier.padding(top = 8.dp))
                }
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

            if (spoilerFree && selectedTab != RaceDetailTab.Schedule) {
                item { RDState("Spoiler-free mode", "Results and telemetry are hidden. Change this in Profile to reveal them.") }
            } else when (selectedTab) {
                RaceDetailTab.Results -> {
                    item { ScrollablePills(listOf("Race", "Qualifying") + if (race.isSprintWeekend) listOf("Sprint", "Sprint Qualifying") else emptyList(), 0, { index -> onSessionClick(listOf("Race", "Qualifying", "Sprint", "Sprint Qualifying")[index]) }) }
                    if (roundResults?.raceResults.isNullOrEmpty()) item { RDState(if (raceIsCompleted) "Results not published" else "Race yet to start", "Classification will appear when the session results are available.") }
                    else items(roundResults!!.raceResults.size) { index -> RaceResultRow(roundResults.raceResults[index], index, fastestLapDriverCode = telemetry.fastestLaps.firstOrNull()?.driverCode.orEmpty()) }
                }
                RaceDetailTab.Schedule -> {
                    // ════════════════════════════════════════
                    // SCHEDULE VIEW
                    // ════════════════════════════════════════

                    item { DetailSectionHeader("Weekend Schedule") }
                    item { Spacer(Modifier.height(4.dp)) }

                    items(sessions.size) { i ->
                        val session = sessions[i]
                        val canExpand = isExpandable(session.name)

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .then(
                                    if (canExpand) Modifier.clickable {
                                        onSessionClick(session.name)
                                    } else Modifier
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Session icon
                                Icon(
                                    imageVector = getSessionIcon(session.name),
                                    contentDescription = null,
                                    tint = if (canExpand)
                                        getSessionColor(session.name)
                                    else
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = session.name,
                                        fontSize = 15.sp,
                                        fontWeight = if (canExpand) FontWeight.SemiBold
                                                     else FontWeight.Normal,
                                        color = if (canExpand)
                                            MaterialTheme.colorScheme.onSurface
                                        else
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                    )
                                    Text(
                                        text = race.gmtOffsetSeconds.let { trackOffset ->
                                            if (useLocalTime || trackOffset == null) {
                                                formatDateTime(session.dateTime)
                                            } else {
                                                formatDateTime(session.dateTime.toTrackTime(trackOffset)) + " · track time"
                                            }
                                        },
                                        fontSize = 12.sp,
                                        color = if (canExpand)
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                        else
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                                    )
                                }
                                // Status badge or chevron
                                if (session == liveSession) {
                                    LiveBadge()
                                } else if (session == nextSession &&
                                           liveSession == null &&
                                           session.status != SessionStatus.COMPLETED &&
                                           race.status != SessionStatus.COMPLETED) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            "NEXT",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            modifier = Modifier.padding(
                                                horizontal = 8.dp, vertical = 3.dp
                                            )
                                        )
                                    }
                                } else if (session.status == SessionStatus.COMPLETED && canExpand) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color(0xFF2A2A2A)
                                        ) {
                                            Text(
                                                "Results",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(
                                                    horizontal = 8.dp, vertical = 3.dp
                                                )
                                            )
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            Icons.Filled.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else if (session.status == SessionStatus.COMPLETED && !canExpand) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFF1A1A1A)
                                    ) {
                                        Text(
                                            "Done",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                            modifier = Modifier.padding(
                                                horizontal = 8.dp, vertical = 3.dp
                                            )
                                        )
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFF1A2A1A)
                                    ) {
                                        Text(
                                            "Upcoming",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color(0xFF4CAF50),
                                            modifier = Modifier.padding(
                                                horizontal = 8.dp, vertical = 3.dp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Circuit Info
                    item { Spacer(Modifier.height(16.dp)) }
                    item { DetailSectionHeader("Circuit Info") }
                    item { AboutRaceCard(race, weather = roundResults?.telemetry?.weather) }

                    // Previous Winner / Then vs Now
                    item { Spacer(Modifier.height(8.dp)) }
                    item { DetailSectionHeader(if (raceIsCompleted) "Then vs. Now" else "Last Year's Winner") }
                    item {
                        val thisYearWinner = roundResults?.raceResults?.firstOrNull { it.position == 1 }
                        // Only when we actually know last year's winner (new venues have none).
                        if (race.previousWinner.isNotBlank()) {
                            if (raceIsCompleted && thisYearWinner != null) ThenVsNowCard(race = race, thisYearWinner = thisYearWinner)
                            else PreviousWinnerCard(race)
                        }
                    }

                    // Circuit Facts
                    item { Spacer(Modifier.height(8.dp)) }
                    item { DetailSectionHeader("Circuit Facts") }
                    item { TrackFactsCard(race) }
                }

                RaceDetailTab.Telemetry -> {
                    // Performance data: who was fastest, how the pace evolved, sectors and top speed.
                    if (telemetry.fastestLaps.isNotEmpty()) {
                        item { TelemetrySectionHeader(title = "⚡ FASTEST LAPS") }
                        items(telemetry.fastestLaps) { lap -> FastestLapCard(lap = lap) }
                    }
                    if (telemetry.lapTimes.isNotEmpty()) {
                        item { RaceAnalysisSection(lapTimes = telemetry.lapTimes, results = roundResults?.raceResults.orEmpty()) }
                    }
                    if (telemetry.sectorBests.isNotEmpty()) {
                        item { TelemetrySectionHeader(title = "⏱ SECTOR BESTS & IDEAL LAP") }
                        item { SectorBestsCard(telemetry.sectorBests) }
                    }
                    if (telemetry.topSpeeds.isNotEmpty()) {
                        item { TelemetrySectionHeader(title = "💨 TOP SPEEDS") }
                        item { TopSpeedsCard(telemetry.topSpeeds) }
                    }
                    if (telemetry.fastestLaps.isEmpty() && telemetry.lapTimes.isEmpty() &&
                        telemetry.sectorBests.isEmpty() && telemetry.topSpeeds.isEmpty()) {
                        item { EmptyHint(if (!raceIsCompleted) "Telemetry available after the race" else "Telemetry data not available for this race") }
                    }
                }

                RaceDetailTab.Timeline -> {
                    val sections = TimelineSection.values().filter { sec ->
                        when (sec) {
                            TimelineSection.RaceControl -> telemetry.raceControl.isNotEmpty()
                            TimelineSection.PitStops -> telemetry.pitStops.isNotEmpty()
                            TimelineSection.Overtakes -> telemetry.overtakes != null || telemetry.positions.isNotEmpty()
                            TimelineSection.Weather -> telemetry.weather != null
                            TimelineSection.Strategy -> telemetry.stints.isNotEmpty()
                        }
                    }
                    if (sections.isEmpty()) {
                        item { EmptyHint(if (!raceIsCompleted) "Timeline available after the race" else "Timeline data not available for this race") }
                    } else {
                        val active = if (timelineSection in sections) timelineSection else sections.first()
                        item {
                            RDTabs(
                                labels = sections.map { it.label },
                                selected = sections.indexOf(active),
                                onSelect = { timelineSection = sections[it] }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        when (active) {
                            TimelineSection.RaceControl -> {
                                item { Caption("${telemetry.raceControl.size} key events, in race order", modifier = Modifier.padding(vertical = 4.dp)) }
                                items(telemetry.raceControl.sortedBy { it.lap }, key = { "${it.lap}-${it.category}-${it.message}" }) { RaceIncidentRow(it) }
                            }
                            TimelineSection.PitStops -> {
                                item { PitStopLeaderboard(pitStops = telemetry.pitStops) }
                                item { TelemetrySectionHeader(title = "ALL STOPS BY LAP") }
                                items(
                                    telemetry.pitStops.sortedWith(compareBy<PitStopData> { it.lap }.thenBy { it.driverCode }),
                                    key = { "${it.driverCode}-${it.lap}-${it.stopDuration}" }
                                ) { TimelinePitStopRow(it) }
                            }
                            TimelineSection.Overtakes -> {
                                telemetry.overtakes?.let { o ->
                                    item { OvertakesCard(o) }
                                }
                                item { PositionSection(telemetry.positions, roundResults?.raceResults.orEmpty()) }
                            }
                            TimelineSection.Weather -> item { telemetry.weather?.let { WeatherTimelineCard(it) } }
                            TimelineSection.Strategy -> {
                                item { TelemetrySectionHeader(title = "TYRE STRATEGY") }
                                item { TyreStrategyChart(stints = telemetry.stints, totalLaps = race.laps) }
                                item {
                                    TelemetrySectionHeader(title = "RACE REPLAY")
                                    RaceReplayStintChart(stints = telemetry.stints, raceResults = roundResults?.raceResults.orEmpty(), totalLaps = race.laps)
                                }
                                if (telemetry.lapTimes.isNotEmpty()) {
                                    item { TelemetrySectionHeader(title = "TYRE PACE TREND") }
                                    item { TyreDegradationCard(telemetry.stints, telemetry.lapTimes) }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showRaceRecap) {
            val recap = roundResults?.let { computeRaceRecap(race, it) }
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
                Text("Sprint Weekend", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF9800))
                Text("Features a Sprint Race on Saturday", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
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
                    else "Session is currently in progress",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }
    }
}

/* ─────────────────────────────────────────────
   SESSION ROW
───────────────────────────────────────────── */

@Composable
fun SessionRow(
    session: Session,
    now: LocalDateTime,
    isNext: Boolean,
    isLive: Boolean
) {
    val accentColor = getSessionColor(session.name)
    val icon        = getSessionIcon(session.name)
    val isDone      = session.status == SessionStatus.COMPLETED
    val isCancelled = session.status == SessionStatus.CANCELLED
    val isDelayed   = session.status == SessionStatus.DELAYED

    val bgColor = when {
        isLive -> Color(0xFFE10600).copy(alpha = 0.10f)
        isDelayed -> Color(0xFFFF9800).copy(alpha = 0.10f)
        isNext -> accentColor.copy(alpha = 0.10f)
        else   -> MaterialTheme.colorScheme.surface
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth().then(if (isCancelled) Modifier.alpha(0.5f) else Modifier)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 13.dp, horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Accent bar
            if (isNext || isLive || isDelayed) {
                Box(
                    Modifier.width(3.dp).height(38.dp).clip(RoundedCornerShape(2.dp))
                        .background(
                            when {
                                isLive -> Color(0xFFE10600)
                                isDelayed -> Color(0xFFFF9800)
                                else -> accentColor
                            }
                        )
                )
                Spacer(Modifier.width(10.dp))
            } else {
                Spacer(Modifier.width(13.dp))
            }

            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDone || isCancelled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
                       else if (isLive) Color(0xFFE10600)
                       else if (isDelayed) Color(0xFFFF9800)
                       else accentColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(14.dp))

            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        session.name,
                        fontSize = 15.sp,
                        fontWeight = if (isNext || isLive || isDelayed) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isDone || isCancelled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                else MaterialTheme.colorScheme.onSurface
                    )
                    if (isNext && !isCancelled) { Spacer(Modifier.width(6.dp)); NextPill() }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    formatSessionTime(session.dateTime),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                )
            }

            StatusChip(status = session.status, isLive = isLive)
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

@Composable
fun RaceResultRow(
    result: RaceResult,
    index: Int,
    pointsOverride: Int? = null,
    fastestLapDriverCode: String = "",
    onShareClick: (() -> Unit)? = null
) {
    val posColor = when (result.position) {
        1 -> Color(0xFFFFD700)
        2 -> Color(0xFFC0C0C0)
        3 -> Color(0xFFCD7F32)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                Text("${result.position}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = posColor)
            }
            Spacer(Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(6.dp), color = readableTeamColor(getTeamColor(result.team)).copy(alpha = 0.18f)) {
                Text(result.driverCode, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = readableTeamColor(getTeamColor(result.team)), modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(result.driverName, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = listOf(result.team, gridSummary(result)).filter { it.isNotEmpty() }.joinToString("  ·  "),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                // Time with fastest lap indicator
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (fastestLapDriverCode.isNotEmpty() &&
                        result.driverCode.equals(fastestLapDriverCode, ignoreCase = true)) {
                        Text(
                            text = "⚡",
                            fontSize = 11.sp,
                            modifier = Modifier.padding(end = 3.dp)
                        )
                    }
                    Text(
                        text = result.time,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (fastestLapDriverCode.isNotEmpty() &&
                            result.driverCode.equals(fastestLapDriverCode, ignoreCase = true))
                            Color(0xFFAB20FD)  // Purple for fastest lap
                        else
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
                // Points
                val (totalPts, bonusPoint) = computeDisplayPoints(
                    result = result,
                    fastestLapDriverCode = fastestLapDriverCode,
                    pointsOverride = pointsOverride
                )
                val ptsText = if (totalPts > 0) "+$totalPts pts" else ""
                if (ptsText.isNotEmpty()) {
                    Text(
                        text = ptsText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (bonusPoint) Color(0xFFAB20FD)
                                else Color(0xFF4CAF50)
                    )
                }
            }
            if (onShareClick != null) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onShareClick) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share result",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun QualiResultRow(result: QualiResult, index: Int) {
    val posColor = when (result.position) {
        1 -> Color(0xFFFFD700)
        2 -> Color(0xFFC0C0C0)
        3 -> Color(0xFFCD7F32)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                    Text("${result.position}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = posColor)
                }
                Spacer(Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(6.dp), color = readableTeamColor(getTeamColor(result.team)).copy(alpha = 0.18f)) {
                    Text(result.driverCode, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = readableTeamColor(getTeamColor(result.team)), modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(result.driverName, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(result.team, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
                Column(horizontalAlignment = Alignment.End) {
                    result.gapToPole?.takeIf { result.position > 1 }?.let {
                        Text("+%.3f".format(it), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("to pole", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                    }
                    if (result.eliminatedIn.isNotBlank()) {
                        Text("OUT IN ${result.eliminatedIn}", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE57373))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf("Q1" to result.q1, "Q2" to result.q2, "Q3" to result.q3).forEach { (label, time) ->
                    if (time != "—") {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), fontWeight = FontWeight.Medium)
                            Text(time, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                        }
                    }
                }
            }
        }
    }
}

/* ─────────────────────────────────────────────
   TELEMETRY COMPONENTS
───────────────────────────────────────────── */

@Composable
fun TelemetrySectionHeader(title: String) {
    // "🏎 TYRE STRATEGY" -> "Tyre strategy": drop the emoji prefix and shout, keep the editorial headline.
    val text = title.dropWhile { !it.isLetter() }.lowercase().replaceFirstChar { it.uppercase() }
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
}

fun compoundColor(compound: String): Color = when (compound.uppercase()) {
    "SOFT"         -> Color(0xFFE8002D)
    "MEDIUM"       -> Color(0xFFFFF200)
    "HARD"         -> Color(0xFFFFFFFF)
    "INTERMEDIATE" -> Color(0xFF39B54A)
    "WET"          -> Color(0xFF0067FF)
    else           -> Color(0xFF888888)
}

fun compoundInitial(compound: String): String = when (compound.uppercase()) {
    "SOFT"         -> "S"
    "MEDIUM"       -> "M"
    "HARD"         -> "H"
    "INTERMEDIATE" -> "I"
    "WET"          -> "W"
    else           -> "?"
}

@Composable
fun FastestLapCard(lap: FastestLapData) {
    val teamColor = getTeamColor(lap.team)
    val rankColor = when (lap.rank) {
        1 -> Color(0xFFFFD700); 2 -> Color(0xFFC0C0C0); 3 -> Color(0xFFCD7F32)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    }
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.size(32.dp).clip(CircleShape).background(rankColor.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Text(text = "${lap.rank}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = rankColor)
                }
                Spacer(Modifier.width(10.dp))
                Surface(shape = RoundedCornerShape(6.dp), color = teamColor.copy(alpha = 0.18f)) {
                    Text(text = lap.driverCode, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = teamColor, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(text = lap.driverName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(text = lap.team, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(text = lap.lapTime, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (lap.rank == 1) Color(0xFFFF00FF) else MaterialTheme.colorScheme.onSurface)
                    Text(text = "Lap ${lap.lapNumber}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                }
            }
            if (lap.sector1.isNotEmpty() && lap.sector1 != "—") {
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("S1" to lap.sector1, "S2" to lap.sector2, "S3" to lap.sector3).forEachIndexed { i, (label, time) ->
                        val sectorColor = when (i) { 0 -> Color(0xFFE8002D); 1 -> Color(0xFFFFD514); else -> Color(0xFF9B59B6) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = sectorColor)
                            Text(text = time, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                        }
                    }
                    if (lap.speedTrap > 0) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = "TRAP", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00BCD4))
                            Text(text = "${lap.speedTrap} km/h", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TyreStrategyChart(stints: List<StintData>, totalLaps: Int) {
    val effectiveTotalLaps = if (totalLaps > 0) totalLaps else (stints.maxOfOrNull { it.lapEnd } ?: 60)
    val driverOrder = stints.map { it.driverCode }.distinct()
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(start = 44.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Lap 1", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                Text("Lap $effectiveTotalLaps", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            }
            driverOrder.forEach { code ->
                val driverStints = stints.filter { it.driverCode == code }.sortedBy { it.stintNumber }
                if (driverStints.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(text = code, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), modifier = Modifier.width(40.dp))
                        Box(modifier = Modifier.weight(1f).height(18.dp)) {
                            Row(Modifier.fillMaxSize()) {
                                driverStints.forEach { stint ->
                                    val startFrac = (stint.lapStart - 1f) / effectiveTotalLaps
                                    val endFrac = stint.lapEnd.toFloat() / effectiveTotalLaps
                                    val widthFrac = (endFrac - startFrac).coerceIn(0f, 1f)
                                    val color = compoundColor(stint.compound)
                                    if (startFrac > 0 && driverStints.indexOf(stint) == 0) Spacer(Modifier.weight(startFrac))
                                    Box(modifier = Modifier.weight(widthFrac.coerceAtLeast(0.01f)).fillMaxHeight().padding(horizontal = 1.dp).clip(RoundedCornerShape(3.dp)).background(color), contentAlignment = Alignment.Center) {
                                        Text(text = compoundInitial(stint.compound), fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = if (stint.compound.uppercase() == "HARD") Color.Black else Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf("SOFT", "MEDIUM", "HARD", "INTERMEDIATE", "WET").forEach { compound ->
                    if (stints.any { it.compound.uppercase() == compound }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(compoundColor(compound)))
                            Spacer(Modifier.width(4.dp))
                            Text(text = compound.first().toString(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RaceReplayStintChart(
    stints: List<StintData>,
    raceResults: List<RaceResult>,
    totalLaps: Int
) {
    val effectiveTotalLaps = if (totalLaps > 0) {
        totalLaps
    } else {
        stints.maxOfOrNull { it.lapEnd } ?: 60
    }
    val positionByDriver = raceResults.associate { it.driverCode.uppercase() to it.position }
    val driverOrder = stints
        .map { it.driverCode }
        .filter { it.isNotBlank() }
        .distinct()
        .sortedWith(
            compareBy<String> { positionByDriver[it.uppercase()] ?: Int.MAX_VALUE }
                .thenBy { it }
        )

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 60.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Lap 1",
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )
                Text(
                    "Lap $effectiveTotalLaps",
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )
            }

            driverOrder.forEach { code ->
                val driverStints = stints
                    .filter { it.driverCode.equals(code, ignoreCase = true) }
                    .sortedWith(compareBy<StintData> { it.lapStart }.thenBy { it.stintNumber })

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = code,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        modifier = Modifier.width(60.dp)
                    )
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                    ) {
                        val chartWidth = this.maxWidth
                        Row(Modifier.fillMaxSize()) {
                            var cursorLap = 1
                            driverStints.forEach { stint ->
                                val startLap = stint.lapStart.coerceIn(1, effectiveTotalLaps)
                                val endLap = stint.lapEnd.coerceIn(startLap, effectiveTotalLaps)
                                val gapLaps = (startLap - cursorLap).coerceAtLeast(0)
                                val stintLaps = (endLap - startLap + 1)
                                    .coerceAtLeast(1)
                                    .coerceAtMost(effectiveTotalLaps)
                                val widthFraction = stintLaps / effectiveTotalLaps.toFloat()
                                val segmentWidth = chartWidth * widthFraction

                                if (gapLaps > 0) {
                                    Spacer(Modifier.weight(gapLaps.coerceAtMost(effectiveTotalLaps).toFloat()))
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(stintLaps.toFloat())
                                        .fillMaxHeight()
                                        .padding(horizontal = 1.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(compoundColor(stint.compound)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (segmentWidth > 15.dp) {
                                        Text(
                                            text = compoundInitial(stint.compound),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (stint.compound.uppercase() == "HARD" ||
                                                stint.compound.uppercase() == "MEDIUM"
                                            ) Color.Black else Color.White
                                        )
                                    }
                                }
                                cursorLap = endLap + 1
                            }

                            val remainingLaps = (effectiveTotalLaps - cursorLap + 1).coerceAtLeast(0)
                            if (remainingLaps > 0) {
                                Spacer(Modifier.weight(remainingLaps.toFloat()))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf("SOFT", "MEDIUM", "HARD", "INTERMEDIATE", "WET").forEach { compound ->
                    if (stints.any { it.compound.equals(compound, ignoreCase = true) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(compoundColor(compound))
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = compoundInitial(compound),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }
    }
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
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Total overtakes and the top three overtakers, as a few big numbers. */
@Composable
fun OvertakesCard(o: OvertakesSummary) {
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("${o.totalOvertakes}", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Caption("overtakes in the race")
            if (o.topOvertakers.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                o.topOvertakers.forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.driverCode, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = readableTeamColor(getTeamColor(t.team)), modifier = Modifier.width(56.dp))
                        Text(t.driverName, fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${t.count}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        }
    }
}

@Composable
fun TimelinePitStopRow(pit: PitStopData) {
    val teamColor = getTeamColorById(teamNameToConstructorId(pit.team))
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "LAP",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                    )
                    Text(
                        text = pit.lap.toString(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(36.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(teamColor)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = pit.driverCode,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = pit.team,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = if (pit.stopDuration > 0) "${"%.1f".format(pit.stopDuration)}s" else "-",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = teamColor
            )
        }
    }
}

@Composable
fun PitStopLeaderboard(pitStops: List<PitStopData>) {
    val ranked = pitStops
        .filter { it.stopDuration > 0 }
        .sortedBy { it.stopDuration }
        .take(3)

    if (ranked.isEmpty()) return

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "🏆 FASTEST PIT STOPS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(10.dp))

            ranked.forEachIndexed { index, pit ->
                val teamColor = getTeamColor(pit.team)
                val medalColor = when (index) {
                    0 -> Color(0xFFFFD700)
                    1 -> Color(0xFFC0C0C0)
                    else -> Color(0xFFCD7F32)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${index + 1}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = medalColor,
                        modifier = Modifier.width(24.dp)
                    )
                    Surface(shape = RoundedCornerShape(6.dp), color = teamColor.copy(alpha = 0.15f)) {
                        Text(
                            text = pit.driverCode,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = teamColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = pit.driverName,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Lap ${pit.lap}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${"%.3f".format(pit.stopDuration)}s",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (index == 0) Color(0xFFFFD700) else MaterialTheme.colorScheme.onSurface
                        )
                        if (index == 0) {
                            Text(
                                text = "⚡ FASTEST",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFD700)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PitStopCard(pit: PitStopData) {
    val teamColor = getTeamColor(pit.team)
    val isQuick = pit.stopDuration in 2.0..2.5
    val isUltraQuick = pit.stopDuration > 0 && pit.stopDuration < 2.0
    val stopColor = when { isUltraQuick -> Color(0xFFFFD700); isQuick -> Color(0xFF4CAF50); else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f) }
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(44.dp)) {
                Text(text = "LAP", fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), fontWeight = FontWeight.Bold)
                Text(text = "${pit.lap}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            }
            Box(modifier = Modifier.width(2.dp).height(36.dp).background(teamColor.copy(alpha = 0.5f)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(4.dp), color = teamColor.copy(alpha = 0.15f)) {
                        Text(text = pit.driverCode, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = teamColor, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(text = pit.driverName, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(text = pit.team, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(text = if (pit.stopDuration > 0) "${"%.3f".format(pit.stopDuration)}s" else "—", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = stopColor)
                if (isUltraQuick) Text(text = "⚡ ULTRA", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD700))
                else if (isQuick) Text(text = "✓ FAST", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4CAF50))
                else Text(text = "total ${"%.1f".format(pit.laneDuration)}s", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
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
            if (race.circuitImageUrl.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                // The F1 track icons are dark outlines on a transparent background,
                // so they sit on a light panel to stay visible in the dark theme.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(race.circuitImageUrl)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .crossfade(true)
                            .build(),
                        contentDescription = "${race.circuitName} track layout",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(130.dp)
                    )
                }
            }
            if (race.laps > 0 && race.circuitLengthKm > 0.0) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    AboutStat("First Race", race.firstRaceYear.toString())
                    AboutStat("Laps", race.laps.toString())
                    AboutStat("Length", "${"%.3f".format(race.circuitLengthKm)} km")
                    AboutStat("Distance", "${"%.0f".format(race.laps * race.circuitLengthKm)} km")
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
                        text = "$weatherLabel · ${"%.0f".format(weather.maxTrackTemp)}°C track · ${"%.0f".format(weather.avgAirTemp)}°C air",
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
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
    }
}

@Composable
fun PreviousWinnerCard(race: Race) {
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFFFD700).copy(alpha = 0.15f), modifier = Modifier.size(48.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.EmojiEvents, null, tint = Color(0xFFFFD700), modifier = Modifier.size(26.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("${race.previousWinnerYear} Winner", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                Spacer(Modifier.height(2.dp))
                Text(race.previousWinner, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun ThenVsNowCard(race: Race, thisYearWinner: RaceResult) {
    val isRepeatWinner = thisYearWinner.driverName.equals(race.previousWinner, ignoreCase = true)

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${race.previousWinnerYear}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = race.previousWinner,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Filled.SwapHoriz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    modifier = Modifier
                        .size(20.dp)
                        .align(Alignment.CenterVertically)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "2026",
                        fontSize = 11.sp,
                        color = readableTeamColor(getTeamColor(thisYearWinner.team)),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = thisYearWinner.driverName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isRepeatWinner)
                    Color(0xFFFFD700).copy(alpha = 0.15f)
                else
                    Color(0xFF4CAF50).copy(alpha = 0.15f)
            ) {
                Text(
                    text = if (isRepeatWinner) "🔁 Repeat Winner" else "🆕 New Winner This Year",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isRepeatWinner) Color(0xFFFFD700) else Color(0xFF4CAF50),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun TrackFactsCard(race: Race) {
    val facts = buildList {
        add(Icons.Filled.Speed to "Top speeds exceed 300 km/h on the main straight")
        if (race.circuitLengthKm > 6.0) add(Icons.Filled.Straighten to "One of the longest circuits on the calendar at ${"%.3f".format(race.circuitLengthKm)} km")
        if (race.laps > 65)              add(Icons.Filled.Loop      to "High lap count of ${race.laps} — tire strategy is critical here")
        if (race.firstRaceYear in 1..1969) add(Icons.Filled.History to "One of F1's oldest venues, hosting Grands Prix since ${race.firstRaceYear}")
        if (race.firstRaceYear == 2026)  add(Icons.Filled.History   to "Brand-new for 2026 — the first Formula 1 race at this circuit")
        if (race.isSprintWeekend)        add(Icons.Filled.Bolt      to "Sprint format — only one practice before qualifying")
    }

    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            facts.forEachIndexed { i, (icon, text) ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp).padding(top = 1.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f), lineHeight = 19.sp)
                }
                if (i < facts.lastIndex) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), modifier = Modifier.padding(start = 28.dp))
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
fun NextPill() {
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)) {
        Text("NEXT", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, letterSpacing = 0.8.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
fun StatusChip(status: SessionStatus, isLive: Boolean) {
    val (bg, fg, label) = when {
        isLive || status == SessionStatus.LIVE -> Triple(Color(0xFFE10600).copy(alpha = 0.16f), Color(0xFFE10600), "Live")
        status == SessionStatus.COMPLETED      -> Triple(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f), "Done")
        status == SessionStatus.DELAYED        -> Triple(Color(0xFFFF9800).copy(alpha = 0.16f), Color(0xFFFF9800), "Delayed")
        status == SessionStatus.CANCELLED      -> Triple(Color(0xFFE10600).copy(alpha = 0.16f), Color(0xFFE10600), "Canceled")
        else                                   -> Triple(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), "Upcoming")
    }
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = fg, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
fun DetailSectionHeader(text: String) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
}

@Composable
fun EmptyState(message: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
        Text(message, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
    }
}

@Composable
fun ResultsLoadingShimmer() {
    val alpha = if (rememberMotionEnabled()) rememberInfiniteTransition(label = "shimmer").animateFloat(0.08f, 0.22f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a") else rememberUpdatedState(.15f)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(6) {
            Box(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha.value)))
        }
    }
}

fun getSessionColor(name: String): Color = when {
    name == "Sprint Qualifying"   -> Color(0xFFFF9800)
    name == "Sprint Race"         -> Color(0xFF2196F3)
    name.startsWith("Practice")   -> Color(0xFFFFC107)
    name == "Qualifying"          -> Color(0xFF9C27B0)
    name == "Race"                -> Color(0xFFE10600)
    else                          -> Color.Gray
}

fun getSessionIcon(name: String): ImageVector = when {
    name.startsWith("Practice")   -> Icons.Filled.Build
    name == "Sprint Qualifying"   -> Icons.Filled.Bolt
    name == "Sprint Race"         -> Icons.Filled.EmojiFlags
    name == "Qualifying"          -> Icons.Filled.Flag
    name == "Race"                -> Icons.Filled.SportsMotorsports
    else                          -> Icons.Filled.Event
}

fun getTeamColor(team: String): Color = when {
    team.contains("Ferrari",    ignoreCase = true) -> Color(0xFFE8002D)
    team.contains("McLaren",    ignoreCase = true) -> Color(0xFFFF8000)
    team.contains("Mercedes",   ignoreCase = true) -> Color(0xFF27F4D2)
    team.contains("Red Bull",   ignoreCase = true) -> Color(0xFF3671C6)
    team.contains("Alpine",     ignoreCase = true) -> Color(0xFF0093CC)
    team.contains("Aston",      ignoreCase = true) -> Color(0xFF358C75)
    team.contains("Williams",   ignoreCase = true) -> Color(0xFF64C4FF)
    team.contains("Haas",       ignoreCase = true) -> Color(0xFFB6BABD)
    team.contains("Sauber",     ignoreCase = true) -> Color(0xFF52E252)
    team.contains("Racing Bulls", ignoreCase = true) || team.contains("RB", ignoreCase = true) -> Color(0xFF6692FF)
    team.contains("Audi",       ignoreCase = true) -> Color(0xFFF50537)
    team.contains("Cadillac",   ignoreCase = true) -> Color(0xFFB9BCC0)
    else                                            -> Color(0xFF9BA1A6)
}

fun teamNameToConstructorId(team: String): String = when {
    team.contains("McLaren", ignoreCase = true) -> "mclaren"
    team.contains("Red Bull", ignoreCase = true) -> "red_bull_racing"
    team.contains("Ferrari", ignoreCase = true) -> "ferrari"
    team.contains("Mercedes", ignoreCase = true) -> "mercedes"
    team.contains("Aston", ignoreCase = true) -> "aston_martin"
    team.contains("Alpine", ignoreCase = true) -> "alpine"
    team.contains("Haas", ignoreCase = true) -> "haas"
    team.contains("Williams", ignoreCase = true) -> "williams"
    team.contains("Sauber", ignoreCase = true) -> "kick_sauber"
    team.equals("RB", ignoreCase = true) ||
        team.contains("Racing Bulls", ignoreCase = true) -> "rb"
    else -> team.lowercase().replace(" ", "_")
}

fun formatSessionTime(dt: LocalDateTime): String =
    dt.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, dd MMM • HH:mm"))
