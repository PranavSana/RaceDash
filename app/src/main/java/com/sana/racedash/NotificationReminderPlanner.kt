package com.sana.racedash

import com.sana.racedash.data.RaceIdentity
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class NotificationLeadTime(val minutes: Int, val label: String) {
    FIFTEEN_MINUTES(15, "15 min"), THIRTY_MINUTES(30, "30 min"),
    ONE_HOUR(60, "1 hour"), TWO_HOURS(120, "2 hours");

    companion object {
        fun fromMinutes(minutes: Int?): NotificationLeadTime = entries.firstOrNull { it.minutes == minutes } ?: ONE_HOUR
    }
}

data class NotificationReminderPlan(
    val key: String,
    val title: String,
    val sessionName: String,
    val start: Instant,
    val remindAt: Instant,
    val raceIdentity: RaceIdentity?
) {
    val raceLink: String? get() = raceIdentity?.let { DeepLink.build(DeepLinkTarget.Race(it)) }
}

object NotificationReminderPlanner {
    fun enabled(sessionName: String, prefs: NotificationPrefs): Boolean = when (sessionName) {
        "Race" -> prefs.notifyRace
        "Qualifying" -> prefs.notifyQualifying
        "Sprint" -> prefs.notifySprint
        "Sprint Qualifying" -> prefs.notifySprintQualifying
        else -> false
    }

    fun plan(races: List<Race>, season: Int, prefs: NotificationPrefs, now: Instant, zone: ZoneId = ZoneId.systemDefault()): List<NotificationReminderPlan> =
        races.flatMap { race ->
            val identity = if (season in 1950..2100 && race.round in 1..999) RaceIdentity(season, race.round) else null
            val raceKey = identity?.id ?: "$season-meeting-${race.meetingKey.takeIf { it > 0 } ?: race.id}"
            race.sessions.mapNotNull { session ->
                if (!enabled(session.name, prefs) || race.status in terminalStatuses || session.status !in futureStatuses) return@mapNotNull null
                // Session timestamps already use the device-local time model shared with RaceWeekend.
                val start = session.dateTime.atZone(zone).toInstant()
                val remindAt = start.minusSeconds(prefs.leadTime.minutes * 60L)
                // No catch-up jobs: reopening the app inside the lead window must not repeat a delivered reminder.
                if (!start.isAfter(now) || remindAt.isBefore(now)) return@mapNotNull null
                NotificationReminderPlan("$raceKey-${session.name.replace(' ', '_')}", "${race.shortName} — ${session.name}", session.name, start, remindAt, identity)
            }
        }.distinctBy { it.key }

    private val terminalStatuses = setOf(SessionStatus.CANCELLED, SessionStatus.COMPLETED)
    private val futureStatuses = setOf(SessionStatus.SCHEDULED, SessionStatus.DELAYED, SessionStatus.POSTPONED)

    fun deliveryText(start: Instant, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (!start.isAfter(now)) return null
        val minutes = Duration.between(now, start).toMinutes()
        val remaining = if (minutes < 1) "Starts in under 1 min" else "Starts in about $minutes min"
        return "$remaining · ${start.atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))} local"
    }
}
