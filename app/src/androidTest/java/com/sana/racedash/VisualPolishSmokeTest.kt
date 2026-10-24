package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.components.*
import org.junit.Rule
import org.junit.Test

/** Bounded smoke coverage; final visual review is performed separately. */
class VisualPolishSmokeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bundledSourcesCoverRequestedCircuitsInEverySupportedSeason() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val sources = com.sana.racedash.data.CircuitMediaRepository.load(context)
        for (year in 2023..2026) {
            for (circuit in listOf("Mexico City", "Singapore", "Monte Carlo", "Suzuka", "Catalunya", "Austin")) {
                val media = com.sana.racedash.data.CircuitMediaRepository.resolve(sources, year, circuit)
                org.junit.Assert.assertTrue("$year $circuit", media.imageUrl?.startsWith("https://media.formula1.com/") == true)
            }
        }
    }

    @Test fun mapLogoAndChartInspectionRenderWithoutCrashing() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(320.dp)) {
                    ConstructorLogo(ConstructorBrand.resolve("Mercedes-AMG Petronas"), Modifier.size(48.dp))
                    Box(Modifier.height(200.dp)) { CircuitInfoMap("Mexico City", 2026) }
                    RDSeriesChart(listOf(
                        RaceSeriesPoint(1, "Melbourne", 3f, "P3"),
                        RaceSeriesPoint(2, "Shanghai", null, "Did not start"),
                        RaceSeriesPoint(3, "Suzuka", 1f, "P1")
                    ), ConstructorBrand.resolve("Mercedes").color, "Smoke chart", inverted = true)
                }
            }
        }
        compose.onNodeWithContentDescription("Mercedes constructor logo").assertExists()
        compose.onNodeWithContentDescription("Smoke chart. P1 at top.").performTouchInput { click(center); swipeLeft() }
        compose.waitForIdle()
        // Selection readout is "R<n> · <race>" over the value label.
        compose.onNodeWithText(" · ", substring = true).assertExists()
    }
}
