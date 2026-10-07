package com.sana.racedash.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

object Freshness {
    /**
     * Data counts as delayed after this long. The hourly sync is best-effort on GitHub's side and gaps of 5–6 hours
     * have been observed, so anything shorter would cry wolf.
     */
    const val DELAYED_AFTER_MINUTES = 8 * 60L

    /** Minutes since the backend's naive-UTC `lastUpdated` timestamp; null when it is missing or unparseable. */
    fun minutesSince(lastUpdated: String, now: Instant = Instant.now()): Long? = try {
        val updated = LocalDateTime.parse(lastUpdated.substringBefore(".")).toInstant(ZoneOffset.UTC)
        ((now.epochSecond - updated.epochSecond) / 60).coerceAtLeast(0)
    } catch (_: Exception) { null }

    fun isDelayed(minutes: Long) = minutes >= DELAYED_AFTER_MINUTES

    fun ago(minutes: Long): String = when {
        minutes < 2 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60}h ago"
        else -> "${minutes / (24 * 60)}d ago"
    }
}

/** Quiet one-liner under a screen title: "Updated 12 min ago", or an amber "Data delayed" once stale. Hidden when unknown. */
@Composable
fun DataFreshness(lastUpdated: String, modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = Instant.now() } }
    val minutes = Freshness.minutesSince(lastUpdated, now) ?: return
    val delayed = Freshness.isDelayed(minutes)
    Row(modifier.padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(if (delayed) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
        Spacer(Modifier.width(8.dp))
        Caption(if (delayed) "Data delayed · updated ${Freshness.ago(minutes)}" else "Updated ${Freshness.ago(minutes)}")
    }
}
