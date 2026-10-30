package com.sana.racedash

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.unit.dp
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

/**
 * Races order by season kind. Active season: calendar, then history discovery (its championship is on Drivers).
 * Historical season: official final standings, then calendar, then history discovery. Progression is never in Races.
 */
class RacesCalendarFirstTest {
    @get:Rule val ui = createComposeRule()

    private fun calendar(year: Int) = CatalogSeason(year, listOf(CatalogRace(
        RaceIdentity(year, 1), "Australian Grand Prix", LocalDate.of(year, 3, 17),
        CatalogCircuit("albert_park", "Albert Park", "Melbourne", "Australia"), RaceCatalogSource.KAGGLE_LEGACY, true)))

    private fun standings(year: Int) = SeasonChampionship(year, true,
        listOf("Alpha Driver", "Bravo Driver").mapIndexed { i, name -> ChampionshipStanding("d$i", i + 1, name, team = "Team $i", points = "${100 - i * 10}", wins = 3 - i) },
        listOf("Team 0", "Team 1").mapIndexed { i, name -> ChampionshipStanding("t$i", i + 1, name, points = "${150 - i * 20}") },
        constructorsContested = true, snapshotRound = 1)

    private fun show(year: Int, championship: SeasonChampionship?) {
        ui.setContent {
            // Tall host: every lazy item is composed, so section positions can be compared directly.
            RaceDashTheme { Surface(Modifier.fillMaxSize()) { Box(Modifier.requiredHeight(5000.dp)) {
                RacesSeasonContent(year, Result.Success(calendar(year)), 0, {}, {}, {}, championship?.let { Result.Success(it) },
                    discoverHistory = { Text("Discover slot", Modifier.testTag("discover")) })
            } } }
        }
        ui.onNodeWithTag("championship-progression").assertDoesNotExist()
        ui.onAllNodesWithText("Championship progression", substring = true).assertCountEquals(0)
    }

    private fun top(text: String) = ui.onNodeWithText(text, substring = true).getUnclippedBoundsInRoot().top

    @Test fun activeSeasonShowsCalendarThenDiscoveryAndNoStandings() {
        show(2026, null)
        ui.onNodeWithText("RACE CALENDAR").assertExists()
        listOf("Standings", "Constructors", "World Champion", "Championship leader").forEach { ui.onAllNodesWithText(it, substring = true, ignoreCase = true).assertCountEquals(0) }
        assertTrue("calendar first", top("RACE CALENDAR") < top("Australian"))
        assertTrue("discovery after calendar", top("Australian") < ui.onNodeWithTag("discover").getUnclippedBoundsInRoot().top)
    }

    @Test fun historicalSeasonShowsStandingsThenCalendarThenDiscovery() {
        show(2025, standings(2025))
        ui.onNodeWithTag("driver-champion").assertTextEquals("Alpha Driver")
        ui.onNode(hasText("Constructors") and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).assertExists()
        val champion = ui.onNodeWithTag("driver-champion").getUnclippedBoundsInRoot().top
        val calendarTop = top("RACE CALENDAR")
        val race = top("Australian")
        val discover = ui.onNodeWithTag("discover").getUnclippedBoundsInRoot().top
        assertTrue("standings first", champion < calendarTop)
        assertTrue("calendar second", calendarTop < race && race < discover)
        assertTrue("discovery last", calendarTop < discover)
    }
}
