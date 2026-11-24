package com.sana.racedash

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FavoritesPickerLayoutTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun landscapePickerKeepsTheNavigationActionsVisible() {
        ui.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        try {
            ui.waitUntil(15_000) {
                ui.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            var saved: Favorites? = null
            ui.setContent {
                RaceDashTheme {
                    FavoritesPickerSheet(emptyList(), emptyList(), Favorites(), firstRun = false,
                        onFinish = { saved = it }, onSkip = {})
                }
            }

            ui.onNodeWithText("Skip this step").assertIsDisplayed().performClick()
            val driver = driverOptions(emptyList()).first()
            ui.onNodeWithText(driver.title).performClick()
            ui.onNodeWithText("Back").assertIsDisplayed()
            ui.onNodeWithText("Next").assertIsDisplayed()
            CommunityNavigationTest.captureScreen("favourite-picker-landscape-fixed")
            ui.onNodeWithText("Next").performClick()
            ui.onNodeWithText("Done").assertIsDisplayed().performClick()
            ui.runOnIdle { assertEquals(Favorites(driver1 = driver.key), saved) }
        } finally {
            ui.activityRule.scenario.onActivity {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}
