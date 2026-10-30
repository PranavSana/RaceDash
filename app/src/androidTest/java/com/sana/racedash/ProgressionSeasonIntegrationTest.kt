package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.*
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.RDTopBar
import com.sana.racedash.ui.theme.RaceDashTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProgressionSeasonIntegrationTest {
    @get:Rule val ui = createComposeRule()
    private var retries=0
    private fun fixture(failure: Boolean=false) {
        val assets=InstrumentationRegistry.getInstrumentation().targetContext.assets
        fun json(path: String)=assets.open(path).bufferedReader().use { JSONObject(it.readText()) }
        val source=json("historical/1993.json")
        val season=parseLegacySeason(1993,json("historical/seasons.json"),source)
        val championship=parseLegacyChampionship(1993,source)
        val drivers=parseLegacyProgression(season,source,ProgressionCategory.DRIVERS)
        val constructors=parseLegacyProgression(season,source,ProgressionCategory.CONSTRUCTORS)
        ui.setContent {
            RaceDashTheme(ThemeMode.LIGHT) {
                Surface(Modifier.fillMaxSize().systemBarsPadding()) {
                    val nav=rememberNavController()
                    NavHost(nav,startDestination="season") {
                        composable("season") {
                            var category by remember { mutableStateOf(ProgressionCategory.DRIVERS) }
                            Column {
                                RDTopBar("1993 Season")
                                RacesSeasonContent(1993,Result.Success(season),Result.Success(championship),0,{}, {}, {}, {},
                                    onDriverStanding={ nav.navigate(ProfileRoutes.driver(it.id)) },
                                    progression=if(failure) Result.Error("Test progression unavailable") else Result.Success(if(category==ProgressionCategory.DRIVERS) drivers else constructors),
                                    progressionCategory=category,onProgressionCategory={ category=it },retryProgression={ retries++ })
                            }
                        }
                        composable(ProfileRoutes.DRIVER) {
                            CareerProfileScreen(CareerProfile(ProfileKind.DRIVER,ProfileIdentity("prost","Alain Prost"),listOf(CareerSeason(1993,1,"99",7)),coverageLabel="1993",complete=true),{ nav.popBackStack() })
                        }
                    }
                }
            }
        }
    }
    private fun scroll(matcher: SemanticsMatcher)=ui.onNodeWithTag("season-content").performScrollToNode(matcher)
    @Test fun chartSelectionSurvivesHistoricalProfileBackAndDoesNotChangeStandingsTab() {
        fixture()
        scroll(hasTestTag("progression-selected-senna"));ui.onNodeWithTag("progression-selected-senna").performClick()
        scroll(hasTestTag("progression-previous"));ui.onNodeWithTag("progression-previous").performClick()
        scroll(hasTestTag("progression-round"));ui.onNodeWithTag("progression-round").assertTextContains("Round 15",substring=true)
        CommunityNavigationTest.captureScreen("progression-real-1993")
        scroll(hasTestTag("standing-drivers-prost"));ui.onNodeWithTag("standing-drivers-prost").performClick()
        ui.onNodeWithTag("career-name").assertTextEquals("Alain Prost")
        ui.onNodeWithContentDescription("Back").performClick()
        scroll(hasTestTag("progression-round"));ui.onNodeWithTag("progression-round").assertTextContains("Round 15",substring=true)
        ui.onNodeWithTag("progression-selected-senna").assertDoesNotExist()
        scroll(hasTestTag("progression-constructors"));ui.onNodeWithTag("progression-constructors").performClick()
        scroll(hasTestTag("progression-detail-williams"));ui.onNodeWithTag("progression-detail-williams").assertTextContains("168 points",substring=true)
        val tab=SemanticsMatcher.expectValue(SemanticsProperties.Role,Role.Tab)
        val standingsDriver = hasText("Drivers") and tab and !hasTestTag("progression-drivers")
        scroll(standingsDriver);ui.onNode(standingsDriver).assertIsSelected()
    }
    @Test fun inlineProgressionRetryLeavesRaceCalendarAccessible() {
        fixture(true)
        scroll(hasTestTag("progression-retry"));ui.onNodeWithTag("progression-retry").performClick()
        ui.runOnIdle { assertEquals(1,retries) }
        scroll(hasText("RACE CALENDAR"));ui.onNodeWithText("RACE CALENDAR").assertIsDisplayed()
    }
}
