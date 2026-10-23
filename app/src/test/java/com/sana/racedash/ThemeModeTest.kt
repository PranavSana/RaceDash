package com.sana.racedash

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeTest {
    @Test fun systemFollowsOsButNeverPicksAmoled() {
        assertEquals(ThemeMode.LIGHT, ThemeMode.SYSTEM.resolve(systemDark = false))
        assertEquals(ThemeMode.GREY, ThemeMode.SYSTEM.resolve(systemDark = true))
    }

    @Test fun explicitChoicesIgnoreTheOs() {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.GREY, ThemeMode.AMOLED)) {
            assertEquals(mode, mode.resolve(true))
            assertEquals(mode, mode.resolve(false))
        }
    }

    @Test fun storedValuesMigrateSafely() {
        assertEquals(ThemeMode.GREY, ThemeMode.fromStored("DARK"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored("SYSTEM"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStored("LIGHT"))
        assertEquals(ThemeMode.GREY, ThemeMode.fromStored("GREY"))
        assertEquals(ThemeMode.AMOLED, ThemeMode.fromStored("AMOLED"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored("bogus"))
    }
}
