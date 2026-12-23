package com.sana.racedash.widget

import com.sana.racedash.SessionStatus
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId

class WidgetDataTest {
    @Test fun missingPointsRemainMissingAndFractionsRemainExact() {
        assertNull(widgetPublishedPoints(null))
        assertNull(widgetPublishedPoints(""))
        assertNull(widgetPublishedPoints("NaN"))
        assertEquals("0", widgetPublishedPoints("0.0"))
        assertEquals("12.5", widgetPublishedPoints("12.50"))
    }

    @Test fun cancelledRoundsDoNotInflateSeasonProgress() {
        val races = listOf(race(1, SessionStatus.COMPLETED), race(2, SessionStatus.CANCELLED), race(3, SessionStatus.SCHEDULED))
        assertEquals(WidgetProgress(1, 2, 50), widgetProgress(races))
        assertEquals(WidgetProgress(0, 0, 0), widgetProgress(emptyList()))
    }

    @Test fun nextRaceSkipsCompletedCancelledAndPostponedEvents() {
        val now = 1_000L
        val races = listOf(race(1, SessionStatus.COMPLETED), race(2, SessionStatus.CANCELLED),
            race(3, SessionStatus.POSTPONED), race(4, SessionStatus.SCHEDULED))
        assertEquals(4, nextWidgetRace(races, now)?.id)
        assertNull(nextWidgetRace(races.take(3), now))
    }

    @Test fun sessionClockPreservesPostponedAndDelayedStatus() {
        assertEquals(SessionStatus.POSTPONED, widgetSessionStatus(WidgetSession("Race", 0, 60, SessionStatus.POSTPONED), 9_000_000))
        assertEquals(SessionStatus.DELAYED, widgetSessionStatus(WidgetSession("Race", 0, 60, SessionStatus.DELAYED), 9_000_000))
        assertEquals(SessionStatus.COMPLETED, widgetSessionStatus(WidgetSession("Race", 0, 60, SessionStatus.SCHEDULED), 9_000_000))
    }

    @Test fun localTimeConvertsFromInstantAcrossDateBoundary() {
        val at = Instant.parse("2026-11-10T23:30:00Z").toEpochMilli()
        assertEquals("11 Nov · 05:00", widgetLocalTime(at, "d MMM · HH:mm", ZoneId.of("Asia/Kolkata")))
    }

    @Test fun snapshotRoundTripKeepsUnavailableAndFractionalTimelinePoints() {
        val initial = WidgetSnapshot(updatedAt = 123, drivers = listOf(WidgetStanding("norris", "Lando Norris", "NOR", "McLaren", null, null, null)),
            timelines = mapOf("norris" to listOf(WidgetTimelinePoint(1, "0.5", true), WidgetTimelinePoint(2, null, true), WidgetTimelinePoint(3, null, false))))
        val restored = decodeWidgetSnapshot(encodeWidgetSnapshot(initial))
        assertEquals(initial, restored)
    }

    @Test fun latestCompletedSessionDoesNotBackfillOlderResults() {
        val latest = WidgetSession("Qualifying", 500, 1, SessionStatus.COMPLETED)
        val event = race(1, SessionStatus.SCHEDULED).copy(sessions = listOf(latest))
        val result = latestWidgetSession(listOf(event), emptyMap(), 1_000)
        assertEquals("Qualifying", result?.session)
        assertTrue(result!!.rows.isEmpty())
    }

    @Test fun practiceClassificationNeverShowsRacePoints() {
        val event = race(1, SessionStatus.SCHEDULED).copy(sessions = listOf(WidgetSession("Practice 1", 500, 1, SessionStatus.COMPLETED)))
        val rows = com.sana.racedash.data.RoundResults(practiceResults = mapOf("fp1" to listOf(
            com.sana.racedash.data.PracticeResult(1, "NOR", "Lando Norris", "McLaren", "1:20.500"))))
        assertEquals("1:20.500", latestWidgetSession(listOf(event), mapOf(1 to rows), 1_000)?.rows?.single()?.value)
    }

    @Test fun raceClassificationUsesPublishedTimeInsteadOfIntegerOnlyPoints() {
        val event = race(1, SessionStatus.COMPLETED).copy(sessions = listOf(WidgetSession("Race", 500, 1, SessionStatus.COMPLETED)))
        val result = com.sana.racedash.data.RaceResult(1, "NOR", "Lando Norris", "McLaren", "1:30:12.500", "", 1, "Finished", 1.0)
        val rows = com.sana.racedash.data.RoundResults(raceResults = listOf(result))
        assertEquals("1:30:12.500", latestWidgetSession(listOf(event), mapOf(1 to rows), 1_000)?.rows?.single()?.value)
    }

