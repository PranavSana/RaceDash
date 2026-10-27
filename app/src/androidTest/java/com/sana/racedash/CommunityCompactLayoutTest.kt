package com.sana.racedash

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CommunityCompactLayoutTest {
    @get:Rule val ui = createComposeRule()

    @Test fun navigationLabelsFitAt320dpWithLargeText() {
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                RaceDashTheme(ThemeMode.LIGHT) {
                    Box(Modifier.width(320.dp)) { BottomNavBar(BottomTab.COMMUNITY, {}) }
                }
            }
        }
        for (label in listOf("Home", "Races", "Drivers", "Teams", "Community")) {
            val layouts = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val result = layouts.single()
            assertEquals("$label must stay on one line", 1, result.lineCount)
            assertTrue("$label width ${result.size.width}, intrinsic ${result.multiParagraph.intrinsics.maxIntrinsicWidth}, constraints ${result.layoutInput.constraints}", result.multiParagraph.intrinsics.maxIntrinsicWidth <= result.size.width + 1f)
        }
    }
}
