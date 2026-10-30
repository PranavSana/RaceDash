package com.sana.racedash

import com.sana.racedash.data.RaceIdentity
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything the calendar app needs; plain data so it can be tested without Android. */
data class CalendarEventData(val title: String, val startMillis: Long, val endMillis: Long, val location: String?, val description: String)

/**
 * Pure helpers for race-weekend calendar and sharing. Session times come from [Session.dateTime], which the app
 * already holds as device-local time (converted from UTC when parsed); the track-time view reuses [toTrackTime].
 */
object RaceWeekend {
    /** The calendar app stays in control: this only describes the event, nothing is written by RaceDash. */
    fun sessionEvent(race: Race, session: Session, identity: RaceIdentity, zone: ZoneId = ZoneId.systemDefault()): CalendarEventData {
        val start = session.dateTime.atZone(zone).toInstant().toEpochMilli()
        val where = listOf(race.circuitName, race.city, race.country).filter { it.isNotBlank() }.distinct().joinToString(", ")
        return CalendarEventData(
            title = "Formula 1 — ${race.name} ${session.name}".trim(),
            startMillis = start,
            // The app's own session window (backend dateEnd when supplied, 60 min otherwise) — same value that drives LIVE/COMPLETED.
            endMillis = start + session.durationMinutes * 60_000,
            location = where.ifEmpty { null },
            description = "${session.name}, ${race.name}\nOpen in RaceDash: ${DeepLink.shareLink(DeepLinkTarget.Race(identity))}"
        )
    }

    private fun shown(dt: LocalDateTime, race: Race, useLocalTime: Boolean, zone: ZoneId): LocalDateTime =
        race.gmtOffsetSeconds?.takeIf { !useLocalTime }?.let { dt.toTrackTime(it, zone) } ?: dt

    /** Said once per schedule instead of on every row. */
    fun timeZoneNote(race: Race, useLocalTime: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val offset = race.gmtOffsetSeconds
        if (!useLocalTime && offset != null) {
            val id = ZoneOffset.ofTotalSeconds(offset).id.let { if (it == "Z") "" else it }
            return "track time (UTC$id)"
        }
        // The abbreviation follows daylight saving on the race date (e.g. CET vs CEST), not today's date.
        return race.raceDateTime.atZone(zone).format(DateTimeFormatter.ofPattern("zzz", locale))
    }

    /** Visible caption under the schedule header. */
    fun timeZoneCaption(race: Race, useLocalTime: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        if (!useLocalTime && race.gmtOffsetSeconds != null) "Times in ${timeZoneNote(race, false, zone, locale)}"
        else "Times in your local time zone (${timeZoneNote(race, true, zone, locale)})"

    /** Sessions actually present, in time order, grouped by the displayed day. Null when there is nothing to share. */
    fun scheduleText(
        race: Race, identity: RaceIdentity, useLocalTime: Boolean,
        zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()
    ): String? {
        val rows = race.sessions.filter { it.status != SessionStatus.CANCELLED }.sortedBy { it.dateTime }
            .map { shown(it.dateTime, race, useLocalTime, zone) to it.name }
        if (rows.isEmpty()) return null
        val day = DateTimeFormatter.ofPattern("EEE d MMM", locale)
        val clock = DateTimeFormatter.ofPattern("HH:mm", locale)
        val body = rows.groupBy { it.first.toLocalDate() }.entries.sortedBy { it.key }.joinToString("\n\n") { (date, items) ->
            date.format(day) + "\n" + items.joinToString("\n") { (time, name) -> "$name — ${time.format(clock)}" }
        }
        val note = "Times shown in " + timeZoneNote(race, useLocalTime, zone, locale)
        return "${race.name} — RaceDash\n\n$body\n\n$note\n\n${DeepLink.shareLink(DeepLinkTarget.Race(identity))}"
    }
}