    @Test fun sourceTimestampReadsNaiveUtcAndRejectsInvalidData() {
        assertEquals(1_794_355_200_000L, widgetSourceTimestamp("2026-11-11T00:00:00"))
        assertNull(widgetSourceTimestamp("unknown"))
    }

    @Test fun championTotalsDoNotCoerceUnknownPolesToZero() {
        val raw = """{"lastSeason":2022,"profiles":{"champ":{"id":"champ","name":"Champion","seasons":[{"completed":true,"position":1,"wins":2,"podiums":3,"qualifyingFirsts":null}]}}}"""
        val champion = bundledWidgetChampions(raw).single()
        assertEquals(1, champion.titles)
        assertEquals(2, champion.wins)
        assertNull(champion.poles)
        assertEquals("Records through 2022", champion.coverage)
    }

    @Test fun firebaseBoundaryDistinguishesMissingPointsFromPublishedZero() = kotlinx.coroutines.runBlocking {
        val root = com.google.firebase.database.RecordingDatabaseReference()
        val repository = com.sana.racedash.data.FirebaseRepository(root)
        val driverRows = async { repository.getStandingsFlow().first { it is com.sana.racedash.data.Result.Success } }
        val teamRows = async { repository.getConstructorStandingsFlow().first { it is com.sana.racedash.data.Result.Success } }
        kotlinx.coroutines.withTimeout(5_000) {
            while (root.children["driverStandings"]!!.attached == 0 || root.children["constructorStandings"]!!.attached == 0) kotlinx.coroutines.yield()
        }
        root.children["driverStandings"]!!.emit(listOf(mapOf("code" to "NOR"), mapOf("code" to "LEC", "points" to 0), mapOf("code" to "HAM", "points" to 0.5)))
        root.children["constructorStandings"]!!.emit(listOf(mapOf("name" to "McLaren")))
        val drivers = (kotlinx.coroutines.withTimeout(5_000) { driverRows.await() } as com.sana.racedash.data.Result.Success).data
        val teams = (kotlinx.coroutines.withTimeout(5_000) { teamRows.await() } as com.sana.racedash.data.Result.Success).data
        assertEquals("", drivers[0].points)
        assertEquals("", drivers[0].wins)
        assertEquals("0", drivers[1].points)
        assertEquals("0.5", drivers[2].points)
        assertEquals("", teams.single().points)
        assertEquals("", teams.single().wins)
    }

    @Test fun newlyCompletedSessionCannotReuseAnOlderClassificationDuringResultOutage() {
        val oldRows = listOf(WidgetResult(1, "Lando Norris", "NOR", "McLaren", "1:20.500"))
        val previous = WidgetSnapshot(races = listOf(race(1, SessionStatus.SCHEDULED).copy(sessions = listOf(
            WidgetSession("Practice 1", 100, 1, SessionStatus.COMPLETED), WidgetSession("Qualifying", 500, 1, SessionStatus.COMPLETED)))),
            lastSession = WidgetSessionResult(1, "Race 1", "Practice 1", 100, oldRows))
        val resolver = com.sana.racedash.data.ProfileIdentityResolver(emptyList(), emptyList())
        val snapshot = mapWidgetSnapshot(previous, null, null, null, null, resolver, null, 1_000)
        assertEquals("Qualifying", snapshot.lastSession?.session)
        assertTrue(snapshot.lastSession!!.rows.isEmpty())
        val matching = previous.copy(lastSession = WidgetSessionResult(1, "Race 1", "Qualifying", 500, oldRows))
        assertEquals(oldRows, mapWidgetSnapshot(matching, null, null, null, null, resolver, null, 1_000).lastSession?.rows)
    }

    @Test fun cancelledAndPostponedParentsDoNotInferCompletedSessions() {
        val completed = race(1, SessionStatus.COMPLETED).copy(sessions = listOf(WidgetSession("Race", 100, 1, SessionStatus.COMPLETED)))
        for (status in listOf(SessionStatus.CANCELLED, SessionStatus.POSTPONED)) {
            val cancelled = race(2, status).copy(sessions = listOf(WidgetSession("Race", 200, 1, SessionStatus.SCHEDULED)))
            assertEquals(1, latestWidgetSession(listOf(completed, cancelled), emptyMap(), 100_000)?.raceId)
        }
    }

    @Test fun explicitlyCompletedPracticeSurvivesParentRaceCancellation() {
        val cancelled = race(2, SessionStatus.CANCELLED).copy(sessions = listOf(WidgetSession("Practice 1", 200, 1, SessionStatus.COMPLETED)))
        assertEquals("Practice 1", latestWidgetSession(listOf(cancelled), emptyMap(), 100_000)?.session)
    }

    private fun race(id: Int, status: SessionStatus) = WidgetRace(id, id, "Race $id", "R$id", "Venue", 10_000L + id, status)
}
