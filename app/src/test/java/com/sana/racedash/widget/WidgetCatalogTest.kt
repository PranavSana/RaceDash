package com.sana.racedash.widget

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class WidgetCatalogTest {
    @Test fun seventeenDistinctPickerTypesHaveRequestedDefaultSpans() {
        assertEquals(17, WidgetKind.entries.size)
        assertEquals(17, WidgetKind.entries.map { it.providerName }.toSet().size)
        assertEquals(17, WidgetKind.entries.map { it.key }.toSet().size)
        assertEquals(2 to 1, WidgetKind.TEAM_MINI.let { it.spanX to it.spanY })
        listOf(WidgetKind.WCC_COMPACT, WidgetKind.WDC_COMPACT).forEach { assertEquals(2 to 2, it.spanX to it.spanY) }
        assertEquals(4 to 1, WidgetKind.NEXT_RACE.let { it.spanX to it.spanY })
        WidgetKind.entries.filter { it !in listOf(WidgetKind.TEAM_MINI, WidgetKind.WCC_COMPACT, WidgetKind.WDC_COMPACT, WidgetKind.NEXT_RACE) }
            .forEach { assertEquals(4 to 2, it.spanX to it.spanY) }
    }

    @Test fun installedProviderIdentitiesAreRetained() {
        assertEquals("CountdownWidgetReceiver", WidgetKind.COUNTDOWN.providerName)
        assertEquals("StandingsWidgetReceiver", WidgetKind.DRIVERS_STANDINGS.providerName)
        assertEquals("DriverSpotlightWidgetReceiver", WidgetKind.FAVOURITE_DRIVER.providerName)
        assertEquals("TeamSpotlightWidgetReceiver", WidgetKind.FAVOURITE_TEAM.providerName)
        assertEquals("SeasonProgressWidgetReceiver", WidgetKind.SEASON_PROGRESS.providerName)
        assertEquals("RaceWeekendScheduleWidgetReceiver", WidgetKind.WEEKEND_SCHEDULE.providerName)
    }

    @Test fun selectionsAreIsolatedAndLegacySelectionsRemainReadable() {
        val first = mutablePreferencesOf(SELECTED_ENTITY_KEY to "lando_norris")
        val second = mutablePreferencesOf(SELECTED_ENTITY_KEY to "max_verstappen")
        assertEquals("lando_norris", selectionForWidget(first, WidgetKind.FAVOURITE_DRIVER))
        assertEquals("max_verstappen", selectionForWidget(second, WidgetKind.FAVOURITE_DRIVER))
        first[SELECTED_ENTITY_KEY] = "charles_leclerc"
        assertEquals("max_verstappen", selectionForWidget(second, WidgetKind.DRIVER_TIMELINE))
        assertEquals("HAM", selectionForWidget(mutablePreferencesOf(SELECTED_DRIVER_CODE_KEY to "HAM"), WidgetKind.FAVOURITE_DRIVER))
        assertEquals("ferrari", selectionForWidget(mutablePreferencesOf(SELECTED_TEAM_ID_KEY to "ferrari"), WidgetKind.FAVOURITE_TEAM))
        assertNull(selectionForWidget(mutablePreferencesOf(SELECTED_TEAM_ID_KEY to "ferrari"), WidgetKind.FAVOURITE_DRIVER))
        assertNull(selectionForWidget(mutablePreferencesOf(), WidgetKind.CHAMPION))
    }

    @Test fun providerMetadataMatchesCatalogAndUsesRealSeparatePreviews() {
        val app = if (File("src/main/AndroidManifest.xml").exists()) File("src/main") else File("app/src/main")
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val android = "http://schemas.android.com/apk/res/android"
        val manifest = factory.newDocumentBuilder().parse(File(app, "AndroidManifest.xml"))
        val receivers = manifest.getElementsByTagName("receiver")
        val widgets = (0 until receivers.length).map { receivers.item(it) as org.w3c.dom.Element }
            .filter { it.getElementsByTagName("meta-data").let { nodes -> (0 until nodes.length).any { (nodes.item(it) as org.w3c.dom.Element).getAttributeNS(android,"name") == "android.appwidget.provider" } } }
        assertEquals(17, widgets.size)
        WidgetKind.entries.forEach { kind ->
            val receiver = widgets.single { it.getAttributeNS(android,"name") == ".widget." + kind.providerName }
            assertEquals("false", receiver.getAttributeNS(android,"exported"))
            val xml = factory.newDocumentBuilder().parse(File(app, "res/xml/" + kind.resourceName + ".xml")).documentElement
            assertEquals(kind.spanX.toString(), xml.getAttributeNS(android,"targetCellWidth"))
            assertEquals(kind.spanY.toString(), xml.getAttributeNS(android,"targetCellHeight"))
            assertEquals("0", xml.getAttributeNS(android,"updatePeriodMillis"))
            assertEquals("@drawable/widget_preview_" + kind.key, xml.getAttributeNS(android,"previewImage"))
            assertFalse(xml.getAttributeNS(android,"description").isBlank())
            assertEquals(kind.selection != null, xml.hasAttributeNS(android,"configure"))
        }
    }
}
