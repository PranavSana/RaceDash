package com.sana.racedash.widget

import com.sana.racedash.SessionStatus
import org.junit.Assert.*
import org.junit.Test

class WidgetConfigurationTest {
    @Test fun driverAndTeamOptionsUseOnlyCurrentSnapshotCanonicalIdentities() {
        val snapshot = WidgetSnapshot(drivers = listOf(WidgetStanding("driver-id", "Current Driver", "CUR", "Current Team", null, null, null)),
            teams = listOf(WidgetStanding("team-id", "Current Team", "team", "Current Team", null, null, null, listOf("CUR", "NEW"))))
        assertEquals(listOf("driver-id"), widgetOptions(WidgetKind.FAVOURITE_DRIVER, snapshot, 0).map { it.id })
        assertEquals(listOf("driver-id"), widgetOptions(WidgetKind.DRIVER_TIMELINE, snapshot, 0).map { it.id })
        assertEquals(listOf("team-id"), widgetOptions(WidgetKind.FAVOURITE_TEAM, snapshot, 0).map { it.id })
        assertEquals("CUR · NEW", widgetOptions(WidgetKind.TEAM_MINI, snapshot, 0).single().detail)
        assertTrue(widgetOptions(WidgetKind.FAVOURITE_DRIVER, WidgetSnapshot(), 0).isEmpty())
    }

    @Test fun raceSelectionExcludesPastCancelledPostponedAndCompletedEvents() {
        fun race(id: Int, start: Long, status: SessionStatus = SessionStatus.SCHEDULED) = WidgetRace(id, id, "Race " + id, "R" + id, "Venue", start, status)
        val snapshot = WidgetSnapshot(races = listOf(race(1, 200), race(2, 150), race(3, 90), race(4, 200, SessionStatus.CANCELLED),
            race(5, 200, SessionStatus.POSTPONED), race(6, 200, SessionStatus.COMPLETED)))
        val options = widgetOptions(WidgetKind.COUNTDOWN, snapshot, 100)
        assertEquals(listOf("", "2", "1"), options.map { it.id })
        assertEquals("Follow the next Grand Prix", options.first().name)
    }

    @Test fun championChoicesComeFromSupportedCareerRecordsAndHaveNoImplicitSelection() {
        val snapshot = WidgetSnapshot(champions = listOf(WidgetChampion("champion-id", "Recorded Champion", 1, 5, null, null, "Completed seasons through 2022")))
        val option = widgetOptions(WidgetKind.CHAMPION, snapshot, 0).single()
        assertEquals("champion-id", option.id)
        assertEquals("Completed seasons through 2022", option.detail)
        assertTrue(widgetOptions(WidgetKind.CHAMPION, WidgetSnapshot(), 0).isEmpty())
    }
}
