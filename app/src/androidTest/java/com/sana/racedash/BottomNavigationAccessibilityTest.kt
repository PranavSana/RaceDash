package com.sana.racedash

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test

class BottomNavigationAccessibilityTest {
    companion object { @get:ClassRule @JvmStatic val emulator = CommunityNavigationTest.emulator }
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun allFiveTabsCanBeTappedAndKeepTheirSelectionThroughSettings() {
        val role = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        val tabs = listOf("Home", "Races", "Drivers", "Teams", "Community")
        for (label in tabs) {
            val tab = ui.onNode(hasText(label) and role)
            tab.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performTouchInput { click(center) }
            tab.assertIsSelected()
            for (other in tabs - label) ui.onNode(hasText(other) and role).assertIsNotSelected()
            CommunityNavigationTest.captureScreen("shell-${label.lowercase()}")
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithContentDescription("Back").assertIsDisplayed()
            tab.assertIsSelected()
            ui.onNodeWithContentDescription("Back").performClick()
            tab.assertIsSelected()
        }
    }
}
