package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.*
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.RDTopBar
import com.sana.racedash.ui.theme.RaceDashTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Real 1993 standings and production profile UI in a deterministic, offline NavHost. */
class CareerProfileNavigationTest {
    @get:Rule val ui = createComposeRule()
    private val tabRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val buttonRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private var currentRoute = ""

    private fun fixture() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        fun json(path: String) = assets.open(path).bufferedReader().use { JSONObject(it.readText()) }
        val source = json("historical/1993.json")
        val season = parseLegacySeason(1993, json("historical/seasons.json"), source)
        val championship = parseLegacyChampionship(1993, source)
        val resolver = ProfileIdentityResolver(listOf(ProfileIdentity("prost", "Alain Prost")), listOf(ProfileIdentity("williams", "Williams")))
        ui.setContent {
            RaceDashTheme(ThemeMode.LIGHT) {
                Surface(Modifier.fillMaxSize().systemBarsPadding()) {
                    val nav = rememberNavController()
                    val entry by nav.currentBackStackEntryAsState()
                    val renderedRoute = entry?.destination?.route.orEmpty()
                        .replace("{id}", entry?.arguments?.getString("id").orEmpty())
                    SideEffect { currentRoute = renderedRoute }
                    NavHost(nav, startDestination = "season") {
                        composable("season") {
                            Column {
                                RDTopBar("1993 Season")
                                RacesSeasonContent(1993, Result.Success(season), Result.Success(championship), 0, {}, {}, {}, {},
                                    onDriverStanding = { nav.navigate(ProfileRoutes.driver(resolver.driver(it.name).id)) },
                                    onConstructorStanding = { nav.navigate(ProfileRoutes.constructor(resolver.constructor(it.name).id)) })
                            }
                        }
                        composable(ProfileRoutes.DRIVER) { back ->
                            val id = back.arguments?.getString("id").orEmpty()
                            CareerProfileScreen(CareerProfile(ProfileKind.DRIVER, ProfileIdentity(id, "Alain Prost"), listOf(CareerSeason(1993, 1, "99", 7)), coverageLabel = "1993", complete = true), { nav.popBackStack() })
                        }
                        composable(ProfileRoutes.CONSTRUCTOR) { back ->
                            val id = back.arguments?.getString("id").orEmpty()
                            CareerProfileScreen(CareerProfile(ProfileKind.CONSTRUCTOR, ProfileIdentity(id, "Williams"), listOf(CareerSeason(1993, 1, "168", 10)), coverageLabel = "1993", complete = true), { nav.popBackStack() })
                        }
                    }
                }
            }
        }
    }
    private fun scroll(matcher: SemanticsMatcher) = ui.onNodeWithTag("season-content").performScrollToNode(matcher)

    @Test fun historicalDriverWithoutCodeOpensCanonicalCareerAndBackRestoresSeasonExpansion() {
        fixture()
        scroll(hasText("Show all drivers")); ui.onNodeWithText("Show all drivers").performClick()
        scroll(hasTestTag("standing-drivers-prost"))
        ui.onNode(hasTestTag("standing-drivers-prost") and buttonRole).assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithTag("career-name").assertTextEquals("Alain Prost")
        ui.waitUntil(5_000) { currentRoute == "profile_driver/prost" }
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("1993 Season").assertIsDisplayed()
        scroll(hasText("Show less")); ui.onNodeWithText("Show less").assertIsDisplayed()
        scroll(hasText("Drivers") and tabRole); ui.onNode(hasText("Drivers") and tabRole).assertIsSelected()
    }

    @Test fun historicalConstructorOpensCanonicalCareerAndBackKeepsConstructorTab() {
        fixture()
        scroll(hasText("Constructors") and tabRole); ui.onNode(hasText("Constructors") and tabRole).performClick()
        scroll(hasTestTag("standing-constructors-williams"))
        ui.onNode(hasTestTag("standing-constructors-williams") and buttonRole).assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithTag("career-name").assertTextEquals("Williams")
        ui.waitUntil(5_000) { currentRoute == "profile_constructor/williams" }
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("1993 Season").assertIsDisplayed()
        scroll(hasText("Constructors") and tabRole); ui.onNode(hasText("Constructors") and tabRole).assertIsSelected()
    }
}
