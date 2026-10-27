package com.sana.racedash

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuth
import com.sana.racedash.legal.LegalDocuments
import org.junit.Assert.*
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
        fun captureScreen(name: String) {
            if (InstrumentationRegistry.getArguments().getString("visual") != "true") return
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
    private fun tab(label: String) = ui.onNode(hasText(label) and tabRole)
    private fun waitText(text: String) = ui.waitUntil(20_000) { ui.onAllNodesWithText(text, ignoreCase = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
    private fun capture(name: String) {
        ui.waitForIdle()
        captureScreen(name)
    }
    private fun settings() { ui.onNodeWithContentDescription("Settings").performClick(); waitText("Privacy & Legal") }

    @Test fun fiveTabsSettingsBackAndAnonymousCommunity() {
        ui.onAllNodes(tabRole).assertCountEquals(5)
        ui.onNodeWithText("Profile").assertDoesNotExist()
        for (label in listOf("Home", "Races", "Drivers", "Teams", "Community")) {
            tab(label).performClick(); tab(label).assertIsSelected()
            if (label == "Community") ui.waitUntil(20_000) { ui.onAllNodes(hasText(" ratings · ", substring = true)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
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
        ui.onNodeWithText("Create an account").assertExists()
        ui.onNodeWithText("Continue browsing").performScrollTo().performClick()
        ui.onNodeWithText("Delete account").assertDoesNotExist()
    }

    @Test fun allSixLegalRoutesUseBundledDatedTextAndReturnToSettings() {
        settings()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (document in LegalDocuments.documents) {
            ui.onNodeWithText(document.title).performScrollTo().performClick()
            val content = LegalDocuments.content(context, document)
            val heading = content.lineSequence().first().trimStart('#').trim()
            waitText(heading)
            assertTrue(content.isNotBlank())
            if (content.contains("Effective date:")) ui.onAllNodesWithText("Effective date:", substring = true).onFirst().assertTextContains("October 26, 2026", substring = true)
            capture("legal-${document.route}")
            ui.onNodeWithContentDescription("Settings").assertDoesNotExist()
            ui.onNodeWithContentDescription("Back").performClick()
            waitText("Privacy & Legal")
        }
    }

    @Test fun calendarPickerHistoricalClassificationAndRecentShortcut() {
        tab("Races").performClick()
        for (year in listOf(1950, 1998, 2022)) {
            ui.onNodeWithText("Calendar", substring = true).performClick()
            waitText("Choose season")
            capture("picker-$year")
            ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(year.toString()))
            ui.onAllNodesWithText(year.toString()).onLast().performClick()
            waitText("$year Calendar")
            ui.waitUntil(10_000) { ui.onAllNodesWithText("British", substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() || ui.onAllNodesWithText("Bahrain", substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() || ui.onAllNodesWithText("Australian", substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            capture("calendar-$year")
            val first = if (year == 1950) "British" else if (year == 1998) "Australian" else "Bahrain"
            ui.onNodeWithText(first, substring = true).performClick()
            waitText("Podium")
            capture("history-$year")
            ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Classification", ignoreCase = true))
            ui.onNodeWithText("Classification", ignoreCase = true).assertExists()
            ui.onNodeWithContentDescription("Back").performClick()
            waitText("$year Calendar")
        }
        ui.onNodeWithText("2026", useUnmergedTree = true).performClick()
        waitText("2026 Calendar")
    }
    @Test fun everyConstructorOpensItsOwnDetailAndReturnsToTeams() {
        tab("Teams").performClick()
        ui.waitUntil(20_000) { ui.onAllNodesWithText("1   ", substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        for (team in get2026Teams()) {
            val matcher = hasText("   ${team.shortName}", substring = true)
            ui.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
            capture("team-list-${team.id}")
            ui.onNode(matcher).performClick()
            waitText("Season points")
            tab("Teams").assertIsSelected()
            ui.onNodeWithText(ConstructorBrand.resolve(team.id).displayName).assertExists()
            capture("team-hero-${team.id}")
            ui.onNodeWithContentDescription("Back").performClick()
        }
    }


    @Test fun completedCommunityRaceDiscussionAndAnonymousParticipation() {
        tab("Community").performClick()
        val cards = hasText(" ratings · ", substring = true) and hasClickAction()
        ui.waitUntil(20_000) { ui.onAllNodes(cards).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        ui.onAllNodes(cards).onFirst().performClick()
        waitText("Rate this race")
        tab("Community").assertIsSelected()
        capture("community-race")
        ui.onNodeWithText("Rate this race").performScrollTo().performClick()
        waitText("Continue with Google")
        capture("community-auth-required")
        ui.onNodeWithText("Continue browsing").performScrollTo().performClick()
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Discussion · 33 comments"))
        ui.onNodeWithText("Discussion · 33 comments").performClick()
        waitText("Add a comment")
        tab("Community").assertIsSelected()
        capture("discussion-root")
        val expand = hasText("View ", substring = true) and hasClickAction()
        repeat(6) {
            ui.waitUntil(10_000) { ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
            ui.onNode(hasScrollToNodeAction()).performScrollToNode(expand)
            ui.onAllNodes(expand).onFirst().performScrollTo().performClick()
        }
        val deep = hasText("Reply in this thread · level 7")
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(deep)
        ui.onNode(deep).assertExists()
        capture("discussion-deep")
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Load more comments"))
        ui.onNodeWithText("Load more comments").performClick()
        capture("discussion-pagination")
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Collapse thread"))
        ui.onAllNodesWithText("Collapse thread").onFirst().performClick()
        ui.onNodeWithText("Expand comment · 27 replies").assertExists()
        capture("discussion-collapsed")
    }

    @Test fun driverDetailRetainsDriversSelection() {
        tab("Drivers").performClick()
        waitText("Antonelli")
        ui.onNodeWithText("Antonelli").performClick()
        waitText("Season points")
        tab("Drivers").assertIsSelected()
        capture("driver-detail")

    }

}
