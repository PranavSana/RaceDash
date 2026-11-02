package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.CommunityNavigationTest
import com.sana.racedash.ThemeMode
import com.sana.racedash.legal.LocalRDLegal
import com.sana.racedash.ui.theme.RaceDashTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test

/** Focused presentation fixtures. The test runner routes SDKs to demo endpoints only. */
class ParticipationAccountLayoutTest {
    companion object { @get:ClassRule @JvmStatic val emulator = CommunityNavigationTest.emulator }
    @get:Rule val ui = createComposeRule()
    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private val account = AccountState(uid = "presentation-only", username = "RaceDash", loading = false, safetyLoading = false)
    private var surface = Color.White
    private fun action(text: String) = ui.onNode(hasText(text) and button)
    @Suppress("UNCHECKED_CAST")
    private fun state(model: AccountViewModel, value: AccountState) {
        val field = AccountViewModel::class.java.getDeclaredField("mutable").apply { isAccessible = true }
        ui.runOnIdle { (field.get(model) as MutableStateFlow<AccountState>).value = value }
    }
    private fun content(body: @Composable () -> Unit) {
        val theme = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent { RaceDashTheme(themeMode = theme) {
            val background = MaterialTheme.colorScheme.surface
            SideEffect { surface = background }
            Surface(Modifier.fillMaxSize(), color = background) { body() }
        } }
    }
    private fun ready(model: AccountViewModel) {
        ui.waitUntil(10_000) { !model.state.value.loading }
        state(model, account)
        // Tall consent content opens partially expanded; expand it as a user would before scrolling.
        val expand = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
        if (expand.fetchSemanticsNodes().isNotEmpty())
            expand.onFirst().performSemanticsAction(SemanticsActions.Expand) { it() }
    }
    private fun textLayout(label: String): TextLayoutResult {
        val result = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(result) }
        return result.first()
    }
    private fun readable(label: String) {
        val layout = textLayout(label)
        assertFalse("Clipped lines: $label", layout.multiParagraph.didExceedMaxLines)
        assertTrue("Clipped height: $label", layout.multiParagraph.height <= layout.size.height + 1f)
        for (line in 0 until layout.lineCount)
            assertTrue("Clipped width: $label", layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f)
    }
    private fun equalResponsiveFrames(first: String, second: String) {
        action(first).performScrollTo()
        val a = action(first).getBoundsInRoot()
        val b = action(second).getBoundsInRoot()
        assertEquals((a.right - a.left).value, (b.right - b.left).value, 1f)
        assertEquals((a.bottom - a.top).value, (b.bottom - b.top).value, 1f)
        val config = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration
        if (config.screenWidthDp >= 400 && config.fontScale <= 1.05f) {
            assertEquals("Normal actions should align", a.top.value, b.top.value, 1f)
            assertTrue("Actions should have a compact gap", b.left > a.right && b.left - a.right <= 12.dp)
        } else if (config.screenWidthDp <= 320 && config.fontScale >= 1.5f) {
            assertTrue("Large narrow labels should stack", b.top >= a.bottom)
        }
        assertTrue("Actions must not overlap", b.left >= a.right || b.top >= a.bottom)
        for (label in listOf(first, second)) {
            action(label).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            readable(label)
        }
    }
    @Test fun consentDocumentsRowToggleAndBrowsePreserveTheirContracts() {
        val model = AccountViewModel()
        val routes = mutableListOf<String>()
        var dismissed = false
        content { CompositionLocalProvider(LocalRDLegal provides { routes += it }) {
            ParticipationGate(model, { dismissed = true }) { androidx.compose.material3.Text("Composer ready") }
        } }
        ready(model)
        val checkbox = ui.onNodeWithContentDescription("Accept the Terms of Use and Community Guidelines")
        checkbox.assertIsOff()
        action("Accept and continue").assertIsNotEnabled()
        action("Terms of Use").performScrollTo().performClick()
        action("Community Guidelines").performScrollTo().performClick()
        assertEquals(listOf("terms", "community"), routes)
        checkbox.assertIsOff()
        ui.onNodeWithText("I accept the Terms of Use and Community Guidelines.").performScrollTo().performClick()
        checkbox.assertIsOn()
        action("Accept and continue").assertIsEnabled()
        checkbox.performClick().assertIsOff()
        action("Accept and continue").assertIsNotEnabled()
        checkbox.performClick().assertIsOn()
        state(model, account.copy(uid = "another-presentation-account"))
        checkbox.assertIsOff()
        checkbox.performClick().assertIsOn()
        state(model, account.copy(uid = "another-presentation-account", busy = true))
        checkbox.assertIsNotEnabled()
        action("Saving…").assertIsNotEnabled()
        action("Continue browsing").performScrollTo().performClick()
        assertTrue(dismissed)
    }
    @Test fun consentActionsAlignAndRemainReadableAtConfiguredSize() {
        val model = AccountViewModel()
        content { ParticipationGate(model, {}) {} }
        ready(model)
        equalResponsiveFrames("Terms of Use", "Community Guidelines")
        CommunityNavigationTest.captureScreen("participation")
        for (label in listOf("Community participation", "Before posting, please read and accept the current Terms of Use and Community Guidelines.", "I accept the Terms of Use and Community Guidelines.", "Accept and continue", "Continue browsing")) {
            ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
            readable(label)
        }
        action("Accept and continue").assertHeightIsAtLeast(48.dp)
        action("Continue browsing").assertHeightIsAtLeast(48.dp)
    }
    @Test fun settingsAccountActionsPreserveSignOutAndDeletionConfirmation() {
        val model = AccountViewModel()
        content { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { CommunityAccountSection(model) } }
        ready(model)
        ui.onNodeWithText("@RaceDash").assertExists()
        equalResponsiveFrames("Sign out", "Delete account")
        CommunityNavigationTest.captureScreen("settings-account")
        for (label in listOf("Sign out", "Delete account")) {
            val color = textLayout(label).layoutInput.style.color
            assertTrue("Action contrast: $label", androidx.core.graphics.ColorUtils.calculateContrast(color.toArgb(), surface.toArgb()) >= 4.5)
        }
        action("Delete account").performScrollTo().performClick()
        ui.onNodeWithText("Delete your RaceDash account?").assertExists()
        assertEquals("Opening confirmation must not delete", account.uid, model.state.value.uid)
        assertFalse(model.state.value.busy)
        ui.onNodeWithText("A recent sign-in is required. This action cannot be undone.").performScrollTo().assertIsDisplayed()
        CommunityNavigationTest.captureScreen("settings-deletion-warning")
        action("Cancel").performClick()
        ui.onNodeWithText("Delete your RaceDash account?").assertDoesNotExist()
        state(model, account.copy(error = "Previous account operation"))
        action("Sign out").performScrollTo().performClick()
        // The real sign-out operation clears the prior error before invoking its auth/credential boundary.
        ui.waitUntil(10_000) { model.state.value.error != "Previous account operation" }
    }
}
