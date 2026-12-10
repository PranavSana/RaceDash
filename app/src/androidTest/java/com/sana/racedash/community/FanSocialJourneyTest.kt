package com.sana.racedash.community

import android.content.Intent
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
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.sana.racedash.CommunityNavigationTest
import com.sana.racedash.MainActivity
import com.sana.racedash.SettingsPreferences
import com.sana.racedash.ThemeMode
import com.sana.racedash.data.FanSocialRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class FanSocialJourneyTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val auth = FirebaseAuth.getInstance()
    private val store = FirebaseFirestore.getInstance()
    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val trackingList = "community-tracking-list"
    private val discover = "community-discover-list"
    private val owner = "TracksideFan"
    private val visitor = "ApexReader"
    private val listTitle = "Grands Prix worth revisiting"
    private val description = "Two street and road circuits from the 2022 season."
    private val seasons = listOf("2022-08-gp", "2022-19-gp")

    @Before fun requireDemo() {
        assumeTrue(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("10.0.2.2"))
        assertEquals("demo-racedash-community", FirebaseApp.getInstance().options.projectId)
        val registry = InstrumentationRegistry.getInstrumentation()
        val theme = InstrumentationRegistry.getArguments().getString("theme")
        if (theme != null) request { SettingsPreferences(registry.targetContext).setThemeMode(ThemeMode.fromStored(theme)) }
        auth.signOut()
    }

    @After fun signOut() { auth.signOut() }

    @Test fun draftPublicationSpoilersLikesFollowingAndWithdrawal() {
        val uid = login(owner)
        val repo = FanSocialRepository()
        request { repo.lists(uid).lists.filter { it.title == listTitle }.forEach { repo.remove(it.id) } }
        select("Community")
        select("You")
        scroll(trackingList, "Your race lists")
        click("Your race lists")
        waitText("Create a list")
        click("Create a list")
        waitText("List title")
        ui.onNodeWithText("List title").performTextInput(listTitle)
        ui.onNodeWithText("Description (optional)").performTextInput(description)
        addRace("Azerbaijan Grand Prix")
        addRace("United States Grand Prix")
        scroll(trackingList, "2 of 50 selected")
        val reorder = ui.onNodeWithContentDescription("Move United States Grand Prix up")
        ui.onNodeWithTag(trackingList).performScrollToNode(hasContentDescription("Move United States Grand Prix up"))
        reorder.assertHeightIsAtLeast(48.dp).performClick()
        scroll(trackingList, "Publish this list")
        ui.onNodeWithText("Publish this list").assertIsOff()
        scroll(trackingList, "Save list")
        capture("private-list-editor")
        click("Save list")
        waitText("Your lists")
        scroll(trackingList, listTitle)
        click(listTitle)
        waitText("Private list")
        ui.onNodeWithContentDescription("Share race list").assertDoesNotExist()
        val draft = request { repo.lists(uid).lists.single { it.title == listTitle } }
        assertFalse(draft.published)
        assertEquals(seasons.reversed(), draft.raceIds)
        capture("private-list")

        click("Edit list")
        scroll(trackingList, "Publish this list")
        click("Publish this list")
        scroll(trackingList, "Publish list")
        click("Publish list")
        waitText("Publish this race list?")
        click("Publish")
        waitText("Public list")
        ui.onNodeWithContentDescription("Share race list").assertExists()

        val visitorUid = login(visitor)
        val queued = store.document("communityAccounts/$visitorUid/watchLater/${seasons.last()}")
        request {
            repo.follow(uid, false)
            queued.set(mapOf("addedAt" to FieldValue.serverTimestamp())).await()
        }
        waitText("Spoiler shield on · List title and description are hidden.")
        ui.onNodeWithText(description).assertDoesNotExist()
        ui.onNodeWithText("Like list").assertDoesNotExist()
        ui.onNodeWithText("0 of 2 Grands Prix watched").assertDoesNotExist()
        ui.onNodeWithContentDescription("Share race list").assertDoesNotExist()
        capture("shielded-list")
        request { queued.delete().await() }
        waitText(listTitle)
        click("Like list")
        waitText("Unlike list")
        capture("public-list")
        ui.onNodeWithContentDescription("Race list safety actions").performClick()
        click("Report list")
        waitText("Report list")
        ui.onNodeWithText("Submit report").assertExists()
        click("Cancel")
        click("@$owner")
        waitText("Fan profile")
        scroll(trackingList, "Follow")
        click("Follow")
        waitText("Unfollow")
        select("Community")
        select("Discover")
        scroll(discover, "Following")
        click("Following")
        waitText("Latest activity")
        scroll(trackingList, listTitle)
        capture("following-activity")

        request { queued.set(mapOf("addedAt" to FieldValue.serverTimestamp())).await() }
        scroll(trackingList, "Spoiler shield on")
        ui.onNodeWithText(listTitle).assertDoesNotExist()
        request { queued.delete().await() }
        scroll(trackingList, "Fans you follow")
        click("Fans you follow")
        scroll(trackingList, "@$owner")
        ui.onAllNodesWithText("@$owner").onFirst().performClick()
        waitText("Fan profile")
        scroll(trackingList, "Mute activity")
        click("Mute activity")
        waitText("Unmute activity")
        back()
        waitText("No recent activity")
        assertTrue(request { repo.activity().following.single().muted })

        login(owner)
        openList(draft.id)
        waitText("Public list")
        ui.onNodeWithText("1 like").assertExists()
        click("Edit list")
        scroll(trackingList, "Publish this list")
        ui.onNodeWithText("Publish this list").assertIsOn().performClick()
        scroll(trackingList, "Save list")
        click("Save list")
        waitText("Private list")
        login(visitor)
        waitText("List unavailable")
        assertNull(request { repo.detail(draft.id) })
        request { repo.follow(uid, false) }
        login(owner)
        request { repo.remove(draft.id) }
    }

    @Test fun personalSeasonPreviewContainsOnlySeasonAggregates() {
        val uid = login(owner)
        val ref = store.document("communityAccounts/$uid/viewings/Phase4RecapFixture01")
        request {
            if (ref.get().await().exists()) ref.delete().await()
            ref.set(mapOf("raceId" to seasons.first(), "watchedOn" to "2022-06-13", "mode" to "replay", "note" to "Private fixture note",
                "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp())).await()
        }
        select("Community")
        select("You")
        scroll(trackingList, "Season in review")
        click("Season in review")
        waitText("1 of 22 Grands Prix watched")
        scroll(trackingList, "Preview share card")
        capture("season-recap")
        click("Preview share card")
        waitText("1 / 22")
        ui.onNodeWithText("Private fixture note").assertDoesNotExist()
        ui.onNodeWithText("2022-06-13").assertDoesNotExist()
        ui.onNodeWithText("Grands Prix watched").assertExists()
        capture("season-share-preview")
        ui.onNodeWithContentDescription("Close").performClick()
        request { ref.delete().await() }
    }

    private fun addRace(name: String) {
        scroll(trackingList, "Add a Grand Prix")
        click("Add a Grand Prix")
        waitText("Season")
        ui.onNodeWithText("Season").performTextReplacement("2022")
        scroll("fan-race-picker", name)
        ui.onAllNodesWithText(name).onLast().performClick()
    }

    private fun openList(id: String) {
        ui.activityRule.scenario.onActivity {
            val prior = it.intent
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, Intent(Intent.ACTION_VIEW, Uri.parse("racedash://list/$id")))
            it.intent = prior
        }
    }

    private fun login(name: String): String = request {
        auth.signOut()
        auth.signInWithEmailAndPassword("$name@example.test", "test-password").await().user!!.uid
    }
    private fun capture(name: String) = CommunityNavigationTest.captureScreen(name)
    private fun waitText(label: String) = ui.waitUntil(20_000) {
        ui.onAllNodesWithText(label).fetchSemanticsNodes(false).isNotEmpty()
    }
    private fun click(label: String) {
        val node = ui.onNodeWithText(label)
        ui.waitUntil(10_000) { runCatching { node.assertIsDisplayed().assertIsEnabled(); true }.getOrDefault(false) }
        node.performClick()
    }
    private fun back() = ui.onNodeWithContentDescription("Back").performClick()
    private fun scroll(tag: String, label: String) {
        ui.waitUntil(20_000) {
            runCatching { ui.onNodeWithTag(tag).performScrollToNode(hasText(label)); true }.getOrDefault(false)
        }
    }
    private fun select(label: String) = ui.onAllNodes(hasText(label) and tab).onLast().performClick()
    private fun <T> request(block: suspend () -> T): T = runBlocking { withTimeout(20_000) { block() } }
}
