package com.sana.racedash

import android.view.HapticFeedbackConstants
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.ui.components.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Verifies the shared controls emit exactly one semantic haptic per real tap; not that hardware vibrates. */
class HapticWiringTest {
    @get:Rule val compose = createComposeRule()
    private val fired = mutableListOf<Int>()
    private val sdk = android.os.Build.VERSION.SDK_INT

    private fun setContent(enabled: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // A ViewGroup, because the ripple looks up the nearest ViewGroup from LocalView.
        val recorder = object : FrameLayout(context) {
            override fun performHapticFeedback(feedbackConstant: Int): Boolean { fired += feedbackConstant; return true }
        }
        compose.setContent {
            CompositionLocalProvider(LocalView provides recorder) {
                MaterialTheme { ProvideRDHaptics(enabled, content) }
            }
        }
    }

    @Test fun tabTapFiresOneTickAndReTappingTheSelectedTabIsSilent() {
        var selected by mutableStateOf(0)
        setContent(true) { RDTabs(listOf("Results", "Schedule"), selected, { selected = it }) }
        compose.onNodeWithText("Results").performClick()
        assertEquals("already selected", emptyList<Int>(), fired)
        compose.onNodeWithText("Schedule").performClick()
        assertEquals(listOf(rdHapticConstant(RDHaptic.Tick, sdk)), fired)
    }

    @Test fun actionPillFiresOneClickAndSelectorPillFiresTick() {
        setContent(true) {
            Column {
                PillButton("Open", {})
                PillButton("Qualifying", {}, selected = false)
            }
        }
        compose.onNodeWithText("Open").performClick()
        compose.onNodeWithText("Qualifying").performClick()
        assertEquals(listOf(HapticFeedbackConstants.VIRTUAL_KEY, rdHapticConstant(RDHaptic.Tick, sdk)), fired)
    }

    @Test fun nothingFiresWhenHapticsAreOff() {
        setContent(false) { Column { PillButton("Open", {}); RDTabs(listOf("A", "B"), 0, {}) } }
        compose.onNodeWithText("Open").performClick()
        compose.onNodeWithText("B").performClick()
        assertEquals(emptyList<Int>(), fired)
    }
}
