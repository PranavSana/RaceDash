package com.sana.racedash

import com.sana.racedash.community.hasFinishedGrandPrix
import com.sana.racedash.data.OvertakesSummary
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.sana.racedash.ui.components.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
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
import com.sana.racedash.data.computeDisplayPoints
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
    onCircuit: (() -> Unit)? = null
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
                RDLabel("Round ${race.round} · ${race.flagEmoji} ${race.name}", Modifier.padding(top = 16.dp))
                if (!raceIsCompleted) RDDisplay(race.shortName, Modifier.padding(top = 12.dp))
                RDCircuit(race.circuitName, Modifier.fillMaxWidth().height(if (raceIsCompleted) 220.dp else 236.dp)
                    .then(if (onCircuit == null) Modifier else Modifier.clickable(onClickLabel = "Open circuit archive", onClick = onCircuit)),
                    hero = !raceIsCompleted, results = true, unavailable = {
                        Icon(Icons.Outlined.Flag, "Circuit layout unavailable", Modifier.size(24.dp), tint = RD.tertiary)
                    })
            }

            recap?.let { data ->
                item(key = "race-at-a-glance") { RaceAtAGlance(data) }
                item(key = "share-race-recap") { PillButton("Share race recap", { showRaceRecap = true }) }
            }

            if (race.hasFinishedGrandPrix() && roundResults?.raceResults?.isNotEmpty() == true && onCommunity != null) item {
                trackingActions?.invoke()
                PillButton(if (trackingActions != null) "Race discussion" else "Community rating", onCommunity, Modifier.fillMaxWidth().padding(vertical = 12.dp), primary = false)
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

            when (selectedTab) {
                RaceDetailTab.Results -> raceResultsTab(race, raceIsCompleted, roundResults, telemetry, onSessionClick)
                RaceDetailTab.Schedule -> {
                    // ════════════════════════════════════════
                    // SCHEDULE VIEW
                    // ════════════════════════════════════════

                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { DetailSectionHeader("Weekend Schedule") }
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

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .then(
                                    if (canExpand) Modifier.clickable(onClick = rememberHapticClick { onSessionClick(session.name) }) else Modifier
                                )
                        ) {
                            val canAddToCalendar = onAddToCalendar != null && (session.status == SessionStatus.SCHEDULED || session.status == SessionStatus.DELAYED)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // the 48dp calendar button supplies the row's height, keeping rows level
                                    .padding(start = 16.dp, end = if (canAddToCalendar) 4.dp else 16.dp, top = if (canAddToCalendar) 4.dp else 14.dp, bottom = if (canAddToCalendar) 4.dp else 14.dp),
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
                                        text = formatDateTime(race.gmtOffsetSeconds?.takeIf { !useLocalTime }?.let { session.dateTime.toTrackTime(it) } ?: session.dateTime),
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
                                    StatusPill("NEXT", highlighted = true)
                                } else if (session.status == SessionStatus.COMPLETED && canExpand) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StatusPill("Results")
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            Icons.Filled.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else if (session.status == SessionStatus.COMPLETED && !canExpand) {
                                    StatusPill("Done")
                                } else {
                                    StatusPill("Upcoming")
                                }
                                // Only sessions that can still be attended get a calendar action; each is named for screen readers.
                                if (canAddToCalendar) {
                                    IconButton(onClick = rememberHapticClick(RDHaptic.Tick) { onAddToCalendar?.invoke(session) }, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Filled.DateRange, "Add ${session.name} to calendar", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                                    }
                                }
                            }
                        }
                    }

                    telemetry.practicePace?.let { pace ->
                        item(key = "practice-long-run") { PracticePaceCard(pace) }
                    }
                    // Circuit Info
                    item { Spacer(Modifier.height(16.dp)) }
                    item { DetailSectionHeader("Circuit Info") }
                    item { AboutRaceCard(race, weather = telemetry.weather) }

                    // Previous Winner / Then vs Now
                    item { Spacer(Modifier.height(8.dp)) }
                    item { DetailSectionHeader(if (raceIsCompleted) "Then vs. Now" else "Last Year's Winner") }
                    item {
                        val thisYearWinner = roundResults?.raceResults?.firstOrNull { it.position == 1 }
                        // Only when we actually know last year's winner (new venues have none).
                        if (race.previousWinner.isNotBlank()) {
                            if (raceIsCompleted && thisYearWinner != null) {
                                ThenVsNowCard(race, thisYearWinner, onCircuit)
                            } else PreviousWinnerCard(race)
                        }
                    }

                    // Circuit Facts
                    item { Spacer(Modifier.height(8.dp)) }
                    item { DetailSectionHeader("Circuit Facts") }
                    item {
                        TrackFactsCard(race)
                        onCircuit?.let { PillButton("Circuit history", it, Modifier.padding(vertical = 8.dp), primary = false) }
                    }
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
                    else "Results usually arrive about 75 min after the chequered flag",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }
    }
}

/* ─────────────────────────────────────────────
   SESSION ROW
───────────────────────────────────────────── */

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
            Column(Modifier.weight(1f)) {
                ResultDriverIdentity(result.driverCode, result.driverName, getTeamColor(result.team))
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
                IconButton(onClick = rememberHapticClick(onClick = onShareClick)) {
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
                Column(Modifier.weight(1f)) {
                    ResultDriverIdentity(result.driverCode, result.driverName, getTeamColor(result.team))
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
                Column(Modifier.weight(1f)) {
                    ResultDriverIdentity(lap.driverCode, lap.driverName, teamColor)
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
                                        Text(text = compoundInitial(stint.compound), fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = compoundForeground(stint.compound))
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
                                            color = compoundForeground(stint.compound)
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
internal fun EmptyHint(text: String) {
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
            Caption("Recorded position changes. Data may be incomplete.", maxLines = 2)
            o.breakdown.forEach { row ->
                Caption("${row.driverCode} · +${row.gained} / −${row.lost}", Modifier.padding(top = 4.dp))
            }
            if (o.topOvertakers.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                o.topOvertakers.forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ResultDriverIdentity(t.driverCode, t.driverName, getTeamColor(t.team), Modifier.weight(1f))
                        Text("${t.count}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        }
    }
}

@Composable
fun TimelinePitStopRow(pit: PitStopData) {
    val teamColor = readableTeamColor(getTeamColorById(teamNameToConstructorId(pit.team)))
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
            Column(horizontalAlignment = Alignment.End) {
                Text(if (pit.stopDuration > 0) "${"%.1f".format(pit.stopDuration)}s" else "—", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = teamColor)
                Caption(if (pit.stopDuration > 0) "Stationary" else "Stop unavailable")
                if (pit.laneDuration > 0) Caption("Lane ${"%.1f".format(pit.laneDuration)}s")
            }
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
                    Column(Modifier.weight(1f)) {
                        ResultDriverIdentity(pit.driverCode, pit.driverName, teamColor)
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
private fun ThenVsNowCard(race: Race, thisYearWinner: RaceResult, onCircuit: (() -> Unit)?) {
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
                        text = (race.sourceSeason ?: race.raceDateUtc?.year ?: race.raceDateTime.year).toString(),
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
            onCircuit?.let { openCircuit ->
                PillButton("Circuit history", openCircuit, Modifier.padding(top = 8.dp), primary = false)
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
fun DetailSectionHeader(text: String) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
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

fun getTeamColor(team: String): Color = ConstructorBrand.resolve(team).color

fun teamNameToConstructorId(team: String): String = ConstructorBrand.resolve(team).id

fun formatSessionTime(dt: LocalDateTime): String =
    dt.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, dd MMM • HH:mm"))
