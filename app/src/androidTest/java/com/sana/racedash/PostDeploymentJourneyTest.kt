package com.sana.racedash

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*

class PostDeploymentJourneyTest {
    companion object {
        @get:ClassRule @JvmStatic val emulator = CommunityNavigationTest.emulator
    }

    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val options get() = InstrumentationRegistry.getArguments()
    private fun await(label: String) = ui.waitUntil(25_000) {
        ui.onAllNodesWithText(label, ignoreCase = true).fetchSemanticsNodes(false).isNotEmpty()
    }
    private fun capture(name: String) = CommunityNavigationTest.captureScreen(name)
    private fun scroll(label: String) = ui.onAllNodes(hasScrollToIndexAction()).onFirst()
        .performScrollToNode(hasText(label))

    @Test fun previewAndReturn() {
        Assume.assumeTrue(options.getString("year") == "2026")
        if (options.getString("upcoming") != "true") {
            await("2026 World Champion")
            capture("championship")
            ui.onNodeWithText("See 2027 season").performScrollTo().performClick()
        }
        await("View 2026 season")
        await("2027 calendar")
        capture("upcoming")
        scroll("Bahrain Grand Prix")
        ui.onNodeWithText("Bahrain Grand Prix").performClick()
        val sprint = hasText("Sprint Qualifying", substring = true)
        ui.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(sprint)
        ui.onNode(sprint).assertIsDisplayed()
        ui.waitForIdle()
        capture("calendar")
        scroll("View 2026 season")
        ui.onNodeWithText("View 2026 season").performClick()
        await("2026 World Champion")
    }

    @Test fun substitutesAndChampionships() {
        Assume.assumeTrue(options.getString("year") == "2026")
        ui.onAllNodesWithText("Drivers").onLast().performClick()
        await("Standings")
        for ((name, key) in listOf("Ryo Hirakawa" to "hir", "Rafael Câmara" to "cam",
                "Liam Lawson" to "law", "Fernando Alonso" to "alo")) {
            scroll(name)
            ui.onNodeWithText(name).performClick()
            await("Career record")
            ui.onNodeWithTag("career-name").assertTextEquals(name)
            ui.onNodeWithTag("career-stat-wins").assertExists()
            capture(key)
            if (key == "law") {
                ui.onNodeWithTag("career-content").performScrollToNode(hasText("2024"))
                capture("law-timeline")
            }
            ui.onNodeWithContentDescription("Back").performClick()
        }
        ui.onAllNodesWithText("Teams").onLast().performClick()
        ui.waitUntil(20_000) { ui.onAllNodesWithText("McLaren", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("McLaren", substring = true).onFirst().performClick()
        await("Career record")
        ui.onNodeWithTag("career-stat-titles").assertTextContains("10")
        capture("mclaren")
    }
}
