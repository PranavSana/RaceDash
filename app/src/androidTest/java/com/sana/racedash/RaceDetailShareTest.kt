package com.sana.racedash

import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.RoundResults
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime

class RaceDetailShareTest {
    @get:Rule val ui = createComposeRule()
    private val race = Race(1, "British Grand Prix", "Britain", "UK", "Silverstone", "Silverstone", 52, 5.89, 1950,
        LocalDateTime.of(2099, 7, 5, 14, 0), 0, "", false, "", 0, "", 1, SessionStatus.SCHEDULED)

    @Test fun shareActionIsLabelledAndInvokesCallback() {
        var shares = 0
        ui.setContent { RaceDashTheme { Surface { RaceDetailScreen(race, onShare = { shares++ }, onBack = {}) } } }
        ui.onNodeWithContentDescription("Share race").assertIsDisplayed().performClick()
        assertEquals(1, shares)
    }

    @Test fun noShareActionWithoutCallback() {
        ui.setContent { RaceDashTheme { Surface { RaceDetailScreen(race, onBack = {}) } } }
        ui.onNodeWithContentDescription("Share race").assertDoesNotExist()
    }

    @Test fun liveSessionWithNoProviderDataTransitionsToPublishedClassification() {
        val start = LocalDateTime.now().minusMinutes(10)
        val postponedStart = start.plusHours(2)
        val live = mutableStateOf(race.copy(raceDateTime = postponedStart,
            sessions = listOf(Session("Race", postponedStart, status = SessionStatus.DELAYED))))
        val results = mutableStateOf<RoundResults?>(null)
        ui.setContent {
            RaceDashTheme { Surface { RaceDetailScreen(live.value, results.value, onBack = {}) } }
        }
        val list = ui.onNodeWithTag("race-detail-content")
        val postponed = "Session start time has been moved back"
        list.performScrollToNode(hasText(postponed))
        ui.onNodeWithText(postponed).assertIsDisplayed()
        ui.runOnIdle {
            live.value = live.value.copy(raceDateTime = start, sessions = listOf(Session("Race", start)))
        }
        val eta = "Results usually arrive about 75 min after the chequered flag"
        list.performScrollToNode(hasText(eta, substring = true))
        ui.onNodeWithText("LIVE NOW", substring = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("Share race").assertDoesNotExist()
        ui.runOnIdle {
            val completed = start.minusHours(2)
            live.value = live.value.copy(status = SessionStatus.COMPLETED,
                sessions = listOf(Session("Race", completed, status = SessionStatus.COMPLETED)))
        }
        val resultsTab = hasText("Results") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        list.performScrollToNode(resultsTab)
        ui.onNode(resultsTab).performClick()
        list.performScrollToNode(hasText("Results not published", ignoreCase = true))
        ui.onNodeWithText(eta, substring = true).assertIsDisplayed()
        ui.runOnIdle {
            results.value = RoundResults(raceResults = listOf(
                RaceResult(1, "QA1", "Demo Winner", "Demo Racing", "1:30:00", "25", 1, "Finished")
            ))
        }
        list.performScrollToNode(hasText("Demo Winner"))
        ui.onAllNodes(hasText("Demo Winner")).onFirst().assertIsDisplayed()
    }
}
