package com.sana.racedash.widget

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun widgetCountdown(start: Long, now: Long): String {
    val remaining = start - now
    return when {
        remaining <= 0 -> "Start time reached"
        remaining < 86_400_000 -> "Under 1 day"
        remaining < 172_800_000 -> "1 day"
        else -> "${remaining / 86_400_000} days"
    }
}

internal fun widgetPoints(raw: String?): String = raw?.toBigDecimalOrNull()
    ?.stripTrailingZeros()?.toPlainString() ?: "—"

internal fun widgetRowCount(height: Float, fontScale: Float, compact: Boolean, secondary: Boolean = false): Int =
    ((height - (if (compact) 58 else 70) * fontScale) / ((if (compact) 25 else if (secondary) 38 else 27) * fontScale)).toInt().coerceIn(1, 5)

internal fun widgetLocalTime(epoch: Long, pattern: String = "EEE d MMM · HH:mm", zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(epoch).atZone(zone).format(DateTimeFormatter.ofPattern(pattern))
