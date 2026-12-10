package com.sana.racedash

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.sana.racedash.data.CareerProfile
import com.sana.racedash.data.ProfileIdentity
import com.sana.racedash.data.ProfileKind
import com.sana.racedash.ui.components.RDTopBar
import com.sana.racedash.ui.share.SeasonRecapShareCard
import com.sana.racedash.ui.share.SharePreviewDialog
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProfileShareTest {
    @get:Rule val ui = createComposeRule()
    private fun profile(kind: ProfileKind) = CareerProfile(kind, ProfileIdentity("some_id", "Some Name"), emptyList(),
        coverageLabel = "Test", complete = true)

    private fun check(kind: ProfileKind, label: String) {
        var shares = 0
        ui.setContent { RaceDashTheme { Surface { CareerProfileScreen(profile(kind), onBack = {}, onShare = { shares++ }) } } }
        ui.onNodeWithContentDescription(label).assertIsDisplayed().performClick()
        assertEquals(1, shares)
    }

    // RacesScreen needs a full RaceCatalogViewModel, so the season action is checked on the exact top bar it renders.
    @Test fun seasonTopBarShareActionIsLabelledAndInvokesCallback() {
        var shares = 0
        ui.setContent { RaceDashTheme { Surface { RDTopBar("2026 Season", onShare = { shares++ }, shareLabel = "Share season") } } }
        ui.onNodeWithContentDescription("Share season").assertIsDisplayed().performClick()
        assertEquals(1, shares)
    }

    @Test fun communityTopBarShareActionIsLabelledAndInvokesCallback() {
        var shares = 0
        ui.setContent { RaceDashTheme { Surface { RDTopBar("Community", onShare = { shares++ }, shareLabel = "Share Community") } } }
        ui.onNodeWithContentDescription("Share Community").assertIsDisplayed().performClick()
        assertEquals(1, shares)
    }

    @Test fun personalRecapKeepsFourViewingModesAndWordmarkOnCanvas() {
        val modes = listOf("Live", "Replay", "Highlights", "At the circuit")
        ui.setContent {
            RaceDashTheme {
                SharePreviewDialog("season-recap-test", onDismiss = {}, fitCardWidth = true) {
                    SeasonRecapShareCard(2022, 12, 22, 16, modes.map { it to 4 }, "Monte Carlo")
                }
            }
        }
        modes.forEach { ui.onNodeWithText(it, ignoreCase = true).assertIsDisplayed() }
        ui.onNodeWithContentDescription("RaceDash").assertIsDisplayed()
    }

    @Test fun driverShareActionIsLabelledAndInvokesCallback() = check(ProfileKind.DRIVER, "Share driver")
    @Test fun teamShareActionIsLabelledAndInvokesCallback() = check(ProfileKind.CONSTRUCTOR, "Share team")
}
