package com.sana.racedash

import com.sana.racedash.data.RaceIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class RaceWeekendCalendarTest {
    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val id = RaceIdentity(2026, 17)
    private fun at(day: Int, hour: Int, minute: Int = 0, month: Int = 10) = LocalDateTime.of(2026, month, day, hour, minute)

    private fun race(sessions: List<Session>, gmtOffset: Int? = 32_400) = Race(
        id = 17, name = "Japanese Grand Prix", shortName = "Japan", country = "Japan", city = "Suzuka", circuitName = "Suzuka Circuit",
        laps = 53, circuitLengthKm = 5.8, firstRaceYear = 1987, raceDateTime = at(1, 14, month = 11), imageRes = 0, displayDate = "",
        isSprintWeekend = false, previousWinner = "", previousWinnerYear = 0, flagEmoji = "🇯🇵", round = 17,
        sessions = sessions, gmtOffsetSeconds = gmtOffset)

    private val standard = listOf(
        Session("Race", at(1, 14, month = 11), 120), Session("Practice 1", at(30, 11, 30)), Session("Qualifying", at(31, 15)),
        Session("Practice 3", at(31, 11, 30)), Session("Practice 2", at(30, 15)))

    @Test fun calendarInstantIsTimeZoneAwareAndEndComesFromTheSessionWindow() {
        val quali = Session("Qualifying", at(31, 15), durationMinutes = 90)
        val india = RaceWeekend.sessionEvent(race(listOf(quali)), quali, id, kolkata)
        assertEquals(Instant.parse("2026-10-31T09:30:00Z").toEpochMilli(), india.startMillis)          // 15:00 IST
        assertEquals(india.startMillis + 90 * 60_000, india.endMillis)
        val berlin = RaceWeekend.sessionEvent(race(listOf(quali)), quali, id, ZoneId.of("Europe/Berlin"))
        assertEquals(Instant.parse("2026-10-31T14:00:00Z").toEpochMilli(), berlin.startMillis)          // same wall clock, different instant (CET)
    }

    @Test fun calendarEventCarriesTitleLocationAndTheRaceLink() {
        val quali = Session("Qualifying", at(31, 15))
        val event = RaceWeekend.sessionEvent(race(listOf(quali)), quali, id, kolkata)
        assertEquals("Formula 1 — Japanese Grand Prix Qualifying", event.title)
        assertEquals("Suzuka Circuit, Suzuka, Japan", event.location)
        assertTrue(event.description.contains("Qualifying, Japanese Grand Prix"))
        assertTrue(event.description.endsWith(DeepLink.shareLink(DeepLinkTarget.Race(id))))
        assertFalse(event.description.contains("null"))
    }

    @Test fun scheduleIsOrderedAndGroupedByDayWithTheZoneStatedOnce() {
        assertEquals(
            """
            Japanese Grand Prix — RaceDash

            Fri 30 Oct
            Practice 1 — 11:30
            Practice 2 — 15:00

            Sat 31 Oct
            Practice 3 — 11:30
            Qualifying — 15:00

            Sun 1 Nov
            Race — 14:00

            Times shown in IST

            ${DeepLink.shareLink(DeepLinkTarget.Race(id))}
            """.trimIndent(),
            RaceWeekend.scheduleText(race(standard), id, useLocalTime = true, zone = kolkata, locale = Locale.ENGLISH))
    }

    @Test fun onlySessionsThatExistAreListedAndCancelledOnesAreDropped() {
        val sprint = listOf(
            Session("Practice 1", at(30, 11, 30)), Session("Sprint Qualifying", at(30, 15, 30)), Session("Practice 2", at(30, 18), status = SessionStatus.CANCELLED),
            Session("Sprint", at(31, 11)), Session("Qualifying", at(31, 15)), Session("Race", at(1, 14, month = 11)))
        val text = requireNotNull(RaceWeekend.scheduleText(race(sprint), id, true, kolkata, Locale.ENGLISH))
        listOf("Practice 1", "Sprint Qualifying", "Sprint —", "Qualifying —", "Race —").forEach { assertTrue("missing $it", text.contains(it)) }
        assertFalse(text.contains("Practice 2")); assertFalse(text.contains("Practice 3")) // nothing fabricated, nothing cancelled
        assertNull(RaceWeekend.scheduleText(race(emptyList()), id, true, kolkata, Locale.ENGLISH)) // no sessions -> nothing to share
    }

    @Test fun trackTimeCanMoveASessionOntoTheNextDay() {
        // Fri 22:00 IST is 01:30 the next morning at Suzuka (UTC+9): it must be listed under Saturday, in track time.
        val late = Session("Practice 3", at(30, 22))
        val text = requireNotNull(RaceWeekend.scheduleText(race(listOf(late)), id, useLocalTime = false, zone = kolkata, locale = Locale.ENGLISH))
        assertTrue(text, text.contains("Sat 31 Oct\nPractice 3 — 01:30"))
        assertTrue(text.contains("Times shown in track time (UTC+09:00)"))
        assertFalse(text.contains("Fri 30 Oct"))
    }

    @Test fun timeZoneCaptionNamesTheZoneOnceAndFallsBackToLocalWithoutATrackOffset() {
        val r = race(standard)
        assertEquals("Times in your local time zone (IST)", RaceWeekend.timeZoneCaption(r, true, kolkata, Locale.ENGLISH))
        assertEquals("Times in track time (UTC+09:00)", RaceWeekend.timeZoneCaption(r, false, kolkata, Locale.ENGLISH))
        assertEquals("Times in your local time zone (IST)", RaceWeekend.timeZoneCaption(race(standard, gmtOffset = null), false, kolkata, Locale.ENGLISH))
    }

    @Test fun sharedScheduleEndsWithExactlyOneCanonicalRaceLink() {
        val text = requireNotNull(RaceWeekend.scheduleText(race(standard), id, true, kolkata, Locale.ENGLISH))
        val link = DeepLink.shareLink(DeepLinkTarget.Race(id))
        assertEquals(link, text.lines().last())
        assertEquals(1, text.windowed(link.length).count { it == link })
        assertEquals(DeepLinkTarget.Race(id), DeepLink.parse(text.lines().last()))
        assertFalse(text.contains("null"))
    }
}
