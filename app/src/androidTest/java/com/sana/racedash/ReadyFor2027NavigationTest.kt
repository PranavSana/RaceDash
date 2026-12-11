package com.sana.racedash

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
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
import java.io.File

class ReadyFor2027NavigationTest {
    companion object {
        @get:ClassRule @JvmStatic val emulator = CommunityNavigationTest.emulator
    }

    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val arguments get() = InstrumentationRegistry.getArguments()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun waitText(text: String, substring: Boolean = false) {
        ui.waitUntil(25_000) {
            ui.onAllNodesWithText(text, substring = substring, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
        }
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

    @Test fun switchesAnOpenHomeToTheNewSeason() {
        assumeTrue(arguments.getString("liveRollover") == "true")
        waitText("2026 World Champion")
        CommunityNavigationTest.captureScreen("live-before-rollover")
        val ready = File(context.getExternalFilesDir(null), "verification/rollover-ready")
        try {
            ready.parentFile?.mkdirs()
            ready.writeText("2026")
            waitText("Pre-season testing")
            ui.onNodeWithText("QA1", substring = true).assertExists()
            CommunityNavigationTest.captureScreen("live-after-rollover")
            ui.onAllNodesWithText("Races").onLast().performClick()
            waitText("2027 Season")
            waitText("Cancelled", substring = true)
            waitText("0 / 2 rounds complete")
            CommunityNavigationTest.captureScreen("live-2027-calendar")
            ui.onNodeWithText("Upcoming").performClick()
            ui.onNodeWithText("Cancelled", substring = true).assertDoesNotExist()
        } finally {
            ready.delete()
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

class ArchiveAnalyticsNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun waitText(text: String) {
        try {
            ui.waitUntil(25_000) {
                ui.onAllNodesWithText(text, ignoreCase = true, substring = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError("Missing $text\n${ui.onRoot().printToString()}", error)
        }
    }

    @Test fun rendersHistoricalGapAndPenaltyCards() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val race = InstrumentationRegistry.getArguments().getString("archiveRace")
        assumeTrue(race != null)
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("racedash://race/$race")
        }
        ActivityScenario.launch<MainActivity>(intent).use {
            waitText("Historical results")
            ui.onNodeWithText("Telemetry").performClick()
            waitText("Gap to leader")
            CommunityNavigationTest.captureScreen("$race-gap-to-leader")
            ui.onNodeWithText("Timeline").performClick()
            waitText("Penalties and track limits")
            CommunityNavigationTest.captureScreen("$race-penalty-digest")
        }
    }

    @Test fun opensArchivedQualifyingAndPenaltyDecisions() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val race = InstrumentationRegistry.getArguments().getString("archiveRace")
        assumeTrue(race != null)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("racedash://race/$race"),
            instrumentation.targetContext, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            val expectRain = InstrumentationRegistry.getArguments().getString("wetQualifying") == "true"
            if (expectRain) {
                waitText("Telemetry")
                ui.onNodeWithText("Telemetry").performClick()
                waitText("Gap to leader")
                ui.onNode(hasContentDescription("Gap to leader in seconds", substring = true))
                    .performTouchInput { swipeUp() }
                waitText("Position trace")
                ui.onNodeWithText("Results").performClick()
            }
            waitText("Qualifying")
            ui.onNode(hasText("Qualifying") and hasClickAction()).performScrollTo().performClick()
            waitText("Pole lap mini-sectors")
            if (expectRain) ui.onNodeWithText(" · Rain recorded", substring = true).assertIsDisplayed()
            CommunityNavigationTest.captureScreen("$race-mini-sectors")
            ui.onNodeWithText("See lap analysis").performScrollTo().performClick()
            val speed = hasContentDescription("Speed versus distance")
            val verticalList = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            ui.onNode(verticalList).performScrollToNode(speed)
            ui.onAllNodes(speed).onFirst().assertIsDisplayed().performTouchInput { click() }
            ui.onAllNodesWithText("km/h", substring = true).onFirst().assertExists()
            CommunityNavigationTest.captureScreen("$race-pole-speed")

            val practice = InstrumentationRegistry.getArguments().getString("practiceSession")
            if (practice != null) {
                val sessions = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)
                val practicePill = hasText(practice) and hasClickAction()
                ui.onAllNodes(sessions).onLast().performScrollToNode(practicePill)
                ui.onNode(practicePill).performClick()
                waitText("Race pace preview")
                CommunityNavigationTest.captureScreen("$race-practice-pace")
            }

            ui.onNodeWithText("Timeline").performClick()
            waitText("Penalties and track limits")
            ui.onNodeWithText("Show decisions").performScrollTo().performClick()
            ui.onNodeWithText("Hide decisions").assertExists()
            CommunityNavigationTest.captureScreen("$race-penalty-decisions")
        }
    }

    @Test fun sparseArchivePracticeDoesNotInventAPacePreview() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val race = "2024-04-gp" // Suzuka FP2. The completed archive has no qualifying long run.
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("racedash://race/$race"), context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            waitText("Practice 2")
            ui.onNodeWithText("Practice 2").performScrollTo().performClick()
            waitText("laps")
            ui.waitUntil(20_000) { ui.onAllNodesWithText("Loading session analytics").fetchSemanticsNodes(false).isEmpty() }
            ui.onNodeWithText("Race pace preview", ignoreCase = true).assertDoesNotExist()
            CommunityNavigationTest.captureScreen("$race-sparse-practice")
        }
    }
}
