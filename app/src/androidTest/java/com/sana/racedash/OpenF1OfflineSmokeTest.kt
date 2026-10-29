package com.sana.racedash

import android.net.ConnectivityManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** Opt-in real service/device flow; invoke each phase in a separate process using the demo Firebase runner. */
class OpenF1OfflineSmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun selectedSeasonSurvivesProcessDeathOffline() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("openf1Smoke") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val offline = args.getString("offline") == "true"
        val connections = context.getSystemService(ConnectivityManager::class.java)
        if (offline) assertNull("Smoke must run without any network", connections.activeNetwork)
        else {
            // Expose transport/parser failures directly instead of timing out behind the screen's friendly error.
            assertEquals(24, withTimeout(90_000) { RaceCatalogRepository(context).season(2025) }.races.size)
        }
        val role = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        ui.onNode(hasText("Races") and role).performClick()
        ui.waitUntil(20_000) { ui.onAllNodesWithText("2025").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("2025").performClick()
        ui.waitUntil(if (offline) 20_000 else 150_000) { ui.onAllNodesWithTag("driver-champion").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("driver-champion").assertIsDisplayed()
        ui.onNodeWithTag("constructor-champion").assertIsDisplayed()
        ui.onNodeWithTag("season-content").performScrollToNode(hasText("RACE CALENDAR"))
        ui.onNodeWithText("24 / 24 rounds complete").assertIsDisplayed()
        val directory = File(context.filesDir, "openf1/v1")
        fun hashes() = JSONObject().also { result -> directory.listFiles().orEmpty().filter { it.extension == "json" }.forEach { file ->
            val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }
            result.put(file.name, hash)
        } }
        val proof = File(context.filesDir, "openf1-smoke-proof.json")
        if (!offline) {
            assertTrue("Real calendar/standings responses must persist", directory.listFiles().orEmpty().count { it.extension == "json" } >= 5)
            proof.writeText(hashes().toString())
        } else {
            val before = JSONObject(proof.readText())
            val now = hashes()
            assertEquals(before.keys().asSequence().toSet(), now.keys().asSequence().toSet())
            before.keys().forEach { assertEquals("Offline browse changed payload", before.getString(it), now.getString(it)) }
            val repository = RaceCatalogRepository(context)
            val season = withTimeout(10_000) { repository.season(2025) }
            assertEquals(24, season.races.size)
            try {
                withTimeout(25_000) { repository.historical.sessions(requireNotNull(season.races.first().meetingKey)) }
                fail("Unvisited endpoint must not pretend to be cached")
            } catch (_: java.io.IOException) { }
        }
        CommunityNavigationTest.captureScreen(if (offline) "openf1-offline-after-process-death" else "openf1-online-first-load")
    }
}
