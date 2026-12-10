package com.sana.racedash.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class EraPlateTest {
    @Test fun selectsDecadeAndClampsAtBothEnds() {
        assertEquals(EraPlate.E1950S, EraPlate.forSeason(1949))
        assertEquals(EraPlate.E1950S, EraPlate.forSeason(1950))
        assertEquals(EraPlate.E1950S, EraPlate.forSeason(1959))
        assertEquals(EraPlate.E1960S, EraPlate.forSeason(1960))
        assertEquals(EraPlate.E2020S, EraPlate.forSeason(2026))
        assertEquals(EraPlate.E2020S, EraPlate.forSeason(2031))
    }
}
