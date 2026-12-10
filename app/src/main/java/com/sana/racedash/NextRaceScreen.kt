package com.sana.racedash

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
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
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed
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
    val gmtOffsetSeconds: Int? = null,
    /** The source UTC race day used by the Community catalog, independent of presentation time. */
    val raceDateUtc: java.time.LocalDate? = null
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
fun LocalDateTime.toTrackTime(offsetSeconds: Int, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): LocalDateTime =
    atZone(zone)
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
    onSeeMoreDriversClick: () -> Unit = {},
    onSeeMoreTeamsClick: () -> Unit = {},
    onDriverClick: (String) -> Unit = {}
) {
    val fullRaces by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val constructors by viewModel.constructorStandings.collectAsStateWithLifecycle()
    val teamCatalog = remember { get2026Teams() }
    val lastUpdated by viewModel.lastUpdated.collectAsStateWithLifecycle()
    val calendarResult by viewModel.calendarResult.collectAsStateWithLifecycle()
    val races       by viewModel.raceEvents.collectAsStateWithLifecycle()
    val standings   by viewModel.driverStandings.collectAsStateWithLifecycle()
    val resultsByRound by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()

    var showSeasonRecap by remember { mutableStateOf(false) }

    // ── LOADING / ERROR BRANCHING ──────────────────────────────────────
    if (races.isEmpty()) {
        when (calendarResult) {
            is com.sana.racedash.data.Result.Loading -> {
                Column { LargeTitle("Home"); DashboardSkeleton() }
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
                Column { LargeTitle("Home"); DashboardSkeleton() }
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
            item { LargeTitle("Home"); DataFreshness(lastUpdated) }

            // Up next: a tall, snapping carousel of rounds
            item {
                SectionHeader("Up Next")
                RaceHeroCarousel(
                    races = fullRaces,
                    winnerOf = { r -> resultsByRound[r.round]?.raceResults?.firstOrNull { it.position == 1 }?.driverCode },
                    onRaceClick = { r -> onRaceClick(races.first { it.id == r.id }) }
                )
                Spacer(Modifier.height(24.dp))
                SeasonLine(races)
                Spacer(Modifier.height(24.dp))
            }

            // Championship: top three as large portraits, "See all" goes to Drivers
            item {
                SectionHeader("Championship", onClick = onSeeMoreDriversClick)
                if (standings.size >= 2) {
                    val gap = (standings[0].points - standings[1].points).toInt()
                    Caption("${standings[0].driverCode} leads ${standings[1].driverCode} by $gap pts", modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 0.dp))
                    Spacer(Modifier.height(12.dp))
                }
                LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(top3, key = { it.driverCode }) { s ->
                        DriverTile(
                            position = s.position, movement = s.movement, firstName = s.firstName, lastName = s.lastName,
                            points = s.points.toInt().toString(), code = s.driverCode, teamColor = getTeamColorById(s.constructorId),
                            headshots = profiles[s.driverCode]?.headshots.orEmpty(),
                            modifier = Modifier.width(168.dp).height(232.dp)
                        ) { onDriverClick(s.driverCode) }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            // Constructors
            if (constructors.isNotEmpty()) {
                item {
                    SectionHeader("Constructors", onClick = onSeeMoreTeamsClick)
                    LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(constructors.take(3), key = { it.teamName }) { c ->
                            val team = teamCatalog.firstOrNull { c.teamName.contains(it.shortName, ignoreCase = true) }
                            TeamTile(
                                teamId = team?.id ?: "", name = team?.shortName ?: c.teamName, position = c.position, movement = c.movement,
                                points = c.points, teamColor = team?.color ?: AccentRed, modifier = Modifier.width(280.dp).height(168.dp)
                            ) { onSeeMoreTeamsClick() }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }

            // Season
            item {
                SectionHeader("Season")
                Row(Modifier.padding(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile(Icons.Filled.Share, "Season Recap", "Leader, top winner, biggest mover", Modifier.weight(1f)) { showSeasonRecap = true }
                    ActionTile(Icons.Filled.EmojiEvents, "Season Awards", "Closest finish, best weekend", Modifier.weight(1f)) { onSeasonAwardsClick() }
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
