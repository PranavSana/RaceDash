package com.sana.racedash

import org.junit.Assert.*
import org.junit.Test

class TeamLogoPresentationTest {
    @Test fun everyCurrentTeamHasExactlyOneOpticalPresentation() {
        val ids = ConstructorBrand.current.map { it.id }.toSet()
        assertEquals(11, ids.size)
        assertEquals(ids, TeamLogoPresentation.current.keys)
        get2026Teams().forEach { team ->
            assertNotNull(team.id, TeamLogoPresentation.current[ConstructorBrand.resolve(team.id).id])
        }
    }

    @Test fun scalesCannotOverflowOrCollapseTheExistingFrames() {
        TeamLogoPresentation.current.forEach { (id, presentation) ->
            assertTrue(id, presentation.scale.isFinite() && presentation.scale in .7f..1f)
            assertTrue(id, presentation.horizontalBias.isFinite() && presentation.horizontalBias in -1f..1f)
            assertEquals("$id must retain the common trailing artwork anchor", 1f, presentation.horizontalBias, 0f)
        }
    }

    @Test fun mercedesRetainsPositiveLightAndNegativeDarkArtwork() {
        val mercedes = TeamLogoPresentation.current.getValue("mercedes")
        assertEquals(R.drawable.team_logo_mercedes_color, mercedes.artwork(dark = false))
        assertEquals(R.drawable.team_logo_mercedes_dark, mercedes.artwork(dark = true))
        assertNotEquals(mercedes.lightLogo, mercedes.darkLogo)
    }

    @Test fun everyTeamHasBothVariantsAndNeutralMarksKeepTheirContrastVariants() {
        TeamLogoPresentation.current.forEach { (id, presentation) ->
            assertTrue(id, presentation.artwork(false) != 0 && presentation.artwork(true) != 0)
            if (id in setOf("mercedes", "aston_martin", "audi", "cadillac")) {
                assertNotEquals(id, presentation.artwork(false), presentation.artwork(true))
            } else {
                assertEquals(id, presentation.artwork(false), presentation.artwork(true))
            }
        }
    }

    @Test fun thinLockupsAndCrestsStayLargerThanDenseSymbols() {
        for (id in listOf("mercedes", "ferrari", "aston_martin", "audi", "cadillac")) {
            assertEquals(id, 1f, TeamLogoPresentation.current.getValue(id).scale, 0f)
        }
        for (id in listOf("rb", "williams", "red_bull_racing", "mclaren", "haas")) {
            assertTrue(id, TeamLogoPresentation.current.getValue(id).scale < 1f)
        }
    }
}
