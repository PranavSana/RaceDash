package com.sana.racedash.community

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.security.NetworkSecurityPolicy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.sana.racedash.CommunityNavigationTest
import com.sana.racedash.MainActivity
import com.sana.racedash.SettingsPreferences
import com.sana.racedash.ThemeMode
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.sana.racedash.data.trackingReadError
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CommunityTrackingJourneyTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val auth = FirebaseAuth.getInstance()
    private val store = FirebaseFirestore.getInstance()
    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val raceId = "1998-01-gp"
    private val otherRace = "2022-02-gp"

    @Before fun configuredEmulator() {
        assumeTrue("Run with -PcommunityEmulatorAuth=true", NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("10.0.2.2"))
        assertFalse(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("example.com"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        InstrumentationRegistry.getArguments().getString("theme")?.let { value ->
            runBlocking { SettingsPreferences(instrumentation.targetContext).setThemeMode(ThemeMode.fromStored(value)) }
        }
        auth.signOut()
    }

    @After fun cleanup() {
        if (!NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("10.0.2.2")) return
        val editor = ui.onNodeWithContentDescription("Close viewing editor")
        if (runCatching { editor.assertExists() }.isSuccess) editor.performScrollTo().performClick()
        runBlocking { withTimeout(15_000) { store.enableNetwork().await() } }
        auth.signOut()
    }

    private fun text(label: String) = ui.onNodeWithText(label)
    private fun waitFor(label: String) = ui.waitUntil(20_000) {
        ui.onAllNodesWithText(label).fetchSemanticsNodes(false).isNotEmpty()
    }
    private fun clickWhenEnabled(label: String) {
        ui.waitUntil(20_000) { runCatching { text(label).assertIsEnabled() }.isSuccess }
        text(label).performClick()
    }
    private fun select(label: String) = ui.onAllNodes(hasText(label) and tab).onLast().performClick()
    private fun back() = ui.onNodeWithContentDescription("Back").performClick()
    private fun open(kind: String, id: String) {
        ui.activityRule.scenario.onActivity {
            val link = Intent(Intent.ACTION_VIEW, Uri.parse("racedash://$kind/$id")).setPackage(it.packageName)
            val launchIntent = it.intent
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, link)
            // ActivityScenario matches lifecycle callbacks against the launch intent.
            it.intent = launchIntent
        }
    }
    private fun scrollTo(label: String) = ui.onNodeWithTag("community-tracking-list").performScrollToNode(hasText(label))
    private fun capture(name: String) {
        val options = InstrumentationRegistry.getArguments()
        CommunityNavigationTest.captureScreen(name, options.getString("visual") == "true" || options.getString("trackingVisual") == "true")
    }

    @Test fun diaryDistinguishesDeniedAccessFromConnectivityAndExpiredSessions() {
        assertTrue(trackingReadError(Code.PERMISSION_DENIED).contains("denied"))
        assertTrue(trackingReadError(Code.UNAUTHENTICATED).contains("Sign in"))
        assertTrue(trackingReadError(Code.UNAVAILABLE).contains("connection"))
    }

    @Test fun emptyOfflineDiaryOffersRetryAndRecoversOnReconnect() {
        runBlocking {
            withTimeout(15_000) {
                store.disableNetwork().await()
                auth.createUserWithEmailAndPassword("diary-offline-${System.nanoTime()}@example.test",
                    "demo-test-password").await()
            }
        }
        select("Community")
        select("Diary")
        waitFor("Waiting for Diary and Watch later. Check your connection or try again.")
        text("No viewings yet").assertDoesNotExist()
        capture("diary-waiting")
        text("Try again").performClick()
        runBlocking { withTimeout(15_000) { store.enableNetwork().await() } }
        waitFor("No viewings yet")
        capture("diary-recovered")
    }

    @Test fun rewindStopsAtTheLastWatchedRoundAndRespectsAnEarlierHold() {
        val settings = SettingsPreferences(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking {
            withTimeout(15_000) {
                auth.createUserWithEmailAndPassword("rewind-${System.nanoTime()}@example.test", "demo-test-password").await()
            }
        }
        open("community", "2022-02-gp")
        clickWhenEnabled("Watched")
        select("Community")
        select("Diary")
        select("Seasons")
        scrollTo("2022")
        text("2022").performClick()
        waitFor("1 of 22 Grands Prix watched")
        ui.onNodeWithContentDescription("Rewind mode").performClick()
        waitFor("THROUGH ROUND 2")
        capture("rewind-through-round-2")
        try {
            runBlocking { settings.holdResults("2022-01-gp", System.currentTimeMillis() + 300_000) }
            waitFor("Ready to rewind")
            ui.onNodeWithText("Through round 2", ignoreCase = true).assertDoesNotExist()
        } finally {
            runBlocking { settings.revealResults("2022-01-gp") }
        }
        waitFor("THROUGH ROUND 2")
    }

    @Test fun authenticatedQueueShieldRepeatDiaryStatsAndOfflineCommit() {
        // New Auth account, no public username and no acceptance required.
        val uid = runBlocking {
            withTimeout(15_000) {
                auth.createUserWithEmailAndPassword("phase2-${System.nanoTime()}@example.test", "demo-test-password").await().user!!.uid
            }
        }
        open("community", raceId)
        clickWhenEnabled("Watch later")
        waitFor("Reveal ratings & discussion")
        text("Community rating").assertDoesNotExist()
        text("Discussion").assertDoesNotExist()
        capture("shielded-community")
        text("Reveal ratings & discussion").performClick()
        waitFor("Discussion")

        // Results have their own explicit reveal even after revealing the discussion.
        open("race", raceId)
        waitFor("Reveal race results")
        ui.onNodeWithTag("archive-results-list").assertDoesNotExist()
        capture("shielded-results")
        back()

        open("community", otherRace)
        clickWhenEnabled("Watch later")
        waitFor("Reveal ratings & discussion")
        select("Community")
        select("Diary")
        select("Watch later")
        waitFor("Spoiler shield on")
        capture("watch-later")
        scrollTo("Saudi Arabian Grand Prix")
        text("Saudi Arabian Grand Prix").performClick()
        clickWhenEnabled("Log")
        waitFor("Log viewing")
        text("Replay").performClick()
        text("Ratings are public. Your viewing stays private.").assertExists()
        capture("log-viewing")
        val date = ui.onNodeWithTag("viewing-date")
        date.performClick().performTextClearance()
        date.performTextInput("2020-01-01")
        date.assertTextContains("2020-01-01")
        text("Save viewing").assertIsNotEnabled()
        date.performTextClearance()
        date.performTextInput("2024-03-02")
        date.assertTextContains("2024-03-02")
        text("Save viewing").assertIsEnabled()
        val note = ui.onNodeWithTag("viewing-note")
        note.performScrollTo().performClick().performTextInput("The closing laps made this worth revisiting.")
        note.assertTextContains("The closing laps made this worth revisiting.")
        runBlocking { withTimeout(15_000) { store.disableNetwork().await() } }
        text("Save viewing").performScrollTo().performClick()
        waitFor("Rate")
        // The diary receives the local mutation before the server can acknowledge it.
        select("Community")
        select("Diary")
        select("Diary")
        waitFor("Changes waiting to sync")
        waitFor("The closing laps made this worth revisiting.")
        capture("offline-diary")
        runBlocking {
            withTimeout(20_000) {
                store.enableNetwork().await()
                store.waitForPendingWrites().await()
                val saved = store.collection("communityAccounts").document(uid).collection("viewings").get(Source.SERVER).await()
                assertEquals(1, saved.size())
                assertEquals("2024-03-02", saved.documents.single().getString("watchedOn"))
            }
        }
        text("Saudi Arabian Grand Prix").performClick()
        clickWhenEnabled("Log")
        text("Live").performClick()
        text("Save viewing").assertIsNotEnabled()
        val liveDate = ui.onNodeWithTag("viewing-date")
        liveDate.performClick().performTextClearance()
        liveDate.performTextInput("2022-03-26")
        text("Save viewing").assertIsEnabled()
        text("Save viewing").performScrollTo().performClick()
        select("Community")
        select("Diary")
        select("Diary")
        waitFor("2 viewings · 1 Grand Prix")
        runBlocking {
            withTimeout(15_000) {
                store.waitForPendingWrites().await()
                val records = store.collection("communityAccounts").document(uid).collection("viewings").get(Source.SERVER).await()
                assertEquals("", records.documents.single { it.getString("mode") == "live" }.getString("note"))
            }
        }
        val snackbarDismiss = ui.onNodeWithContentDescription("Dismiss")
        if (runCatching { snackbarDismiss.assertExists() }.isSuccess) snackbarDismiss.performClick()
        ui.waitForIdle()
        capture("viewing-diary")
        select("You")
        scrollTo("Private viewing statistics")
        clickWhenEnabled("Private viewing statistics")
        waitFor("2 viewings across 1 Grand Prix")
        capture("personal-stats")
        back()
        select("Diary")
        select("Seasons")
        scrollTo("2022")
        text("2022").performClick()
        waitFor("1 of 22 Grands Prix watched")
        capture("season-checklist")
        back()
        select("Discover")
        waitFor("Continue watching")
        capture("personalized-discover")

        auth.signOut()
        waitFor("Sign in")
        text("2 viewings · 1 Grand Prix").assertDoesNotExist()
    }

    @Test fun quickWatchedUpdatesCollectionAndQueueRemovalCanBeUndone() {
        runBlocking {
            SettingsPreferences(InstrumentationRegistry.getInstrumentation().targetContext).setThemeMode(ThemeMode.LIGHT)
            withTimeout(15_000) {
                auth.createUserWithEmailAndPassword("phase2-quick-${System.nanoTime()}@example.test", "demo-test-password").await()
            }
        }
        open("community", "1950-01-gp")
        clickWhenEnabled("Watch later")
        waitFor("Reveal ratings & discussion")
        clickWhenEnabled("Watched")
        waitFor("Viewing added. Remove from Watch later?")
        text("Remove").performClick()
        waitFor("Removed from Watch later")
        text("Undo").performClick()
        ui.waitUntil(10_000) {
            runCatching { text("Watch later").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "On")) }.isSuccess
        }
        text("Reveal ratings & discussion").assertDoesNotExist()
        select("Community")
        select("Discover")
        val discover = ui.onNodeWithTag("community-discover-list")
        discover.performScrollToNode(hasText("Classic races"))
        text("Classic races").performClick()
        waitFor("1 of 10 Grands Prix watched")
        capture("collection-progress")
    }

    @Test fun currentRaceCanBeQueuedFromResultsAndRequiresExplicitReveal() {
        runBlocking {
            withTimeout(15_000) {
                auth.createUserWithEmailAndPassword("phase2-current-${System.nanoTime()}@example.test", "demo-test-password").await()
            }
        }
        open("race", "2026-01-gp")
        ui.waitUntil(20_000) {
            runCatching {
                ui.onNodeWithTag("race-detail-content").performScrollToNode(hasTestTag("race-tracking-actions"))
                text("Watch later").assertIsEnabled()
            }.isSuccess
        }
        text("Watch later").performClick()
        waitFor("Reveal race results")
        ui.onNodeWithTag("race-detail-content").assertDoesNotExist()
        text("Reveal race results").performClick()
        ui.onNodeWithTag("race-detail-content").assertExists()
    }

    @Test fun signedInWithoutTrackingCacheCanOpenOfflineArchiveResults() {
        val uid = runBlocking {
            withTimeout(15_000) {
                store.disableNetwork().await()
                auth.createUserWithEmailAndPassword("phase-final-offline-${System.nanoTime()}@example.test",
                    "demo-test-password").await().user!!.uid
            }
        }
        ui.waitForIdle()
        open("race", raceId)
        ui.waitUntil(20_000) {
            ui.onAllNodesWithTag("archive-results-list").fetchSemanticsNodes(false).isNotEmpty()
        }
        ui.onNodeWithTag("archive-results-list").performScrollToNode(hasText("Mika Häkkinen"))
        val winnerRows = ui.onAllNodesWithText("Mika Häkkinen")
        assertTrue(winnerRows.fetchSemanticsNodes().indices.any { winnerRows[it].isDisplayed() })
        capture("offline-archive-results")
        assertEquals(uid, auth.currentUser?.uid)
        text("Reveal race results").assertDoesNotExist()
        text("Checking spoiler protection").assertDoesNotExist()
    }

    @Test fun rejectedOfflineEditReopensWithThePrivateDraftAndReason() {
        val email = "phase-final-draft-${System.nanoTime()}@example.test"
        val password = "demo-test-password"
        val uid = runBlocking {
            withTimeout(15_000) { auth.createUserWithEmailAndPassword(email, password).await().user!!.uid }
        }
        val account = store.collection("communityAccounts").document(uid)
        open("community", raceId)
        clickWhenEnabled("Log")
        runBlocking { withTimeout(15_000) { assertFalse(account.get(Source.SERVER).await().exists()) } }
        text("Save viewing").performScrollTo().performClick()
        val entryId = runBlocking {
            withTimeout(20_000) {
                store.waitForPendingWrites().await()
                var docs = account.collection("viewings").get(Source.SERVER).await()
                while (docs.isEmpty) {
                    kotlinx.coroutines.delay(200)
                    docs = account.collection("viewings").get(Source.SERVER).await()
                }
                docs.documents.single().id
            }
        }
        select("Community")
        select("Diary")
        ui.waitUntil(20_000) {
            runCatching {
                ui.onNodeWithContentDescription("Viewing options for Australian Grand Prix").assertExists()
            }.isSuccess
        }
        ui.onNodeWithContentDescription("Viewing options for Australian Grand Prix").performClick()
        clickWhenEnabled("Edit viewing")
        val note = "Keep this private draft after the other device removes its viewing."
        ui.onNodeWithTag("viewing-note").performScrollTo().performClick().performTextInput(note)
        val otherClient = FirebaseApp.initializeApp(
            InstrumentationRegistry.getInstrumentation().targetContext, FirebaseApp.getInstance().options, "tracking-draft-peer"
        )
        try {
            runBlocking {
                withTimeout(20_000) {
                    store.disableNetwork().await()
                    FirebaseAuth.getInstance(otherClient).apply { useEmulator("10.0.2.2", 9099) }
                        .signInWithEmailAndPassword(email, password).await()
                    FirebaseFirestore.getInstance(otherClient).apply { useEmulator("10.0.2.2", 8080) }
                        .collection("communityAccounts").document(uid).collection("viewings").document(entryId).delete().await()
                }
            }
            text("Save changes").performScrollTo().performClick()
            waitFor("Changes waiting to sync")
            runBlocking { withTimeout(15_000) { store.enableNetwork().await() } }
            waitFor("This viewing was removed before your edit synced.")
            ui.onNodeWithTag("viewing-note").assertTextContains(note)
            text("Save viewing").performScrollTo().performClick()
            runBlocking {
                withTimeout(15_000) {
                    store.waitForPendingWrites().await()
                    val records = account.collection("viewings").get(Source.SERVER).await().documents
                    assertEquals(note, records.single().getString("note"))
                    assertFalse(records.single().id == entryId)
                }
            }
        } finally {
            otherClient.delete()
        }
    }

    @Test fun compactSheetActionsAndDiarySegmentSurviveRotation() {
        runBlocking {
            withTimeout(15_000) {
                auth.createUserWithEmailAndPassword("phase2-layout-${System.nanoTime()}@example.test", "demo-test-password").await()
            }
        }
        open("community", raceId)
        clickWhenEnabled("Log")
        waitFor("Log viewing")
        text("Date watched").assertExists()
        text("Replay").performScrollTo().assertHeightIsAtLeast(48.dp)
        text("Replay").performClick()
        text("Save viewing").performScrollTo().assertIsDisplayed()
        capture("compact-log")
        text("Save viewing").performClick()
        select("Community")
        select("Diary")
        select("Watch later")
        waitFor("Your queue is empty")
        val before = ui.activity.resources.configuration.orientation
        val target = if (before == Configuration.ORIENTATION_PORTRAIT)
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        try {
            ui.activityRule.scenario.onActivity { it.requestedOrientation = target }
            ui.waitUntil(15_000) { ui.activity.resources.configuration.orientation != before }
            ui.onNode(hasText("Watch later") and tab).assertIsSelected()
            // At large text sizes the lazy empty-state row begins below the compact landscape viewport.
            ui.waitUntil(15_000) {
                runCatching { scrollTo("Your queue is empty"); text("Your queue is empty").assertIsDisplayed() }.isSuccess
            }
        } finally {
            ui.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }
}
