package com.sana.racedash

import android.view.HapticFeedbackConstants as H
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.sana.racedash.ui.components.RDHaptic
import com.sana.racedash.ui.components.hapticForSelection
import com.sana.racedash.ui.components.rdHapticConstant
import com.sana.racedash.ui.components.shouldPerformHaptic
import org.junit.Assert.*
import org.junit.Test

class RDHapticsTest {
    @Test fun tickUsesSegmentTickWhereAvailableAndClockTickBefore() {
        assertEquals(H.SEGMENT_TICK, rdHapticConstant(RDHaptic.Tick, 34))
        assertEquals(H.CLOCK_TICK, rdHapticConstant(RDHaptic.Tick, 33))
        assertEquals(H.CLOCK_TICK, rdHapticConstant(RDHaptic.Tick, 24))
    }

    @Test fun clickIsAStandardVirtualKeyPressOnEveryVersion() {
        listOf(24, 30, 34, 36).forEach { assertEquals(H.VIRTUAL_KEY, rdHapticConstant(RDHaptic.Click, it)) }
    }

    @Test fun snapUsesToggleOnOffOnAndroid14AndAContextClickBefore() {
        assertEquals(H.TOGGLE_ON, rdHapticConstant(RDHaptic.SnapOn, 34))
        assertEquals(H.TOGGLE_OFF, rdHapticConstant(RDHaptic.SnapOff, 34))
        assertEquals(H.CONTEXT_CLICK, rdHapticConstant(RDHaptic.SnapOn, 33))
        assertEquals(H.CONTEXT_CLICK, rdHapticConstant(RDHaptic.SnapOff, 24))
        assertEquals(RDHaptic.SnapOn, RDHaptic.snap(true))
        assertEquals(RDHaptic.SnapOff, RDHaptic.snap(false))
    }

    @Test fun confirmAndRejectUseTheirSystemConstantsFromAndroid11() {
        assertEquals(H.CONFIRM, rdHapticConstant(RDHaptic.Confirm, 30))
        assertEquals(H.REJECT, rdHapticConstant(RDHaptic.Reject, 30))
        assertEquals(H.CONTEXT_CLICK, rdHapticConstant(RDHaptic.Confirm, 29))
        assertEquals(H.LONG_PRESS, rdHapticConstant(RDHaptic.Reject, 29))
    }

    @Test fun everyEventMapsOnEveryVersionAndTheLanguageStaysDistinct() {
        for (sdk in listOf(24, 29, 30, 33, 34, 36)) RDHaptic.entries.forEach { rdHapticConstant(it, sdk) }
        // On a current device Tick, Click and the two Snaps are four different system effects.
        val modern = listOf(RDHaptic.Tick, RDHaptic.Click, RDHaptic.SnapOn, RDHaptic.SnapOff).map { rdHapticConstant(it, 36) }
        assertEquals(4, modern.distinct().size)
    }

    @Test fun appSwitchGatesEverythingExceptTheHapticsOnConfirmation() {
        assertTrue(shouldPerformHaptic(appEnabled = true, ignoreAppSetting = false))
        assertFalse(shouldPerformHaptic(appEnabled = false, ignoreAppSetting = false))
        assertTrue(shouldPerformHaptic(appEnabled = false, ignoreAppSetting = true))
    }

    @Test fun reTappingTheSelectedItemIsSilent() {
        assertNull(hapticForSelection(alreadySelected = true))
        assertEquals(RDHaptic.Tick, hapticForSelection(alreadySelected = false))
    }

    @Test fun hapticsDefaultsOnAndMissingKeyNeedsNoMigration() {
        val settings = userSettingsFrom(emptyPreferences())
        assertTrue(settings.haptics)
        assertTrue(UserSettings().haptics)
    }

    @Test fun storedHapticsValueIsHonouredWithoutDisturbingOtherSettings() {
        val off = userSettingsFrom(mutablePreferencesOf(SettingsPreferences.HAPTICS to false, SettingsPreferences.SPOILER_FREE to true))
        assertFalse(off.haptics)
        assertTrue(off.spoilerFree)
        assertTrue(userSettingsFrom(mutablePreferencesOf(SettingsPreferences.HAPTICS to true)).haptics)
        assertTrue(userSettingsFrom(mutablePreferencesOf(SettingsPreferences.SPOILER_FREE to true)).haptics)
    }
}
