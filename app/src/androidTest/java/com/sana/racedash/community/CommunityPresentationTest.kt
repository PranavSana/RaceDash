package com.sana.racedash.community

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.sana.racedash.ThemeMode
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Rule
import org.junit.Test
import com.sana.racedash.CommunityNavigationTest
import org.junit.ClassRule
import kotlinx.coroutines.flow.MutableStateFlow

class CommunityPresentationTest {
    companion object {
        @get:ClassRule @JvmStatic val emulator = CommunityNavigationTest.emulator
    }
    @get:Rule val ui = createComposeRule()
    private val theme get() = ThemeMode.fromStored(androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test fun sheetSystemBarIconsFollowAppTheme() {
        var mode by mutableStateOf(ThemeMode.LIGHT)
        var window: android.view.Window? = null
        val systemDark = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        ui.setContent {
            RaceDashTheme(themeMode = mode) {
                key(mode) {
                    androidx.compose.material3.ModalBottomSheet(onDismissRequest = {}) {
                        val view = androidx.compose.ui.platform.LocalView.current
                        androidx.compose.runtime.SideEffect { window = (view.parent as androidx.compose.ui.window.DialogWindowProvider).window }
                        androidx.compose.material3.Text("Dialog contrast")
                    }
                }
            }
        }
        for (theme in ThemeMode.entries) {
            ui.runOnIdle { mode = theme }
            ui.waitForIdle()
            ui.runOnIdle {
                val dialog = requireNotNull(window)
                val bars = androidx.core.view.WindowCompat.getInsetsController(dialog, dialog.decorView)
                val light = theme.resolve(systemDark) == ThemeMode.LIGHT
                org.junit.Assert.assertEquals("$theme sheet status-bar appearance", light, bars.isAppearanceLightStatusBars)
                if (android.os.Build.VERSION.SDK_INT >= 26)
                    org.junit.Assert.assertEquals("$theme sheet navigation-bar appearance", light, bars.isAppearanceLightNavigationBars)
            }
        }
    }

    @Test fun themeActionsHaveReadableContrastOnTheirSurfaces() {
        var mode by mutableStateOf(ThemeMode.LIGHT)
        var colors: androidx.compose.material3.ColorScheme? = null
        var shell = androidx.compose.ui.graphics.Color.White
        ui.setContent {
            RaceDashTheme(themeMode = mode) {
                val scheme = androidx.compose.material3.MaterialTheme.colorScheme
                val top = com.sana.racedash.ui.theme.LocalRDPalette.current.top
                androidx.compose.runtime.SideEffect { colors = scheme; shell = top }
            }
        }
        fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color) =
            androidx.core.graphics.ColorUtils.calculateContrast(a.toArgb(), b.toArgb())
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.GREY, ThemeMode.AMOLED)) {
            ui.runOnIdle { mode = theme }
            ui.waitForIdle()
            ui.runOnIdle {
                val scheme = requireNotNull(colors)
                for (surface in listOf(scheme.background, scheme.surface, scheme.surfaceContainerHigh, shell)) {
                    org.junit.Assert.assertTrue("$theme text actions require 4.5:1 contrast", contrast(scheme.primary, surface) >= 4.5)
                }
                org.junit.Assert.assertTrue("$theme filled actions require readable labels", contrast(scheme.onPrimary, scheme.primary) >= 4.5)
            }
        }
    }

    @Test fun mercedesLightArtworkKeepsDarkInkAndPetronasTeal() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = android.graphics.BitmapFactory.decodeResource(context.resources, com.sana.racedash.R.drawable.team_logo_mercedes_color)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val visible = pixels.filter { android.graphics.Color.alpha(it) > 192 }
        val dark = visible.count { android.graphics.Color.red(it) < 96 && android.graphics.Color.green(it) < 96 && android.graphics.Color.blue(it) < 96 }
        val teal = visible.count { android.graphics.Color.red(it) < 90 && android.graphics.Color.green(it) > 100 && android.graphics.Color.blue(it) > 100 }
        org.junit.Assert.assertTrue("Light artwork must have visible dark star/lettering", dark > visible.size / 4)
        org.junit.Assert.assertTrue("Native Petronas color must be retained", teal > visible.size / 10)
        bitmap.recycle()
    }

    @androidx.compose.runtime.Composable
    private fun FixtureTheme(content: @androidx.compose.runtime.Composable () -> Unit) {
        RaceDashTheme(themeMode = theme) {
            androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize().systemBarsPadding(), color = androidx.compose.material3.MaterialTheme.colorScheme.background, content = content)
        }
    }

    @Test fun selectedStarTogglesHalfStepAndSliderExposesAccessibleValue() {
        var value by mutableDoubleStateOf(0.0)
        ui.setContent { FixtureTheme { RatingStars(value, onSelect = { value = it / 2.0 }) } }
        for ((control, expected) in listOf(1 to 1.0, 1 to .5, 3 to 3.0, 3 to 2.5, 5 to 5.0, 5 to 4.5, 5 to 5.0)) {
            ui.onNodeWithContentDescription("$control star control").performClick()
            ui.onNodeWithText("${starsLabel(expected)} out of 5").assertExists()
            ui.onNodeWithContentDescription("Race rating").assert(SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "${starsLabel(expected)} out of 5"))
            CommunityNavigationTest.captureScreen("rating-${(expected * 2).toInt()}")
        }
    }

    @Test fun blockedAndDeletedReviewsPreserveDiscussionWithoutIdentityOrBody() {
        val review = CommunityReview("opaque", "private-owner", "PrivateName", 9, "Private original body", 0, 0, false, 2, 1)
        ui.setContent { FixtureTheme { Column {
            CommunityReviewCard(review, blocked = true, onDiscussion = {})
            CommunityReviewCard(review.copy(id = "deleted", authorUid = "", username = "", text = "", halfSteps = 0, deleted = true), onDiscussion = {})
        } } }
        ui.onNodeWithText("Private original body").assertDoesNotExist()
        ui.onNodeWithText("@PrivateName").assertDoesNotExist()
        ui.onNodeWithText("Content from a blocked user is hidden.").assertExists()
        ui.onNodeWithText("Review deleted").assertExists()
        ui.onAllNodesWithText("Discussion · 2 comments").assertCountEquals(2)
        CommunityNavigationTest.captureScreen("blocked-and-tombstone")
    }

    @Suppress("UNCHECKED_CAST")
    private fun fixtureState(model: AccountViewModel, state: AccountState) {
        // UI fixtures avoid HTTP Auth transport; the real callables/rules have separate emulator integration tests.
        val field = AccountViewModel::class.java.getDeclaredField("mutable").apply { isAccessible = true }
        ui.runOnIdle { (field.get(model) as MutableStateFlow<AccountState>).value = state }
    }

    @Test fun consentRequiresExplicitAgreementAndDeletionRequiresConfirmation() {
        val model = AccountViewModel()
        val account = AccountState(uid = "ui-fixture", username = "RaceFan", loading = false, safetyLoading = false)
        ui.setContent { FixtureTheme { Column {
            DeleteAccountAction(model)
            ParticipationGate(model, {}) { androidx.compose.material3.Text("Composer ready") }
        } } }
        ui.waitUntil { !model.state.value.loading }
        fixtureState(model, account)
        ui.onNodeWithText("Community participation").assertExists()
        ui.onNodeWithText("Accept and continue").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Accept the Terms of Use and Community Guidelines").performClick()
        ui.onNodeWithText("Accept and continue").assertIsEnabled()
        CommunityNavigationTest.captureScreen("consent")
        val config = com.sana.racedash.legal.LegalDocuments.config(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext)
        fixtureState(model, account.copy(termsVersion = config.getString("termsVersion"), guidelinesVersion = config.getString("guidelinesVersion")))
        ui.onNodeWithText("Composer ready").assertExists()
        ui.onNodeWithText("Delete account").performClick()
        ui.onNodeWithText("Delete your RaceDash account?").assertExists()
        CommunityNavigationTest.captureScreen("delete-confirmation")
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithText("Delete your RaceDash account?").assertDoesNotExist()
        fixtureState(model, AccountState(loading = false))
        ui.onNodeWithText("Delete account").assertDoesNotExist()
    }

    @Test fun accountFormsShowCreateResetUsernameAndActionableErrors() {
        val model = AccountViewModel()
        ui.setContent { FixtureTheme { AccountSheet(model, dismissWhenReady = false) {} } }
        ui.waitUntil { !model.state.value.loading }
        ui.onNodeWithText("Continue with Google").assertExists()
        ui.onNodeWithText("Email").assertExists()
        ui.onNodeWithText("Password").assertExists()
        CommunityNavigationTest.captureScreen("auth-sign-in")
        ui.onNodeWithText("Create account").performScrollTo().performClick()
        ui.onAllNodesWithText("Create account").onFirst().assertExists()
        CommunityNavigationTest.captureScreen("auth-create")
        ui.onNodeWithText("Forgot password?").performClick()
        ui.onNodeWithText("Send reset link").assertExists()
        ui.onNodeWithText("Password").assertDoesNotExist()
        CommunityNavigationTest.captureScreen("auth-reset")
        fixtureState(model, AccountState(uid = "fixture", loading = false, error = "That username is taken. Try another."))
        ui.onNodeWithText("Choose your username").assertExists()
        ui.onNodeWithText("Username").performTextInput("RaceFan")
        fixtureState(model, model.state.value.copy(error = "That username is taken. Try another."))
        ui.onNodeWithText("That username is taken. Try another.").assertExists()
        CommunityNavigationTest.captureScreen("auth-username")
    }

    @Test fun reportAndBlockMenusRequireAnExplicitActionAndCanBeCancelled() {
        val model = AccountViewModel()
        val account = AccountState(uid = "viewer", username = "Viewer", loading = false, safetyLoading = false)
        ui.setContent { FixtureTheme { Column {
            CommunityReviewCard(CommunityReview("fixture", "author", "Author", 8, "A race worth discussing.", 0, 0, false, 0, 0), actions = { CommunitySafetyMenu(model, CommunityTarget("2022-01-gp", "fixture", "author")) })
        } } }
        ui.waitUntil { !model.state.value.loading }
        fixtureState(model, account)
        ui.onNodeWithContentDescription("Community safety actions").performClick()
        CommunityNavigationTest.captureScreen("safety-menu")
        ui.onNodeWithText("Report review").performClick()
        ui.onNodeWithText("Reports are private.", substring = true).assertExists()
        ui.onNodeWithText("Details (optional)").performTextInput("Please review this contribution.")
        ui.onNodeWithText("Submit report").assertIsEnabled()
        CommunityNavigationTest.captureScreen("report-review")
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithContentDescription("Community safety actions").performClick()
        ui.onNodeWithText("Block user").performClick()
        ui.onNodeWithText("Block user?").assertExists()
        CommunityNavigationTest.captureScreen("block-confirmation")
        ui.onNodeWithText("Cancel").performClick()
        fixtureState(model, account.copy(blocked = mapOf("author" to "Author")))
        ui.onNodeWithContentDescription("Community safety actions").performClick()
        ui.onNodeWithText("Unblock user").assertExists()
        CommunityNavigationTest.captureScreen("unblock-menu")
        ui.onNodeWithText("Report review").performClick()
        fixtureState(model, account.copy(message = "Report submitted privately. Thank you."))
        ui.onNodeWithText("Report submitted").assertExists()
        ui.onNodeWithText("Your report was submitted privately. Thank you.").assertExists()
        ui.onNodeWithText("Done").performClick()
    }

    @Test fun reviewStarControlsStayStillAfterFirstSelection() {
        ui.setContent { FixtureTheme { ReviewComposer(null, false, null, { _, _ -> }, {}) } }
        val star = ui.onNodeWithContentDescription("1 star control")
        ui.waitForIdle()
        val before = star.getBoundsInRoot().top.value
        star.performTouchInput { click(center) }
        ui.waitForIdle()
        org.junit.Assert.assertEquals("Selecting a rating must not move its controls", before, star.getBoundsInRoot().top.value, .5f)
        star.performTouchInput { click(center) }
        ui.onNodeWithText("0.5 out of 5").assertExists()
    }

    @Test fun reviewComposerUsesHalfStepsAndCapsUtf16TextAt500() {
        var editing by mutableStateOf(false)
        var saved: Pair<Int, String>? = null
        val existing = CommunityReview("fixture", "viewer", "Viewer", 9, "Existing review", 0, 0, false, 0, 0)
        ui.setContent { FixtureTheme { key(editing) {
            ReviewComposer(if (editing) existing else null, false, null, { steps, text -> saved = steps to text }, {})
        } } }
        ui.onNodeWithText("Save rating").assertIsNotEnabled()
        ui.onNodeWithContentDescription("1 star control").performScrollTo().performClick()
        ui.onNodeWithContentDescription("1 star control").performClick()
        ui.onNodeWithText("Review (optional)").performTextInput("😀".repeat(250))
        ui.onNodeWithText("500 / 500 characters").performScrollTo().assertExists()
        ui.onNodeWithText("Review (optional)").performTextInput("x")
        ui.onNodeWithText("500 / 500 characters").assertExists()
        CommunityNavigationTest.captureScreen("review-composer-500")
        ui.onNodeWithText("Save rating").performClick()
        org.junit.Assert.assertEquals(1, saved?.first)
        org.junit.Assert.assertEquals(500, saved?.second?.length)
        ui.runOnIdle { editing = true }
        ui.onNodeWithText("Your race rating").assertExists()
        ui.onNodeWithText("4.5 out of 5").assertExists()
        CommunityNavigationTest.captureScreen("review-edit")
    }

    @Test fun commentComposerRejectsBlankCapsTextAndSupportsEditing() {
        var editing by mutableStateOf(false)
        var saved = ""
        ui.setContent { FixtureTheme { key(editing) {
            CommentComposer(if (editing) "edit" else "new", if (editing) "An edited reply" else "", editing, false, null, { saved = it }, {})
        } } }
        ui.onNodeWithText("Post comment").assertIsNotEnabled()
        ui.onNodeWithText("Comment").performTextInput("a".repeat(500))
        ui.onNodeWithText("Comment").performTextInput("b")
        ui.onNodeWithText("500 / 500 characters").performScrollTo().assertExists()
        CommunityNavigationTest.captureScreen("comment-composer-500")
        ui.onNodeWithText("Post comment").performClick()
        org.junit.Assert.assertEquals(500, saved.length)
        ui.runOnIdle { editing = true }
        ui.onNodeWithText("Save comment").assertIsEnabled()
        CommunityNavigationTest.captureScreen("comment-edit")
    }

    @Test fun blockedAuthorPlaceholderKeepsTheRealThreadExpandable() {
        val store = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        val reviews = com.google.android.gms.tasks.Tasks.await(store.collection("communityRaces").document("2022-01-gp").collection("reviews").whereEqualTo("commentCount", 33).get())
        val review = reviews.documents.single()
        val root = com.google.android.gms.tasks.Tasks.await(review.reference.collection("comments").document("root-comment").get())
        val model = AccountViewModel()
        val discussion = DiscussionViewModel("2022-01-gp", review.id)
        ui.setContent { FixtureTheme { ReviewDiscussionScreen(discussion, model, {}) } }
        ui.waitUntil { !model.state.value.loading }
        fixtureState(model, AccountState(uid = "viewer", username = "Viewer", loading = false, safetyLoading = false,
            blocked = mapOf(root.getString("authorUid").orEmpty() to "Blocked fan")))
        val placeholder = hasText("Content from a blocked user is hidden.")
        ui.waitUntil(10_000) { discussion.state.value.branches[""]?.loading == false && discussion.state.value.race is CommunityLoad.Ready && discussion.state.value.review is CommunityLoad.Ready }
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(placeholder)
        ui.onNode(placeholder).assertExists()
        CommunityNavigationTest.captureScreen("blocked-thread")
        ui.onNodeWithText("View 27 replies").performScrollTo().performClick()
        ui.waitUntil(10_000) { discussion.state.value.branches["root-comment"]?.loading == false }
        ui.onAllNodesWithContentDescription("Comment options").onFirst().performClick()
        ui.onNodeWithText("Collapse thread").assertExists()
        ui.runOnIdle { discussion.stop() }
    }
}
