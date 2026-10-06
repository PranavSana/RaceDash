package com.sana.racedash

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.DriverStanding
import com.sana.racedash.ui.components.DriverAvatar
import com.sana.racedash.ui.components.MoveChip
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.data.FALLBACK_DRIVER_STANDINGS
import com.sana.racedash.ui.components.DashboardSkeleton
import com.sana.racedash.ui.theme.getTeamColorById
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/* ─────────────────────────────────────────────
   SHARED MODELS (Used by details screens)
───────────────────────────────────────────── */

enum class SessionStatus {
    SCHEDULED, LIVE, DELAYED, POSTPONED, CANCELLED, COMPLETED
}

data class Race(
    val id: Int,
    val name: String,
    val shortName: String,
    val country: String,
    val city: String,
    val circuitName: String,
    val laps: Int,
    val circuitLengthKm: Double,
    val firstRaceYear: Int,
    val raceDateTime: LocalDateTime,
    val imageRes: Int,
    val displayDate: String,
    val isSprintWeekend: Boolean,
    val previousWinner: String,
    val previousWinnerYear: Int,
    val flagEmoji: String,
    val round: Int,
    val status: SessionStatus = SessionStatus.SCHEDULED,
    val sessions: List<Session> = emptyList(),
    /** OpenF1 meeting key — stable across calendar changes, unlike [round]. */
    val meetingKey: Int = 0,
    val circuitType: String = "",
    val circuitImageUrl: String = "",
    val officialName: String = "",
    /** Track-local offset from UTC in seconds; null when the backend hasn't supplied it. */
    val gmtOffsetSeconds: Int? = null
)

data class Session(
    val name: String,
    val dateTime: LocalDateTime,
    val durationMinutes: Long = 60,
    val status: SessionStatus = SessionStatus.SCHEDULED
) {
    /**
     * Status evaluated against the clock. The backend only refreshes every ~30 minutes
     * and never reports LIVE, so the UI derives live/completed from the session window.
     */
    fun statusAt(now: LocalDateTime): SessionStatus = when {
        status == SessionStatus.COMPLETED || status == SessionStatus.CANCELLED -> status
        !now.isBefore(dateTime.plusMinutes(durationMinutes)) -> SessionStatus.COMPLETED
        !now.isBefore(dateTime) -> SessionStatus.LIVE
        else -> status
    }
}

/** Converts a device-local time to the track's own wall clock. */
fun LocalDateTime.toTrackTime(offsetSeconds: Int): LocalDateTime =
    atZone(java.time.ZoneId.systemDefault())
        .withZoneSameInstant(java.time.ZoneOffset.ofTotalSeconds(offsetSeconds))
        .toLocalDateTime()

data class Countdown(val days: Long, val hours: Long, val minutes: Long)

