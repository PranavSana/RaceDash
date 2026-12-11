package com.sana.racedash

import com.sana.racedash.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

class RaceCatalogTest {
    private val assets = File("src/main/assets/historical")
    private fun manifest() = JSONObject(File(assets, "seasons.json").readText(Charsets.UTF_8))
    private fun archive(year: Int) = JSONObject(File(assets, "$year.json").readText(Charsets.UTF_8))

    @Test fun raceIdentityUsesCanonicalZeroPaddedRoundAcrossSourceBoundaries() {
        listOf("1950-01-gp", "2022-22-gp", "2023-01-gp", "2026-09-gp", "2026-10-gp", "2026-100-gp").forEach { id ->
            val parsed = requireNotNull(RaceIdentity.parse(id))
            assertEquals(id, parsed.id)
        }
        assertEquals("1950-01-gp", RaceIdentity(1950, 1).id)
        assertEquals("2026-09-gp", RaceIdentity(FirebaseRepository.ACTIVE_SEASON, 9).id)
    }

    @Test fun invalidAndNoncanonicalRaceIdentitiesAreRejected() {
        listOf("", "1949-01-gp", "2022-00-gp", "2022-1-gp", "2022-001-gp", "2022--1-gp", "2022-01-sprint",
            "2022-01-GP", " 2022-01-gp", "2022-01-gp ", "2022-01-gp/", "2022-01-gp\n", "２０２２-01-gp").forEach {
            assertNull(it, RaceIdentity.parse(it))
        }
        assertThrows(IllegalArgumentException::class.java) { RaceIdentity(1949, 1) }
        assertThrows(IllegalArgumentException::class.java) { RaceIdentity(2022, 0) }
        assertThrows(IllegalArgumentException::class.java) { RaceIdentity(2022, -1) }
    }

    @Test fun manifestCutoffRoutesArchiveOpenF1AndAuthoritativeActiveSeason() {
        val source = manifest()
        val active = FirebaseRepository.ACTIVE_SEASON
        listOf(1950, 1998, 2022).forEach { assertEquals(RaceCatalogSource.KAGGLE_LEGACY, raceCatalogSource(it, active, source.getInt("legacyLastSeason"))) }
        listOf(2023, active - 1).forEach { assertEquals(RaceCatalogSource.OPENF1, raceCatalogSource(it, active, source.getInt("legacyLastSeason"))) }
        assertEquals(RaceCatalogSource.BFF, raceCatalogSource(active, active, source.getInt("legacyLastSeason")))
        assertThrows(IllegalArgumentException::class.java) { raceCatalogSource(1949, active, source.getInt("legacyLastSeason")) }
        assertThrows(IllegalArgumentException::class.java) { raceCatalogSource(active + 1, active, source.getInt("legacyLastSeason")) }
    }

    @Test fun representativeBundledSeasonsParseRealMetadataClassificationsAndUnicode() {
        data class Expected(val year: Int, val count: Int, val name: String, val date: String, val winner: String, val code: String?)
        listOf(Expected(1950, 7, "British Grand Prix", "1950-05-13", "Nino Farina", "Farina"),
            Expected(1998, 16, "Australian Grand Prix", "1998-03-08", "Mika Häkkinen", "Häkkinen"),
            Expected(2022, 22, "Bahrain Grand Prix", "2022-03-20", "Charles Leclerc", "LEC")).forEach { expected ->
            val season = parseLegacySeason(expected.year, manifest(), archive(expected.year))
            assertEquals(expected.count, season.races.size)
            val race = season.races.first()
            assertEquals(expected.name, race.name)
            assertEquals(LocalDate.parse(expected.date), race.date)
            assertEquals(RaceCatalogSource.KAGGLE_LEGACY, race.source)
            assertTrue(race.completed)
            assertTrue(race.circuit.name.isNotBlank())
            assertNotNull(race.sourceRaceId)
            val results = season.classification.getValue(race.id)
            assertEquals(expected.winner, results.first().driverName)
            assertEquals(1, results.first().position)
            assertEquals(expected.code, race.winnerCode)
            assertEquals(results.map { it.positionOrder }.sorted(), results.map { it.positionOrder })
            assertTrue(season.classification.values.flatten().any { row -> row.driverName.any { it.code > 127 } })
            assertFalse(season.toString().contains("\\N"))
        }
    }

    @Test fun legacyMissingOptionalValuesStayNullAndClassificationOrderIsNormalized() {
        val source = manifest()
        val data = archive(1950)
        val rows = data.getJSONArray("races").getJSONObject(0).getJSONArray("classification")
        val fields = source.getJSONArray("resultFields")
        val fieldIndexes = (0 until fields.length()).associate { fields.getString(it) to it }
        rows.getJSONArray(0).put(fieldIndexes.getValue("driverCode"), "\\N")
        rows.getJSONArray(0).put(fieldIndexes.getValue("fastestLapTime"), "null")
        rows.getJSONArray(0).put(fieldIndexes.getValue("fastestLapSpeed"), " ")
        val first = rows.getJSONArray(0)
        rows.put(0, rows.getJSONArray(1))
        rows.put(1, first)
        val result = parseLegacySeason(1950, source, data).classification.getValue("1950-01-gp").first()
        assertEquals("Nino Farina", result.driverName)
        assertNull(result.driverCode)
        assertNull(result.fastestLap)
        assertNull(result.fastestLapTime)
        assertNull(result.fastestLapSpeed)
    }

    @Test fun malformedArchiveSchemaIdentityAndIncompleteRacesAreRejected() {
        val source = manifest()
        assertThrows(IllegalArgumentException::class.java) { parseLegacySeason(1949, source, archive(1950)) }
        assertThrows(IllegalArgumentException::class.java) { parseLegacySeason(1950, source, archive(1950).put("season", 1951)) }
        assertThrows(IllegalArgumentException::class.java) { parseLegacySeason(1950, source, archive(1950).put("schemaVersion", 2)) }
        listOf("id" to "1950-99-gp", "completed" to false, "sessionKind" to "sprint").forEach { (key, value) ->
            val data = archive(1950)
            data.getJSONArray("races").getJSONObject(0).put(key, value)
            assertThrows(IllegalArgumentException::class.java) { parseLegacySeason(1950, source, data) }
        }
    }
}
