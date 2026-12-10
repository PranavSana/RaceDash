package com.sana.racedash.community

import android.security.NetworkSecurityPolicy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.sana.racedash.CommunityNavigationTest
import com.sana.racedash.Favorites
import com.sana.racedash.MainActivity
import com.sana.racedash.SettingsPreferences
import com.sana.racedash.ThemeMode
import com.sana.racedash.data.FanCommunityRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class FanProfileJourneyTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val round = "2022-08-gp"
    private val excerpt = "I came back for a second look at the ebb and flow of the 2022 Azerbaijan Grand Prix."
    private val privacy = "Share viewing statistics"
    private val owner = "TracksideFan"
    private val viewer = "ApexReader"
    private val list = "community-tracking-list"
    private val discover = "community-discover-list"
    private val testViewingIds = listOf("FanProfileFixture001", "FanProfileFixture002")

    @Before fun requireDemoTransport() {
        assumeTrue(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("10.0.2.2"))
        assertEquals("demo-racedash-community", FirebaseApp.getInstance().options.projectId)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        InstrumentationRegistry.getArguments().getString("theme")?.let {
            request { SettingsPreferences(instrumentation.targetContext).setThemeMode(ThemeMode.fromStored(it)) }
        }
        auth.signOut()
    }

    @After fun clearSession() { auth.signOut() }

    @Test fun publishPreviewAndRevokeProfileWithSpoilersAndBlocks() {
        val uid = login(owner)
        val repo = FanCommunityRepository()
        request {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            SettingsPreferences(ctx).setFavorites(Favorites())
            repo.save(Favorites(), emptyList(), false, repo.profile(uid, includeReviews = false).profile!!.revision)
            FirebaseFunctions.getInstance(COMMUNITY_REGION).getHttpsCallable("writeRaceCommunity").call(mapOf(
                "action" to "saveRating", "raceId" to round, "ratingHalfSteps" to 9, "reviewText" to excerpt
            )).await()
            for (id in testViewingIds) {
                val ref = db.document("communityAccounts/$uid/viewings/$id")
                if (!ref.get().await().exists()) ref.set(mapOf("raceId" to round, "watchedOn" to "2022-06-13",
                    "mode" to "replay", "note" to "Private profile fixture",
                    "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp())).await()
            }
        }
        select("Community")
        select("You")
        waitText("@$owner")
        scroll(list, "Device favourites")
        ui.onNodeWithText("Device favourites").performClick()
        scroll("favourites-picker-list", "Lewis Hamilton")
        ui.onNodeWithText("Lewis Hamilton").performClick()
        ui.onNodeWithText("Next").performClick()
        scroll("favourites-picker-list", "Charles Leclerc")
        ui.onNodeWithText("Charles Leclerc").performClick()
        ui.onNodeWithText("Next").performClick()
        scroll("favourites-picker-list", "Ferrari")
        ui.onNodeWithText("Ferrari").performClick()
        capture("device-favourites-picker")
        ui.onNodeWithText("Done").performClick()
        scroll(list, "Edit profile")
        ui.onNodeWithText("Edit profile").performClick()
        waitText("Public profile")
        scroll(list, "Use device favourites")
        ui.onNodeWithText("Use device favourites").performClick()
        scroll(list, "Add a Grand Prix")
        ui.onNodeWithText("Add a Grand Prix").performClick()
        waitText("Season")
        ui.onNodeWithText("Season").performTextReplacement("2022")
        scroll("fan-race-picker", "Azerbaijan Grand Prix")
        ui.onAllNodesWithText("Azerbaijan Grand Prix").onLast().performClick()
        scroll(list, privacy)
        ui.onNodeWithText(privacy).assertIsOff()
        ui.onNodeWithText(privacy).assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithText(privacy).assertIsOn()
        scroll(list, "Save profile")
        capture("privacy-editor")
        ui.onNodeWithText("Save profile").performClick()
        waitText("Lewis Hamilton")
        capture("owner-profile")
        val saved = request { repo.profile(uid).profile!! }
        assertEquals(Favorites("HAM", "LEC", "ferrari"), saved.favorites)
        assertEquals(listOf(round), saved.races.map { it.id })
        assertEquals(2, saved.stats?.viewings)
        assertEquals(1, saved.stats?.races)

        val otherUid = login(viewer)
        val queue = db.document("communityAccounts/$otherUid/watchLater/$round")
        request {
            safety("unblock", uid)
            queue.set(mapOf("addedAt" to FieldValue.serverTimestamp())).await()
        }
        select("Discover")
        scroll(discover, "Recent reviews")
        ui.onNodeWithText("Recent reviews").performClick()
        scroll(discover, "Spoiler shield on")
        ui.onNodeWithText(excerpt).assertDoesNotExist()
        capture("shielded-recent")
        request { queue.delete().await() }
        scroll(discover, excerpt)
        capture("recent-reviews")
        ui.onAllNodesWithText("@$owner").onFirst().performClick()
        waitText("Fan profile")
        waitText("Lewis Hamilton")
        ui.waitUntil(20_000) {
            ui.onAllNodesWithText("Follow").fetchSemanticsNodes(false).isNotEmpty() ||
                ui.onAllNodesWithText("Unfollow").fetchSemanticsNodes(false).isNotEmpty()
        }
        capture("visitor-profile")
        scroll(list, "Viewing statistics")
        ui.onNodeWithText("Grand Prix watched").assertExists()
        capture("public-statistics")
        scroll(list, excerpt)
        ui.onNodeWithText("Private profile fixture").assertDoesNotExist()
        scroll(list, "Read review")
        ui.onAllNodesWithText("Read review").onFirst().assertIsDisplayed().performClick()
        waitText("Discussion")
        waitText(excerpt)
        ui.onNodeWithContentDescription("Back").performClick()
        waitText("Fan profile")
        scroll(list, "@$owner")
        ui.onNodeWithContentDescription("Fan profile safety actions").performClick()
        ui.onNodeWithText("Report review").assertDoesNotExist()
        ui.onNodeWithText("Report user").assertExists()
        ui.onNodeWithText("Block user").performClick()
        ui.onNodeWithText("Block user").performClick()
        waitText("Profile unavailable")
        ui.onNodeWithContentDescription("Back").performClick()
        assertNull(request { repo.profile(uid).profile })
        request { safety("unblock", uid) }

        login(owner)
        select("You")
        waitText("@$owner")
        ui.onNodeWithText("Edit profile").performClick()
        waitText("Public profile")
        scroll(list, privacy)
        ui.onNodeWithText(privacy).assertIsOn().performClick()
        scroll(list, "Save profile")
        ui.onNodeWithText("Save profile").performClick()
        waitText("@$owner")
        assertNull(request { repo.profile(uid).profile?.stats })
        request {
            for (id in testViewingIds) db.document("communityAccounts/$uid/viewings/$id").delete().await()
        }
    }

    private fun login(name: String): String = request {
        auth.signOut()
        auth.signInWithEmailAndPassword("$name@example.test", "test-password").await().user!!.uid
    }

    private suspend fun safety(action: String, uid: String) {
        FirebaseFunctions.getInstance(COMMUNITY_REGION).getHttpsCallable("communitySafety")
            .call(mapOf("action" to action, "targetUid" to uid)).await()
    }

    private fun capture(name: String) = CommunityNavigationTest.captureScreen(name)
    private fun waitText(label: String) = ui.waitUntil(20_000) {
        ui.onAllNodesWithText(label).fetchSemanticsNodes(false).isNotEmpty()
    }
    private fun scroll(tag: String, label: String) {
        ui.waitUntil(20_000) {
            runCatching { ui.onNodeWithTag(tag).performScrollToNode(hasText(label)); true }.getOrDefault(false)
        }
    }
    private fun select(label: String) = ui.onAllNodes(hasText(label) and tab).onLast().performClick()
    private fun <T> request(block: suspend () -> T): T = runBlocking { withTimeout(20_000) { block() } }
}
