package com.sana.racedash

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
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
}
