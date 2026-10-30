package com.sana.racedash

import org.junit.Assert.assertEquals
import org.junit.Test

class CareerProfileNavigationStateTest {
    @Test fun canonicalAndLegacyProfilesKeepTheirOriginatingBottomTab() {
        listOf("profile_driver/{id}", "profile_constructor/{id}", "driver_detail/{driverCode}", "team_detail/{teamId}").forEach { route ->
            BottomTab.entries.forEach { origin ->
                assertEquals("$route from $origin", origin, highlightedBottomTab(route, origin, BottomTab.HOME))
            }
        }
    }

    @Test fun profileSettingsAndLegalKeepTheOriginatingRacesContext() {
        assertEquals(BottomTab.RACES, highlightedBottomTab("settings", BottomTab.HOME, BottomTab.RACES))
        assertEquals(BottomTab.RACES, highlightedBottomTab("legal/{document}", BottomTab.HOME, BottomTab.RACES))
        assertEquals(BottomTab.RACES, highlightedBottomTab("catalog_race/{canonicalId}", BottomTab.HOME, BottomTab.HOME))
        assertEquals(BottomTab.DRIVERS, highlightedBottomTab("head_to_head", BottomTab.RACES, BottomTab.HOME))
    }
}
