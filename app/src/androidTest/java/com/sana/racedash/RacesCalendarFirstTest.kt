package com.sana.racedash

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.sana.racedash.data.*
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** Races is the race calendar: it starts with it, hosts no championship content, and History discovery follows it. */
class RacesCalendarFirstTest {
    @get:Rule val ui = createComposeRule()

    private fun calendar(year: Int) = CatalogSeason(year, listOf(CatalogRace(
        RaceIdentity(year, 1), "Australian Grand Prix", LocalDate.of(year, 3, 17),
        CatalogCircuit("albert_park", "Albert Park", "Melbourne", "Australia"), RaceCatalogSource.KAGGLE_LEGACY, true)))

    private fun check(year: Int) {
        ui.setContent {
            RaceDashTheme { Surface(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize()) {
                    RacesSeasonContent(year, Result.Success(calendar(year)), 0, {}, {}, {}, discoverHistory = { Text("Discover slot", Modifier.testTag("discover")) })
                }
            } }
        }
        ui.onNodeWithText("RACE CALENDAR").assertIsDisplayed()
        listOf("Championship progression", "Standings", "Constructors", "Drivers").forEach { ui.onAllNodesWithText(it, substring = true).assertCountEquals(0) }
        ui.onNodeWithTag("championship-progression").assertDoesNotExist()
        // One race keeps everything on screen, so vertical positions show the order: calendar, then its race, then discovery.
        val calendarTop = ui.onNodeWithText("RACE CALENDAR").getUnclippedBoundsInRoot().top
        val raceTop = ui.onNodeWithText("Australian", substring = true).getUnclippedBoundsInRoot().top
        val discoverTop = ui.onNodeWithTag("discover").getUnclippedBoundsInRoot().top
        assertTrue("calendar heading first", calendarTop < raceTop)
        assertTrue("History discovery must follow the calendar", raceTop < discoverTop)
    }

    @Test fun activeSeasonStartsWithTheCalendar() = check(2026)
    @Test fun historicalSeasonStartsWithTheCalendar() = check(2025)
}
