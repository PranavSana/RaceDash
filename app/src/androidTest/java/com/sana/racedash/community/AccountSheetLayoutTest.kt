package com.sana.racedash.community

import androidx.compose.runtime.CompositionLocalProvider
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
import org.junit.Assert.*
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test

/** Layout-only fixtures; CommunityTestRunner redirects every Firebase SDK to demo endpoints. */
class AccountSheetLayoutTest {
    companion object {
        @get:ClassRule @JvmStatic val emulator = CommunityNavigationTest.emulator
    }
    @get:Rule val ui = createComposeRule()
    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private fun action(label: String) = ui.onNode(hasText(label) and button)
    private fun screen(onDismiss: () -> Unit = {}, onLegal: (String) -> Unit = {}) {
        val model = AccountViewModel()
        val theme = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent {
            RaceDashTheme(themeMode = theme) {
                CompositionLocalProvider(LocalRDLegal provides onLegal) {
                    AccountSheet(model, onDismiss = onDismiss)
                }
            }
        }
        ui.waitUntil { !model.state.value.loading }
    }
    private fun noTextClipping(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("Missing layout: $label", layouts.isNotEmpty())
        // Compose 1.7 semantics can report the parent's paragraph width for intrinsic-width text.
        assertTrue("Clipped label: $label", layouts.all { layout ->
            !layout.multiParagraph.didExceedMaxLines && layout.multiParagraph.height <= layout.size.height + 1f &&
                (0 until layout.lineCount).all { line ->
                    layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f
                }
        })
    }

    @Test fun googleAndSubmitHaveAccessibleButtonStates() {
        screen()
        action("Continue with Google").assertIsEnabled().assertHeightIsAtLeast(48.dp)
        action("Sign in").assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
        ui.waitForIdle()
        CommunityNavigationTest.captureScreen("account-disabled")
        noTextClipping("Continue with Google")
        ui.onNodeWithText("Email").performTextInput("fan@example.com")
        ui.onNodeWithText("Password").performTextInput("not-a-real-password")
        action("Sign in").performScrollTo().assertIsEnabled()
        ui.waitForIdle()
        CommunityNavigationTest.captureScreen("account-enabled")
    }

    @Test fun secondaryActionsUseEqualFramesAndResponsivePlacement() {
        screen()
        val first = action("Create account").performScrollTo().getBoundsInRoot()
        val second = action("Forgot password?").getBoundsInRoot()
        assertEquals((first.right - first.left).value, (second.right - second.left).value, 1f)
        assertEquals((first.bottom - first.top).value, (second.bottom - second.top).value, 1f)
        val config = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration
        if (config.screenWidthDp >= 360 && config.fontScale <= 1.05f) {
            assertEquals(first.top.value, second.top.value, 1f)
            assertTrue(second.left > first.right)
        } else if (config.screenWidthDp <= 320 && config.fontScale >= 1.5f) {
            assertTrue("Large labels should stack", second.top >= first.bottom)
        }
        for (label in listOf("Create account", "Forgot password?", "Continue browsing", "Privacy Policy", "Terms of Use")) {
            action(label).performScrollTo().assertIsDisplayed()
            noTextClipping(label)
        }
        val privacyNote = "Your email stays private. Your RaceDash username is displayed with Community posts."
        ui.onNodeWithText(privacyNote).performScrollTo().assertIsDisplayed()
        noTextClipping(privacyNote)
        CommunityNavigationTest.captureScreen("account-footer")
    }

    @Test fun secondaryAndLegalDestinationsRemainAccessible() {
        var dismissed = false
        val routes = mutableListOf<String>()
        screen(onDismiss = { dismissed = true }, onLegal = { routes += it })
        action("Create account").performScrollTo().performClick()
        action("Already have an account? Sign in").performScrollTo().performClick()
        action("Forgot password?").performScrollTo().performClick()
        action("Send reset link").assertExists()
        ui.onNodeWithText("Password").assertDoesNotExist()
        action("Already have an account? Sign in").performScrollTo().performClick()
        action("Privacy Policy").performScrollTo().performClick()
        action("Terms of Use").performScrollTo().performClick()
        assertEquals(listOf("privacy", "terms"), routes)
        action("Continue browsing").performScrollTo().performClick()
        assertTrue(dismissed)
    }

    @Test fun keyboardAllowsScrollingFromFieldsToAccountActions() {
        screen()
        ui.onNodeWithText("Email").performClick().performTextInput("fan@example.com")
        ui.onNodeWithText("Password").performScrollTo().performClick().performTextInput("not-a-real-password")
        CommunityNavigationTest.captureScreen("account-keyboard-password")
        action("Sign in").performScrollTo().assertIsDisplayed().assertIsEnabled()
        action("Create account").performScrollTo().assertIsDisplayed()
        action("Forgot password?").performScrollTo().assertIsDisplayed()
        CommunityNavigationTest.captureScreen("account-keyboard-actions")
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        action("Continue with Google").performScrollTo().assertIsDisplayed()
    }
}
