package com.sana.racedash

import com.sana.racedash.data.RaceIdentity
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class NotificationReminderPlannerTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val start = LocalDateTime.of(2026, 11, 1, 14, 0)
    private val instant = start.atZone(zone).toInstant()
    private val now = instant.minusSeconds(4 * 3600)
    private fun race(sessions: List<Session>) = Race(
        id = 20, name = "Mexico City Grand Prix", shortName = "Mexico City GP", country = "Mexico", city = "Mexico City",
        circuitName = "Autódromo Hermanos Rodríguez", laps = 71, circuitLengthKm = 4.3, firstRaceYear = 1963,
        raceDateTime = start, imageRes = 0, displayDate = "", isSprintWeekend = false, previousWinner = "",
        previousWinnerYear = 0, flagEmoji = "", round = 20, sessions = sessions)
    private fun plan(sessions: List<Session> = listOf(Session("Race", start)), prefs: NotificationPrefs = NotificationPrefs()) =
        NotificationReminderPlanner.plan(listOf(race(sessions)), 2026, prefs, now, zone)

    @Test fun futureRaceUsesSelectedLeadTimeAndCanonicalIdentity() {
        val reminder = plan(prefs = NotificationPrefs(leadTime = NotificationLeadTime.THIRTY_MINUTES)).single()
        assertEquals(instant.minusSeconds(1800), reminder.remindAt)
        assertEquals("Mexico City GP — Race", reminder.title)
        assertEquals(DeepLinkTarget.Race(RaceIdentity(2026, 20)), DeepLink.parse(reminder.raceLink))
    }

    @Test fun disabledSessionsAndPracticeCreateNoReminder() {
        assertTrue(plan(listOf(Session("Race", start), Session("Practice 1", start)), NotificationPrefs(notifyRace = false)).isEmpty())
    }

    @Test fun cancelledCompletedLiveAndPastSessionsAreExcluded() {
        val sessions = listOf(SessionStatus.CANCELLED, SessionStatus.COMPLETED, SessionStatus.LIVE).map { Session("Race", start, status = it) } +
            Session("Qualifying", start.minusDays(1))
        assertTrue(plan(sessions).isEmpty())
        assertTrue(NotificationReminderPlanner.plan(listOf(race(listOf(Session("Race", start))).copy(status = SessionStatus.CANCELLED)), 2026, NotificationPrefs(), now, zone).isEmpty())
        // Already-delivered reminders must not be recreated when the app resumes within the lead window.
        assertTrue(NotificationReminderPlanner.plan(listOf(race(listOf(Session("Race", start)))), 2026, NotificationPrefs(), instant.minusSeconds(600), zone).isEmpty())
    }

    @Test fun sprintTogglesAreIndependentAndIdentitiesDoNotDependOnListOrder() {
        val sessions = listOf(Session("Sprint", start), Session("Sprint Qualifying", start))
        assertEquals("Sprint", plan(sessions, NotificationPrefs(notifySprint = true)).single().sessionName)
        assertEquals("Sprint Qualifying", plan(sessions, NotificationPrefs(notifySprintQualifying = true)).single().sessionName)
        val prefs = NotificationPrefs(notifySprint = true, notifySprintQualifying = true)
        assertEquals(2, plan(sessions, prefs).map { it.key }.toSet().size)
        assertEquals(plan(sessions, prefs).toSet(), plan(sessions.reversed(), prefs).toSet())
    }

    @Test fun absentLeadTimeKeepsOneHourAndExistingToggleDefaults() {
        assertEquals(NotificationLeadTime.ONE_HOUR, NotificationLeadTime.fromMinutes(null))
        assertEquals(NotificationLeadTime.ONE_HOUR, NotificationLeadTime.fromMinutes(999))
        val prefs = NotificationPrefs()
        assertTrue(prefs.notifyRace && prefs.notifyQualifying)
        assertFalse(prefs.notifySprint || prefs.notifySprintQualifying)
        assertEquals(instant.minusSeconds(3600), plan(prefs = prefs).single().remindAt)
    }

    @Test fun revisedDelayedOrPostponedStartUpdatesTheReminderWithoutChangingIdentity() {
        val original = plan().single()
        val revised = plan(listOf(Session("Race", start.plusHours(2), status = SessionStatus.POSTPONED))).single()
        assertEquals(original.key, revised.key)
        assertEquals(original.remindAt.plusSeconds(7200), revised.remindAt)
        assertEquals(revised.remindAt, plan(listOf(Session("Race", start.plusHours(2), status = SessionStatus.DELAYED))).single().remindAt)
    }

    @Test fun lateDeliveryUsesActualRemainingTimeAndLocalStart() {
        assertEquals("Starts in about 52 min · 14:00 local", NotificationReminderPlanner.deliveryText(instant, instant.minusSeconds(52 * 60), zone))
        assertEquals("Starts in about 7 min · 14:00 local", NotificationReminderPlanner.deliveryText(instant, instant.minusSeconds(7 * 60 + 20), zone))
        assertEquals("Starts in under 1 min · 14:00 local", NotificationReminderPlanner.deliveryText(instant, instant.minusSeconds(20), zone))
    }

    @Test fun startedSessionSuppressesStaleDelivery() {
        assertNull(NotificationReminderPlanner.deliveryText(instant, instant, zone))
        assertNull(NotificationReminderPlanner.deliveryText(instant, instant.plusSeconds(60), zone))
    }

    @Test fun unavailableCanonicalIdentityFallsBackWithoutInventingARaceLink() {
        val reminder = NotificationReminderPlanner.plan(listOf(race(listOf(Session("Race", start))).copy(round = 0, meetingKey = 1234)), 2026, NotificationPrefs(), now, zone).single()
        assertNull(reminder.raceLink)
        assertTrue(reminder.key.contains("meeting-1234"))
    }
}
