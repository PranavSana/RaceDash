package com.sana.racedash

import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.sana.racedash.community.RewindData
import com.sana.racedash.data.ProfileRepository
import com.sana.racedash.data.ProgressionCategory
import com.sana.racedash.data.RaceCatalogRepository
import com.sana.racedash.data.RaceIdentity
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReadyFor2027ReleaseJourneyTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun openRace(race: String) = ActivityScenario.launch<MainActivity>(
        Intent(Intent.ACTION_VIEW, Uri.parse("racedash://race/$race"), context, MainActivity::class.java)
    )

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(25_000) {
            ui.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    @Test fun heldRaceStaysShieldedOnRecreationThenExportsAfterExpiry() {
        FirebaseAuth.getInstance().signOut()
        val settings = SettingsPreferences(context)
        val race = "2026-23-gp"
        try {
            runBlocking { settings.holdResults(race, System.currentTimeMillis() + 300_000) }
            openRace(race).use { scenario ->
                val held = hasText("Results are held on this device.", substring = true)
                waitFor(held)
                scenario.recreate()
                waitFor(held)
                ui.onNodeWithContentDescription("Share race").assertDoesNotExist()
                CommunityNavigationTest.captureScreen("recreated-held-race")

                val store = FirebaseFirestore.getInstance()
                try {
                    runBlocking {
                        withTimeout(10_000) { store.disableNetwork().await() }
                        settings.holdResults(race, System.currentTimeMillis() + 3_000)
                    }
                    ui.waitUntil(15_000) {
                        ui.onAllNodes(hasContentDescription("Share race")).fetchSemanticsNodes(false).isNotEmpty()
                    }
                } finally {
                    runBlocking { withTimeout(10_000) { store.enableNetwork().await() } }
                }
                val share = hasContentDescription("Share race")
                waitFor(share)
                ui.onNodeWithTag("race-detail-content").performScrollToNode(hasText("Schedule"))
                ui.onAllNodes(hasText("Schedule") and hasClickAction()).onFirst().performClick()
                val resultComparison = hasText("Won here two years running") or hasText("A different winner this time")
                ui.onNodeWithTag("race-detail-content").performScrollToNode(resultComparison)
                ui.onNode(resultComparison).assertExists()
                val circuit = hasText("Circuit history") and hasClickAction()
                ui.onNodeWithTag("race-detail-content").performScrollToNode(circuit)
                ui.onAllNodes(circuit).onFirst().assertIsDisplayed().performClick()
                waitFor(hasText("Grands Prix", substring = true))
                CommunityNavigationTest.captureScreen("then-vs-now-circuit-history")
                ui.onNodeWithContentDescription("Back").performClick()
                waitFor(share)
                ui.onNode(share).performClick()
                ui.onNodeWithText("Share result card").performClick()
                export("race_result_23_", "race-result")
            }
        } finally {
            runBlocking { settings.revealResults(race) }
        }
    }

    @Test fun exportsDriverAndConstructorStandingCardsFromTheirRows() {
        FirebaseAuth.getInstance().signOut()
        ActivityScenario.launch(MainActivity::class.java).use {
            val longPressRow = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
            for ((tab, prefix) in listOf("Drivers" to "driver_", "Teams" to "team_")) {
                ui.onAllNodesWithText(tab).onLast().performClick()
                if (tab == "Drivers") ui.onNode(hasScrollToNodeAction()).performScrollToNode(longPressRow)
                waitFor(longPressRow)
                ui.onAllNodes(longPressRow).onFirst().assertIsDisplayed().performSemanticsAction(SemanticsActions.OnLongClick)
                export(prefix, tab.lowercase())
                ui.onNodeWithContentDescription("Close").performClick()
            }
        }
    }

    @Test fun heldFinaleSuppressesAggregateShareActionsAcrossRecreation() {
        FirebaseAuth.getInstance().signOut()
        val settings = SettingsPreferences(context)
        val race = "2026-23-gp"
        try {
            runBlocking { settings.holdResults(race, System.currentTimeMillis() + 300_000) }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                // After the finale Home opens on next season, where a held finale offers no replay links.
                val finished = hasText("View 2026 season")
                waitFor(finished or hasText("Results held", ignoreCase = true))
                if (ui.onAllNodes(finished).fetchSemanticsNodes().isNotEmpty()) {
                    ui.onNodeWithText("Race replay").assertDoesNotExist()
                    ui.onNode(finished).performClick()
                }
                waitFor(hasText("Results held", ignoreCase = true))
                ui.onNodeWithText("Share the season").assertDoesNotExist()
                ui.onAllNodesWithText("Drivers").onLast().performClick()
                waitFor(hasText("Reveal race results to see driver standings."))
                scenario.recreate()
                waitFor(hasText("Reveal race results to see driver standings."))
                val share = hasContentDescription("Share championship card")
                ui.onNode(share).assertDoesNotExist()
                runBlocking { settings.revealResults(race) }
                waitFor(share)
                ui.onNode(share).assertIsDisplayed()
            }
        } finally {
            runBlocking { settings.revealResults(race) }
        }
    }

    @Test fun opensRainfallCollectionFromDiscover() {
        FirebaseAuth.getInstance().signOut()
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onAllNodesWithText("Community").onLast().performClick()
            val wet = hasText("Wet races 2023+")
            val discover = ui.onNodeWithTag("community-discover-list")
            ui.waitUntil(45_000) { runCatching { discover.performScrollToNode(wet) }.isSuccess }
            ui.onNode(wet).performClick()
            waitFor(hasText("Grands Prix with rainfall recorded by OpenF1.", substring = true))
            val archive = ui.onNodeWithTag("community-collection-list")
            archive.assertIsDisplayed()
            archive.performScrollToNode(hasText("Australian Grand Prix", substring = true))
            CommunityNavigationTest.captureScreen("wet-race-collection")
        }
    }

    @Test fun signedOutCommunityRevealClearsTheDeviceHold() {
        FirebaseAuth.getInstance().signOut()
        val settings = SettingsPreferences(context)
        val race = "1998-01-gp"
        val discussion = Intent(Intent.ACTION_VIEW, Uri.parse("racedash://community/$race"), context, MainActivity::class.java)
        try {
            runBlocking { settings.holdResults(race, System.currentTimeMillis() + 300_000) }
            ActivityScenario.launch<MainActivity>(discussion).use {
                val held = hasText("Results are held on this device.", substring = true)
                waitFor(held)
                ui.onNodeWithText("Reveal ratings & discussion").performClick()
                waitFor(hasText("1 rating · 1 written review · 47 comments"))
                ui.onNode(held).assertDoesNotExist()
                assertNull(runBlocking { settings.settings.first().heldRace() })
            }
        } finally {
            runBlocking { settings.revealResults(race) }
        }
    }

    private fun export(prefix: String, label: String) {
        waitFor(hasText("Share"))
        CommunityNavigationTest.captureScreen("$label-preview")
        val exports = File(context.cacheDir, "shared_images")
        val previous = exports.listFiles().orEmpty().map { it.name }.toSet()
        val chooser = instrumentation.addMonitor(IntentFilter(Intent.ACTION_CHOOSER), null, true)
        try {
            ui.onNodeWithText("Share").performClick()
            var png: File? = null
            ui.waitUntil(15_000) {
                png = exports.listFiles()?.firstOrNull {
                    it.name.startsWith(prefix) && it.name !in previous && it.length() > 0
                }
                png != null && chooser.hits > 0
            }
            val file = checkNotNull(png)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            assertEquals(1080, bounds.outWidth)
            assertEquals(1350, bounds.outHeight)
            val folder = File(context.getExternalFilesDir(null), "verification").apply { mkdirs() }
            file.copyTo(File(folder, "ready-2027-$label-export.png"), overwrite = true)
        } finally {
            instrumentation.removeMonitor(chooser)
        }
    }

    @Test fun historicalVenueCardsShowMonzaAndSilverstoneOutlines() {
        for ((id, venue) in listOf("2010-14-gp" to "Monza", "2015-09-gp" to "Silverstone")) {
            val outline = hasContentDescription("$venue circuit layout")
            val year = id.substringBefore('-')
            val season = Intent(Intent.ACTION_VIEW, Uri.parse("racedash://season/$year"), context, MainActivity::class.java)
            ActivityScenario.launch<MainActivity>(season).use {
                waitFor(hasText("$year Season", ignoreCase = true))
                val list = ui.onNodeWithTag("season-content")
                val row = hasTestTag("calendar-race-$id")
                ui.waitUntil(20_000) { runCatching { list.performScrollToNode(row) }.isSuccess }
                CommunityNavigationTest.captureScreen("$id-calendar")
                ui.onNode(row).performClick()
                waitFor(outline)
                ui.onNode(outline).assertIsDisplayed()
                CommunityNavigationTest.captureScreen("$id-venue-from-calendar")
            }
            val settings = SettingsPreferences(context)
            try {
                runBlocking { settings.holdResults(id, System.currentTimeMillis() + 300_000) }
                openRace(id).use {
                    waitFor(hasText("Reveal race results"))
                    ui.onNodeWithTag("community-feature-ticket").assertIsDisplayed()
                    CommunityNavigationTest.captureScreen("$id-ticket")
                }
            } finally {
                runBlocking { settings.revealResults(id) }
            }
        }
    }

    @Test fun modernRewindUsesOfficialDriverAndTeamSnapshotsThroughRoundOne() = runBlocking {
        val catalog = RaceCatalogRepository(context)
        val resolver = ProfileRepository(context, catalog).identityResolver()
        val (drivers, constructors) = withTimeout(45_000) {
            catalog.rewind(2025, 1, ProgressionCategory.DRIVERS, resolver) to
                catalog.rewind(2025, 1, ProgressionCategory.CONSTRUCTORS, resolver)
        }
        for (progression in listOf(drivers, constructors)) {
            assertEquals(listOf(1), progression.rounds.map { it.round })
            assertTrue(progression.series.isNotEmpty())
            assertTrue(progression.series.flatMap { it.points }.all { it.round == 1 })
            assertFalse(progression.completed)
        }
        val standings = RewindData(drivers, constructors).snapshot(1)
        assertEquals(1, standings.snapshotRound)
        assertTrue(standings.drivers.isNotEmpty())
        assertTrue(standings.constructors.isNotEmpty())
    }

    @Test fun reschedulingCancelsThePreviousTimeAndSeasonWork() = runBlocking {
        val work = WorkManager.getInstance(context)
        val first = Instant.now().plusSeconds(86_400)
        fun reminder(year: Int, start: Instant): NotificationReminderPlan {
            val race = RaceIdentity(year, 1)
            return NotificationReminderPlan("${race.id}-Race", "Demo race", "Race", start, start.minusSeconds(3600), race)
        }
        suspend fun enqueued(): WorkInfo = withTimeout(10_000) {
            work.getWorkInfosByTagFlow("racedash_session").first().single { it.state == WorkInfo.State.ENQUEUED }
        }
        try {
            NotificationScheduler.schedule(context, listOf(reminder(2026, first)))
            val original = enqueued()
            NotificationScheduler.schedule(context, listOf(reminder(2026, first.plusSeconds(7200))))
            val revised = enqueued()
            assertNotEquals(original.id, revised.id)
            assertTrue(work.getWorkInfoByIdFlow(original.id).first()?.state.let {
                it == null || it == WorkInfo.State.CANCELLED
            })
            assertTrue(revised.nextScheduleTimeMillis > original.nextScheduleTimeMillis + 7_100_000)
            NotificationScheduler.schedule(context, listOf(reminder(2027, first.plusSeconds(86_400))))
            val current = enqueued()
            assertNotEquals(revised.id, current.id)
            assertEquals(WorkInfo.State.CANCELLED, work.getWorkInfoByIdFlow(revised.id).first()?.state)
            assertTrue(current.nextScheduleTimeMillis > revised.nextScheduleTimeMillis)
        } finally {
            NotificationScheduler.schedule(context, emptyList())
        }
    }
}
