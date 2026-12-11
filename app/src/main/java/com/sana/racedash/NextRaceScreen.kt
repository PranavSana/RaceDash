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
    val raceDateUtc: java.time.LocalDate? = null,
    val circuitKey: Int = 0,
    val sourceSeason: Int? = null
)

data class Session(
    val name: String,
    val dateTime: LocalDateTime,
    val durationMinutes: Long = 60,
    val status: SessionStatus = SessionStatus.SCHEDULED,
    val sessionKey: Int = 0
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
