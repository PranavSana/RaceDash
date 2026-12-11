package com.sana.racedash

import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.CareerProfile
import com.sana.racedash.data.ProfileIdentity
import com.sana.racedash.data.ProfileKind
import com.sana.racedash.ui.components.RDTopBar
import com.sana.racedash.ui.share.SeasonRecapShareCard
import com.sana.racedash.ui.share.SharePreviewDialog
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class ProfileShareTest {
    @get:Rule val ui = createComposeRule()
    private fun profile(kind: ProfileKind) = CareerProfile(kind, ProfileIdentity("some_id", "Some Name"), emptyList(),
        coverageLabel = "Test", complete = true)

    private fun check(kind: ProfileKind, label: String) {
        var shares = 0
        ui.setContent { RaceDashTheme { Surface { CareerProfileScreen(profile(kind), onBack = {}, onShare = { shares++ }) } } }
        ui.onNodeWithContentDescription(label).assertIsDisplayed().performClick()
        assertEquals(1, shares)
    }

    // RacesScreen needs a full RaceCatalogViewModel, so the season action is checked on the exact top bar it renders.
    @Test fun seasonTopBarShareActionIsLabelledAndInvokesCallback() {
        var shares = 0
        ui.setContent { RaceDashTheme { Surface { RDTopBar("2026 Season", onShare = { shares++ }, shareLabel = "Share season") } } }
        ui.onNodeWithContentDescription("Share season").assertIsDisplayed().performClick()
        assertEquals(1, shares)
    }

    @Test fun communityTopBarShareActionIsLabelledAndInvokesCallback() {
        var shares = 0
        ui.setContent { RaceDashTheme { Surface { RDTopBar("Community", onShare = { shares++ }, shareLabel = "Share Community") } } }
        ui.onNodeWithContentDescription("Share Community").assertIsDisplayed().performClick()
        assertEquals(1, shares)
    }

    @Test fun personalRecapKeepsFourViewingModesAndWordmarkOnCanvas() {
        val modes = listOf("Live", "Replay", "Highlights", "At the circuit")
        ui.setContent {
            RaceDashTheme {
                SharePreviewDialog("season-recap-test", onDismiss = {}, fitCardWidth = true) {
                    SeasonRecapShareCard(2022, 12, 22, 16, modes.map { it to 4 }, "Monte Carlo")
                }
            }
        }
        modes.forEach { ui.onNodeWithText(it, ignoreCase = true).assertIsDisplayed() }
        ui.onNodeWithContentDescription("RaceDash").assertIsDisplayed()
    }

    @Test fun exportsPersonalRecapWithOneMode() = exportPersonalRecap(1)
    @Test fun exportsPersonalRecapWithTwoModes() = exportPersonalRecap(2)
    @Test fun exportsPersonalRecapWithThreeModes() = exportPersonalRecap(3)
    @Test fun exportsPersonalRecapWithFourModes() = exportPersonalRecap(4)

    private fun exportPersonalRecap(count: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val modes = listOf("Live", "Replay", "Highlights", "At the circuit").take(count)
        val exports = File(context.cacheDir, "shared_images")
        val evidence = File(context.getExternalFilesDir(null), "verification")
        val label = InstrumentationRegistry.getArguments().getString("config") ?: "ready-2027"
        val previous = exports.listFiles().orEmpty().map { it.name }.toSet()

        ui.setContent {
            RaceDashTheme {
                SharePreviewDialog("ready-recap-$count", onDismiss = {}, fitCardWidth = true) {
                    SeasonRecapShareCard(2026, 18, 23, 28, modes.map { it to 7 }, "Yas Marina Circuit")
                }
            }
        }

        modes.forEach { ui.onNodeWithText(it, ignoreCase = true).assertIsDisplayed() }
        if (InstrumentationRegistry.getArguments().getString("visual") == "true") {
            evidence.mkdirs()
            val preview = ui.onNode(isDialog(), useUnmergedTree = true).captureToImage().asAndroidBitmap()
            File(evidence, "$label-recap-preview-$count.png").outputStream().use {
                preview.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        val chooser = instrumentation.addMonitor(IntentFilter(Intent.ACTION_CHOOSER), null, true)
        try {
            ui.onNodeWithText("Share").performClick()
            var png: File? = null
            ui.waitUntil(15_000) {
                png = exports.listFiles()?.firstOrNull {
                    it.name.startsWith("ready-recap-${count}_") && it.name !in previous && it.length() > 0
                }
                png != null && chooser.hits > 0
            }
            val file = checkNotNull(png)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            assertEquals(1080, options.outWidth)
            assertEquals(1350, options.outHeight)
            evidence.mkdirs()
            file.copyTo(File(evidence, "$label-recap-export-$count.png"), overwrite = true)
        } finally {
            instrumentation.removeMonitor(chooser)
        }
    }

    @Test fun driverShareActionIsLabelledAndInvokesCallback() = check(ProfileKind.DRIVER, "Share driver")
    @Test fun teamShareActionIsLabelledAndInvokesCallback() = check(ProfileKind.CONSTRUCTOR, "Share team")
}
