package com.sana.racedash

import android.content.pm.ActivityInfo
import android.content.res.Configuration

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuth
import com.sana.racedash.legal.LegalDocuments
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import java.io.File
import java.io.FileOutputStream
import android.graphics.Bitmap

/** Real app navigation; every Firebase transport is redirected before Activity construction. */
class CommunityNavigationTest {
    companion object {
        fun captureScreen(name: String, enabled: Boolean = InstrumentationRegistry.getArguments().getString("visual") == "true") {
            if (!enabled) return
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.waitForIdleSync()
            android.os.SystemClock.sleep(500)
            val folder = File(instrumentation.targetContext.getExternalFilesDir(null), "verification").apply { mkdirs() }
            FileOutputStream(File(folder, "${InstrumentationRegistry.getArguments().getString("config") ?: "normal"}-$name.png")).use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        @get:ClassRule @JvmStatic val emulator = object : ExternalResource() {
            override fun before() {
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                InstrumentationRegistry.getArguments().getString("theme")?.let { value ->
                    kotlinx.coroutines.runBlocking { SettingsPreferences(context).setThemeMode(ThemeMode.fromStored(value)) }
                }
                FirebaseAuth.getInstance().signOut()
            }
        }
    }
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val tabRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private fun tab(label: String) = ui.onAllNodes(hasText(label) and tabRole).onLast()
    private fun waitText(text: String) = ui.waitUntil(20_000) { ui.onAllNodesWithText(text, ignoreCase = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
    private fun capture(name: String) {
        ui.waitForIdle()
        captureScreen(name)
    }
    private fun communityTab(label: String) = ui.onNode(hasText(label) and tabRole)
    private fun settings() { ui.onNodeWithContentDescription("Settings").performClick(); waitText("Privacy & Legal") }

    @Test fun fiveTabsSettingsBackAndAnonymousCommunity() {
        ui.onAllNodes(tabRole).assertCountEquals(5)
        ui.onNodeWithText("Profile").assertDoesNotExist()
        for (label in listOf("Home", "Races", "Drivers", "Teams", "Community")) {
            tab(label).performClick(); tab(label).assertIsSelected()
            if (label == "Community") {
                communityTab("Ratings").performClick()
                ui.waitUntil(20_000) { ui.onAllNodes(hasContentDescription("Rank ", substring = true)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            }
            capture("root-${label.lowercase()}")
            settings()
            capture("settings-${label.lowercase()}")
            tab(label).assertIsSelected()
            ui.onNodeWithContentDescription("Settings").assertDoesNotExist()
            ui.onNodeWithContentDescription("Back").performClick()
            ui.waitUntil(10_000) { runCatching { tab(label).assertIsSelected() }.isSuccess }
        }
        ui.onNodeWithContentDescription("Back").assertDoesNotExist()
        settings()
        ui.onNodeWithText("Sign in", useUnmergedTree = true).performClick()
        waitText("Continue with Google")
        ui.onNodeWithText("Email").assertExists()
        ui.onNodeWithText("Password").assertExists()
        ui.onNodeWithText("Create account").assertExists()
        ui.onNodeWithText("Continue browsing").performScrollTo().performClick()
        ui.onNodeWithText("Delete account").assertDoesNotExist()
    }

    @Test fun allSixLegalRoutesUseBundledDatedTextAndReturnToSettings() {
        settings()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val contact = LegalDocuments.config(context).getString("[PRIVACY/SUPPORT EMAIL]")
        for (document in LegalDocuments.documents) {
            ui.onNodeWithText(document.title).performScrollTo().performClick()
            val content = LegalDocuments.content(context, document)
            val heading = content.lineSequence().first().trimStart('#').trim()
            waitText(heading)
            assertTrue(content.isNotBlank())
            if (content.contains("Effective date:")) ui.onAllNodesWithText("Effective date:", substring = true).onFirst().assertTextContains("October 26, 2026", substring = true)
            capture("legal-${document.route}")
            val finalSection = when (document.route) {
                "terms" -> "12. Governing law and contact"
                "privacy" -> "12. Changes and contact"
                else -> null
            }
            if (finalSection != null) {
                ui.onNodeWithText(finalSection).performScrollTo().assertIsDisplayed()
                ui.onAllNodesWithText(contact, substring = true).onLast()
                    .performScrollTo().assertIsDisplayed()
                capture("legal-${document.route}-end")
            }
            ui.onNodeWithContentDescription("Settings").assertDoesNotExist()
            ui.onNodeWithContentDescription("Back").performClick()
            waitText("Privacy & Legal")
        }
    }

    @Test fun calendarPickerHistoricalClassificationAndRecentShortcut() {
        tab("Races").performClick()
        var selectedYear = 2026
        for (year in listOf(1950, 1998, 2022)) {
            ui.onNodeWithText("$selectedYear season").performClick()
            waitText("Choose season")
            capture("picker-$year")
            ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(year.toString()))
            ui.onAllNodesWithText(year.toString()).onLast().performClick()
            selectedYear = year
            waitText("$year Season")
            val first = if (year == 1950) "British" else if (year == 1998) "Australian" else "Bahrain"
            ui.onNodeWithTag("season-content").performScrollToNode(hasText(first, substring = true))
            capture("calendar-$year")
            ui.onNodeWithText(first, substring = true).performClick()
            waitText("Classification")
            capture("history-$year")
            ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Classification", ignoreCase = true))
            ui.onNodeWithText("Classification", ignoreCase = true).assertExists()
            ui.onNodeWithContentDescription("Back").performClick()
            waitText("$year Season")
        }
        ui.onNodeWithText("2026", useUnmergedTree = true).performClick()
        waitText("2026 season")
    }
    @Test fun everyConstructorOpensItsOwnDetailAndReturnsToTeams() {
        tab("Teams").performClick()
        ui.waitUntil(20_000) { ui.onAllNodesWithText("1   ", substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        for (team in get2026Teams()) {
            val matcher = hasText("   ${team.shortName}", substring = true)
            ui.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
            capture("team-list-${team.id}")
            ui.onNode(matcher).performClick()
            ui.waitUntil(20_000) { ui.onAllNodesWithTag("career-name").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            tab("Teams").assertIsSelected()
            val profileName = if (team.id == "racing_bulls") "RB" else ConstructorBrand.resolve(team.id).displayName
            ui.onNodeWithTag("career-name").assertTextContains(profileName, substring = true)
            capture("team-hero-${team.id}")
            ui.onNodeWithContentDescription("Back").performClick()
        }
    }


    @Test fun completedCommunityRaceDiscussionAndAnonymousParticipation() {
        tab("Community").performClick()
        communityTab("Ratings").performClick()
        val cards = hasContentDescription("Rank ", substring = true) and hasClickAction()
        ui.waitUntil(20_000) { ui.onAllNodes(cards).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        val australia1998 = cards and hasContentDescription("Australian Grand Prix, 1998", substring = true)
        val verticalList = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        ui.onNode(verticalList).performScrollToNode(australia1998)
        ui.onNode(australia1998).performClick()
        waitText("Rate this race")
        tab("Community").assertIsSelected()
        waitText("1 rating · 1 written review · 47 comments")
        ui.onNodeWithContentDescription("Sort comments, Best replies").assertExists()
        ui.onAllNodesWithText("Discussion ·", substring = true).assertCountEquals(0)
        ui.onNodeWithText("Rate this race").performClick()
        waitText("Continue with Google")
        ui.onNodeWithText("Continue browsing").performScrollTo().performClick()
        ui.onNode(verticalList).performScrollToNode(hasText("Discuss the race strategy and the final laps."))
        waitText("Fixture comment 44: the race pace was decisive.")
        capture("unified-community-race")
        val collapse = hasText("Hide 47 replies")
        ui.onNode(verticalList).performScrollToNode(collapse)
        ui.onNode(collapse).assertIsDisplayed().performClick()
        ui.onNodeWithText("View 47 replies").assertExists().performClick()
        waitText("Fixture comment 44: the race pace was decisive.")
        ui.onNodeWithContentDescription("Back").performClick()
        tab("Community").assertIsSelected()
        ui.onNodeWithText("Rate this race").assertDoesNotExist()
    }

    @Test fun discoverCollectionsRoundTripAndTabSelectionSurvivesRecreation() {
        tab("Community").performClick()
        communityTab("Discover").assertIsSelected()
        communityTab("Diary").assertIsNotSelected()
        communityTab("You").assertIsNotSelected()
        ui.waitUntil(20_000) { ui.onAllNodesWithTag("community-feature-ticket").fetchSemanticsNodes().isNotEmpty() }
        capture("discover")
        val list = ui.onNodeWithTag("community-discover-list")
        list.performScrollToNode(hasText("Classic races"))
        capture("discover-collections")
        ui.onNodeWithText("Classic races").performClick()
        waitText("Classic races")
        ui.onNodeWithTag("community-collection-list").assertIsDisplayed()
        capture("collection-classics")
        ui.onNodeWithText("British Grand Prix").performClick()
        waitText("Rate this race")
        tab("Community").assertIsSelected()
        capture("archive-community-page")
        ui.onNodeWithText("Race details").performClick()
        waitText("Classification")
        tab("Community").assertIsSelected()
        ui.onNodeWithContentDescription("Back").performClick()
        waitText("Rate this race")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithTag("community-collection-list").assertIsDisplayed()
        ui.onNodeWithContentDescription("Back").performClick()
        communityTab("Discover").assertIsSelected()
        list.performScrollToNode(hasTestTag("community-feature-ticket"))
        ui.onNodeWithTag("community-feature-ticket").performClick()
        waitText("Race details")
        tab("Community").assertIsSelected()
        ui.onNodeWithContentDescription("Back").performClick()
        communityTab("Discover").assertIsSelected()
        list.performScrollToNode(hasText("Pick a random classic"))
        ui.onNodeWithText("Pick a random classic").performClick()
        ui.waitUntil(20_000) {
            ui.onAllNodesWithText("Race details").fetchSemanticsNodes(false).isNotEmpty() ||
                ui.onAllNodesWithText("View race results").fetchSemanticsNodes(false).isNotEmpty()
        }
        tab("Community").assertIsSelected()
        ui.onNodeWithContentDescription("Back").performClick()
        communityTab("Ratings").performClick()
        waitText("Race ratings")
        ui.waitUntil(20_000) { ui.onAllNodes(hasContentDescription("Rank ", substring = true)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        capture("ratings")
        tab("Home").performClick()
        tab("Community").performClick()
        communityTab("Ratings").assertIsSelected()
        ui.activityRule.scenario.recreate()
        ui.waitUntil(10_000) { runCatching { communityTab("Ratings").assertIsSelected() }.isSuccess }
    }

    @Test fun unlistedArchiveRaceOffersResultsAndPreservesCommunitySelection() {
        // The review fixture omits this public projection and keeps the bundled catalog race.
        assumeTrue(InstrumentationRegistry.getArguments().getString("unlistedArchiveFixture") == "true")
        tab("Community").performClick()
        ui.waitUntil(20_000) { ui.onAllNodesWithTag("community-feature-ticket").fetchSemanticsNodes(false).isNotEmpty() }
        val discover = ui.onNodeWithTag("community-discover-list")
        discover.performScrollToNode(hasText("Classic races"))
        ui.onNodeWithText("Classic races").performClick()
        val collection = ui.onNodeWithTag("community-collection-list")
        collection.performScrollToNode(hasText("Italian Grand Prix"))
        ui.onAllNodesWithText("Italian Grand Prix").onFirst().performClick()
        waitText("View race results")
        tab("Community").assertIsSelected()
        ui.onNodeWithText("Classification").assertDoesNotExist()
        capture("unlisted-race-fallback")
        ui.onNodeWithText("View race results").performClick()
        waitText("Classification")
        tab("Community").assertIsSelected()
        capture("unlisted-race-results")
        ui.onNodeWithContentDescription("Back").performClick()
        waitText("View race results")
        ui.onNodeWithContentDescription("Back").performClick()
        collection.assertIsDisplayed()
    }

    @Test fun ratingsTabRemainsSelectedWhenEmulatorRotates() {
        tab("Community").performClick()
        communityTab("Ratings").performClick().assertIsSelected()
        val initial = ui.activity.resources.configuration.orientation
        val requested = if (initial == Configuration.ORIENTATION_PORTRAIT) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        try {
            ui.activityRule.scenario.onActivity { it.requestedOrientation = requested }
            ui.waitUntil(15_000) { ui.activity.resources.configuration.orientation != initial }
            communityTab("Ratings").assertIsSelected()
            tab("Community").assertIsSelected()
            capture("ratings-after-rotation")
        } finally {
            ui.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    @Test fun driverDetailRetainsDriversSelection() {
        tab("Drivers").performClick()
        waitText("Antonelli")
        ui.onNodeWithText("Antonelli").performClick()
        ui.waitUntil(20_000) { ui.onAllNodesWithTag("career-name").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        ui.onNodeWithTag("career-name").assertTextContains("Antonelli", substring = true)
        tab("Drivers").assertIsSelected()
        capture("driver-detail")
        ui.onNodeWithContentDescription("Back").performClick()
        tab("Drivers").assertIsSelected()

    }

}