/* ─────────────────────────────────────────────
   DASHBOARD SCREEN
───────────────────────────────────────────── */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onRaceClick: (RaceEvent) -> Unit,
    onSeasonAwardsClick: () -> Unit = {},
    onSeeMoreDriversClick: () -> Unit = {}
) {
    val calendarResult by viewModel.calendarResult.collectAsStateWithLifecycle()
    val races       by viewModel.raceEvents.collectAsStateWithLifecycle()
    val standings   by viewModel.driverStandings.collectAsStateWithLifecycle()
    val resultsByRound by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val spoilerFreeMode by viewModel.spoilerFreeMode.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()

    var showSeasonRecap by remember { mutableStateOf(false) }

    // ── LOADING / ERROR BRANCHING ──────────────────────────────────────
    if (races.isEmpty()) {
        when (calendarResult) {
            is com.sana.racedash.data.Result.Loading -> {
                DashboardSkeleton()
                return
            }
            is com.sana.racedash.data.Result.Error -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = Color.Gray,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Text("Couldn't load race data", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            text = (calendarResult as com.sana.racedash.data.Result.Error).message,
                            color = Color.Gray,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = { viewModel.refresh() }) {
                            Text("Retry")
                        }
                    }
                }
                return
            }
            else -> {
                // If it's Success but empty, or any other state with no data
                DashboardSkeleton()
                return
            }
        }
    }

    // Top 3 only
    val top3 = standings.take(3)
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refresh() },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Race pager
            item {
                F1RacePager(races = races, onRaceClick = onRaceClick)
            }

            // Season progress bar
            item {
                Spacer(Modifier.height(16.dp))
                SeasonProgressBar(races = races)
            }

            // Championship battle card
            if (standings.size >= 2) {
                item {
                    Spacer(Modifier.height(12.dp))
                    ChampionshipBattleCard(
                        standings = standings,
                        spoilerFreeMode = spoilerFreeMode
                    )
                }
            }

            // Top 3 standings header
            item {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DRIVER STANDINGS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "TOP 3",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            // Top 3 driver cards
            items(top3) { standing ->
                DriverStandingCard(
                    standing = standing,
                    spoilerFreeMode = spoilerFreeMode,
                    headshotUrl = profiles[standing.driverCode]?.headshotUrl,
                    onClick = { viewModel.updateThemeColorIfUnlocked(standing.constructorId) }
                )
            }

            // "See more" — jumps to the full standings on the Drivers tab
            if (standings.size > top3.size) {
                item {
                    TextButton(
                        onClick = onSeeMoreDriversClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = "See more",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(if (standings.size > top3.size) 4.dp else 16.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { showSeasonRecap = true }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Share Season Recap", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                "See the season's leader, top winner, and biggest mover",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable { onSeasonAwardsClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EmojiEvents,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Season Awards", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                "Closest finish, best weekend, and biggest climb",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                    }
                }
            }
        }

        if (showSeasonRecap) {
            val recap = com.sana.racedash.data.computeSeasonRecap(
                standings = standings,
                resultsByRound = resultsByRound,
                totalRounds = races.size
            )
            if (recap != null) {
                com.sana.racedash.ui.share.SharePreviewDialog(
                    fileLabel = "season_recap_2026",
                    onDismiss = { showSeasonRecap = false }
                ) {
                    com.sana.racedash.ui.share.SeasonRecapShareCard(recap = recap)
                }
            } else {
                showSeasonRecap = false
            }
        }
    }
}

@Composable
fun F1RacePager(races: List<RaceEvent>, onRaceClick: (RaceEvent) -> Unit) {
    val initialPage = remember(races) {
        races.indexOfFirst { it.status == "SCHEDULED" }
            .coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { races.size }
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 32.dp),
            pageSpacing = 16.dp,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            RaceCard(event = races[page], onClick = { onRaceClick(races[page]) })
        }
    }
}

@Composable
fun RaceCard(event: RaceEvent, onClick: () -> Unit) {
    val isCompleted = event.status == "COMPLETED"
    val cardAlpha = if (isCompleted) 0.6f else 1.0f
    val cardElevation = if (isCompleted) 0.dp else 8.dp
    val badgeColor = if (isCompleted) Color.DarkGray else MaterialTheme.colorScheme.primary
    val badgeText = if (isCompleted) "FINISHED" else "UPCOMING"

    // Parse race datetime for countdown
    var countdown by remember { mutableStateOf<Countdown?>(null) }
    LaunchedEffect(event.date) {
        if (!isCompleted) {
            while (true) {
                try {
                    val dt = LocalDateTime.parse(
                        event.date.substringBefore("."),
                        DateTimeFormatter.ISO_LOCAL_DATE_TIME
                    )
                    countdown = getCountdown(dt)
                } catch (_: Exception) { countdown = null }
                delay(1000)
            }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .alpha(cardAlpha),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
        elevation = CardDefaults.cardElevation(defaultElevation = cardElevation)
    ) {
        Column(
            modifier = Modifier.padding(16.dp).fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ROUND ${event.round}",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Surface(color = badgeColor, shape = RoundedCornerShape(4.dp)) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = event.raceName,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 28.sp
            )
            Text(
                text = event.circuitName,
                color = Color.LightGray,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(modifier = Modifier.height(20.dp))

            if (!isCompleted && countdown != null) {
                // Countdown display
                val cd = countdown!!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    // Countdown boxes
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CountdownUnit(value = cd.days, label = "DAYS")
                        CountdownUnit(value = cd.hours, label = "HRS")
                        CountdownUnit(value = cd.minutes, label = "MIN")
                    }
                    Text(
                        text = event.date.substringBefore('T'),
                        color = Color.LightGray.copy(alpha = 0.6f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else if (isCompleted) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = event.date.substringBefore('T'),
                        color = Color.Gray,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun CountdownUnit(value: Long, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFF2A2A2A)
        ) {
            Text(
                text = "%02d".format(value),
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = Color.Gray,
            letterSpacing = 1.sp
        )
    }
}

@Composable
fun SeasonProgressBar(races: List<RaceEvent>) {
    // Derived from the calendar: the season length changes when races are cancelled or added.
    val totalRaces = races.size.coerceAtLeast(1)
    val completedRaces = races.count { it.status == "COMPLETED" }
    val progress = (completedRaces.toFloat() / totalRaces.toFloat()).coerceIn(0f, 1f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF1E1E1E),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "2026 SEASON",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Round $completedRaces of $totalRaces",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.LightGray
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF2A2A2A))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                )
                            )
                        )
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (completedRaces < totalRaces)
                    "${totalRaces - completedRaces} races remaining"
                else
                    "Season Complete 🏆",
                fontSize = 11.sp,
                color = Color.Gray
            )
        }
    }
}

