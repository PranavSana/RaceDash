package com.sana.racedash

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.Result
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test

class ReadyFor2027NavigationTest {
    companion object {
        @get:ClassRule @JvmStatic val emulator = CommunityNavigationTest.emulator
    }

    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val arguments get() = InstrumentationRegistry.getArguments()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun waitText(text: String) {
        ui.waitUntil(25_000) { ui.onAllNodesWithText(text, ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun seasonCompleteAndSignedOutHold() {
        assumeTrue(arguments.getString("year") == "2026")
        waitText("2026 World Champion")
        CommunityNavigationTest.captureScreen("2026-season-complete")
        val prefs = SettingsPreferences(context)
        try {
            runBlocking { prefs.holdResults("2026-23-gp", System.currentTimeMillis() + 300_000) }
            waitText("Results held")
            ui.onNodeWithText("2026 World Champion", ignoreCase = true).assertDoesNotExist()
            CommunityNavigationTest.captureScreen("signed-out-hold-home")
            ui.onAllNodesWithText("Drivers").onLast().performClick()
            waitText("Reveal race results to see driver standings.")
            CommunityNavigationTest.captureScreen("signed-out-hold-standings")
            runBlocking { prefs.revealResults("2026-23-gp") }
            waitText("Standings")
        } finally {
            runBlocking { prefs.revealResults("2026-23-gp") }
        }
    }

    @Test fun preparedTestingAndFrozenArchive() {
        assumeTrue(arguments.getString("year") == "2027")
        waitText("Pre-season testing")
        CommunityNavigationTest.captureScreen("2027-pre-season-testing")
        ui.onAllNodesWithText("Drivers").onLast().performClick()
        waitText("Standings start after round 1")
        CommunityNavigationTest.captureScreen("2027-empty-standings")
        val live = (context.applicationContext as RaceDashApplication).raceData
        runBlocking {
            val frozen = withTimeout(20_000) { live.archive(2026) }
            assertNotNull(frozen)
            assertEquals(2026, frozen?.championship?.season)
            assertTrue(frozen?.results?.get(23)?.raceResults?.isNotEmpty() == true)
        }
    }

    @Test fun captureVisualShell() {
        assumeTrue(arguments.getString("visual") == "true")
        waitText("2026 World Champion")
        CommunityNavigationTest.captureScreen("shell-home")
        for (tab in listOf("Races", "Drivers", "Teams", "Community")) {
            ui.onAllNodesWithText(tab).onLast().performClick()
            when (tab) {
                "Races" -> waitText("2026 Season")
                "Drivers" -> waitText("Drivers' championship")
                "Teams" -> waitText("Constructors' championship")
                "Community" -> waitText("Discover")
            }
            CommunityNavigationTest.captureScreen("shell-${tab.lowercase()}")
        }
    }

    @Test fun archiveRoundUsesSharedTelemetryParser() {
        assumeTrue(arguments.getString("year") == "2026")
        val live = (context.applicationContext as RaceDashApplication).raceData
        runBlocking {
            val state = withTimeout(45_000) { live.telemetry(2025, 1).first { it !is Result.Loading } }
            assertTrue("Archive telemetry returned $state", state is Result.Success)
            val telemetry = (state as Result.Success).data
            assertTrue(telemetry.lapTimes.isNotEmpty())
            assertTrue(telemetry.gapToLeader.isNotEmpty())
            assertTrue(telemetry.qualifying?.speedTraces.orEmpty().all { it.points.size <= 300 })
            assertTrue(telemetry.practicePace?.drivers.orEmpty().all { it.laps >= 6 })
        }
    }
}
