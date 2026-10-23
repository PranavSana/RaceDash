package com.sana.racedash

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.sana.racedash.ui.theme.getTeamColorById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QaPresentationTest {
    @Test fun compoundLabelsMeetNormalTextContrast() {
        for (compound in listOf("SOFT", "medium", "HARD", "INTERMEDIATE", "WET", "UNKNOWN")) {
            val bg = compoundColor(compound).luminance()
            val fg = compoundForeground(compound).luminance()
            assertTrue(compound, (maxOf(bg, fg) + .05f) / (minOf(bg, fg) + .05f) >= 4.5f)
        }
        assertEquals(Color.Black, compoundForeground("MEDIUM"))
    }

    @Test fun constructorChipsResolveNamesAndSponsoredAliases() {
        assertEquals(Color(0xFF27F4D2), getTeamColorById(teamNameToConstructorId("Mercedes")))
        for ((name, id) in listOf("Cadillac" to "cadillac", "Cadillac Formula 1 Team" to "cadillac", "Audi F1 Team" to "audi", "Haas F1 Team" to "haas", "Racing Bulls" to "rb")) {
            assertEquals(id, teamNameToConstructorId(name))
            assertEquals(getTeamColorById(id), getTeamColorById(teamNameToConstructorId(name)))
        }
    }
}