@Composable
fun ChampionshipBattleCard(standings: List<DashboardStanding>, spoilerFreeMode: Boolean) {
    if (standings.size < 2) return
    val p1 = standings[0]
    val p2 = standings[1]
    val gap = p1.points - p2.points

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF1E1E1E),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = "CHAMPIONSHIP BATTLE",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // P1
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = getTeamColorById(p1.constructorId).copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = p1.driverCode.ifEmpty { p1.firstName.take(3).uppercase() },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            color = getTeamColorById(p1.constructorId),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (spoilerFreeMode) "??????" else p1.lastName.uppercase(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = if (spoilerFreeMode) "— pts" else "${formatDashboardPoints(p1.points)} pts",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Gap
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Text(
                        text = "VS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF2A2A2A)
                    ) {
                        Text(
                            text = if (spoilerFreeMode) "?" else "+${gap.toInt()}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "points",
                        fontSize = 10.sp,
                        color = Color.Gray
                    )
                }

                // P2
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = getTeamColorById(p2.constructorId).copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = p2.driverCode.ifEmpty { p2.firstName.take(3).uppercase() },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            color = getTeamColorById(p2.constructorId),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (spoilerFreeMode) "??????" else p2.lastName.uppercase(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = if (spoilerFreeMode) "— pts" else "${formatDashboardPoints(p2.points)} pts",
                        fontSize = 13.sp,
                        color = Color.LightGray,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun DriverStandingCard(standing: DashboardStanding, spoilerFreeMode: Boolean = false, headshotUrl: String? = null, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF1E1E1E)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = standing.position.toString(),
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (!spoilerFreeMode) MoveChip(standing.movement)
                }
            }

            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(getTeamColorById(standing.constructorId))
            )

            DriverAvatar(
                headshotUrl, standing.driverCode, getTeamColorById(standing.constructorId), 44.dp,
                modifier = Modifier.padding(start = 12.dp), showPhoto = !spoilerFreeMode
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = standing.firstName,
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (spoilerFreeMode) "??????" else standing.lastName.uppercase(),
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = standing.constructorName,
                    color = Color.Gray,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Text(
                text = if (spoilerFreeMode) "— PTS" else "${standing.points.toInt()} PTS",
                color = Color(0xFFE0E0E0),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 16.dp)
            )
        }
    }
}

private fun formatDashboardPoints(points: Float): String {
    return if (points % 1 == 0f) points.toInt().toString() else points.toString()
}

/* ─────────────────────────────────────────────
   HELPERS (Used by detail screens)
───────────────────────────────────────────── */

fun getCountdown(target: LocalDateTime): Countdown {
    val d = Duration.between(LocalDateTime.now(), target).coerceAtLeast(Duration.ZERO)
    return Countdown(d.toDays(), d.toHours() % 24, d.toMinutes() % 60)
}

fun formatDateTime(dt: LocalDateTime): String =
    "${dt.dayOfWeek.name.take(3)}, ${dt.dayOfMonth} ${dt.month.name.take(3)} • %02d:%02d".format(dt.hour, dt.minute)

@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    val alpha = rememberInfiniteTransition(label = "lp")
        .animateFloat(0.65f, 1f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = alpha.value), modifier = modifier) {
        Text("● LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}
