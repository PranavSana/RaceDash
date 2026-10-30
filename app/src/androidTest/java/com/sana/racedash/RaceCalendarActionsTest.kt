package com.sana.racedash

import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime

class RaceCalendarActionsTest {
    @get:Rule val ui = createComposeRule()
    private val base = LocalDateTime.now().plusDays(10)
    private val sessions = listOf(
        Session("Practice 1", base), Session("Qualifying", base.plusDays(1)), Session("Race", base.plusDays(2), 120))
    private val race = Race(1, "Japanese Grand Prix", "Japan", "Japan", "Suzuka", "Suzuka Circuit", 53, 5.8, 1987,
        base.plusDays(2), 0, "", false, "", 0, "", 1, SessionStatus.SCHEDULED, sessions)

    private fun scrollTo(matcher: SemanticsMatcher) {
        ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(matcher)
    }

    @Test fun sessionCalendarActionIsNamedAndPassesTheSession() {
        var added: Session? = null
        ui.setContent { RaceDashTheme { Surface { RaceDetailScreen(race, onAddToCalendar = { added = it }, onBack = {}) } } }
        val action = hasContentDescription("Add Qualifying to calendar")
        scrollTo(action)
        ui.onNode(action).assertIsDisplayed().performClick()
        assertEquals("Qualifying", added?.name)
        ui.onNode(hasContentDescription("Add Race to calendar")).assertExists()
    }

    @Test fun weekendMenuOffersShareAndCopyAndTheTimeZoneIsStatedOnce() {
        var shared = 0; var copied = 0
        ui.setContent { RaceDashTheme { Surface { RaceDetailScreen(race, onShareSchedule = { shared++ }, onCopySchedule = { copied++ }, onBack = {}) } } }
        val menu = hasContentDescription("Japanese Grand Prix schedule actions")
        scrollTo(menu)
        ui.onNodeWithText("Times in your local time zone", substring = true).assertExists()
        ui.onNode(menu).performClick(); ui.onNodeWithText("Share schedule").performClick()
        ui.onNode(menu).performClick(); ui.onNodeWithText("Copy schedule").performClick()
        assertEquals(1, shared); assertEquals(1, copied)
    }
}
