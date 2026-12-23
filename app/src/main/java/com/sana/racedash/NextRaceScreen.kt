package com.sana.racedash

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.ui.components.rememberMotionEnabled
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    dt.format(DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.ENGLISH))

@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    val alpha = if (rememberMotionEnabled()) rememberInfiniteTransition(label = "lp")
        .animateFloat(0.65f, 1f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    else rememberUpdatedState(1f)
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = alpha.value), modifier = modifier) {
        Text("● LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}
