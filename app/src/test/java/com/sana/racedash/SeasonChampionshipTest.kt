package com.sana.racedash

import com.sana.racedash.data.*
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SeasonChampionshipTest {
    private fun archive(year: Int = 1957) = JSONObject("""{
      "season":$year,"races":[{"sourceRaceId":99,"round":8}],
      "championship":{"schemaVersion":1,"finalRaceId":99,"round":8,"constructorsContested":${year >= 1958},
       "drivers":[{"id":"fangio","position":1,"name":"Juan Manuel Fangio","code":null,"team":"Maserati","points":"40","wins":4},
                  {"id":"moss","position":2,"name":"Stirling Moss","points":"25.5","wins":3}],
       "constructors":${if (year >= 1958) """[{"id":"vanwall","position":1,"name":"Vanwall","points":"48","wins":6}]""" else "[]"}}}""")

    @Test fun completedValidatedSnapshotDerivesChampionAndPreservesDecimals() {
        val state = parseLegacyChampionship(1957, archive())
        assertTrue(state.completed)
        assertEquals("Juan Manuel Fangio", state.driverChampion?.name)
        assertEquals("25.5", state.drivers[1].points)
        assertEquals(4, state.driverChampion?.wins)
        assertEquals(8, state.snapshotRound)
        assertNull(state.driverChampion?.code)
    }

    @Test fun constructorsNotContestedIsIntentionalUntil1958() {
        val early = parseLegacyChampionship(1957, archive())
        assertFalse(early.constructorsContested)
        assertTrue(early.constructors.isEmpty())
        assertNull(early.constructorChampion)
        val first = parseLegacyChampionship(1958, archive(1958))
        assertTrue(first.constructorsContested)
        assertEquals("Vanwall", first.constructorChampion?.name)
    }

    @Test fun bundledBoundarySeasonsResolveValidatedChampionsOffline() {
        for ((year, driver, constructor) in listOf(
            Triple(1950, "Nino Farina", null), Triple(1957, "Juan Fangio", null), Triple(1958, "Mike Hawthorn", "Vanwall"),
            Triple(1993, "Alain Prost", "Williams"), Triple(2013, "Sebastian Vettel", "Red Bull"), Triple(2022, "Max Verstappen", "Red Bull"))) {
            val state = parseLegacyChampionship(year, JSONObject(File("src/main/assets/historical/$year.json").readText(Charsets.UTF_8)))
            assertEquals(driver, state.driverChampion?.name)
            assertEquals(constructor, state.constructorChampion?.name)
            assertEquals(year >= 1958, state.constructorsContested)
        }
    }

    @Test fun tiedNonChampionRanksAcceptedByGeneratorRemainReadable() {
        val input = archive()
        val rows = input.getJSONObject("championship").getJSONArray("drivers")
        rows.put(JSONObject("""{"id":"third","position":2,"name":"Third Driver","points":"25.5","wins":0}"""))
        val state = parseLegacyChampionship(1957, input)
        assertEquals(listOf(1, 2, 2), state.drivers.map { it.position })
        assertEquals("Juan Manuel Fangio", state.driverChampion?.name)
    }

    @Test fun ongoingLeaderIsNeverWorldChampion() {
        val final = parseLegacyChampionship(1958, archive(1958))
        val ongoing = final.copy(completed = false)
        assertNull(ongoing.driverChampion)
        assertNull(ongoing.constructorChampion)
        assertEquals("Juan Manuel Fangio", ongoing.drivers.first().name)
    }

    @Test fun earlierRaceOrOutsideArchiveBoundaryCannotSupplyFinalChampion() {
        val wrongRound = archive().apply { getJSONObject("championship").put("round", 7) }
        val wrongRace = archive().apply { getJSONObject("championship").put("finalRaceId", 98) }
        listOf(wrongRound, wrongRace).forEach { input ->
            assertThrows(IllegalArgumentException::class.java) { parseLegacyChampionship(1957, input) }
        }
        assertThrows(IllegalArgumentException::class.java) { parseLegacyChampionship(2023, archive(2023)) }
    }

    @Test fun malformedStandingsCannotInventChampion() {
        for ((field, value) in listOf("position" to 0, "points" to "NaN", "id" to "", "name" to "", "wins" to -1)) {
            val input = archive()
            input.getJSONObject("championship").getJSONArray("drivers").getJSONObject(0).put(field, value)
            assertThrows("$field", IllegalArgumentException::class.java) { parseLegacyChampionship(1957, input) }
        }
        val input = archive()
        val rows = input.getJSONObject("championship").getJSONArray("drivers")
        rows.getJSONObject(1).put("position", 1)
        assertThrows(IllegalArgumentException::class.java) { parseLegacyChampionship(1957, input) }
        val missingConstructor = archive(1958).apply { getJSONObject("championship").getJSONArray("constructors").remove(0) }
        assertThrows(IllegalArgumentException::class.java) { parseLegacyChampionship(1958, missingConstructor) }
    }
}
