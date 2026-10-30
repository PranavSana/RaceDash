package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class OpenF1ProgressionTest {
    private val resolver = ProfileIdentityResolver(
        listOf(ProfileIdentity("max_verstappen", "Max Verstappen", "VER"), ProfileIdentity("norris", "Lando Norris", "NOR"),
            ProfileIdentity("ricciardo", "Daniel Ricciardo", "RIC"), ProfileIdentity("lawson", "Liam Lawson", "LAW")),
        listOf(ProfileIdentity("red_bull", "Red Bull"), ProfileIdentity("mclaren", "McLaren"))
    )
    private fun race(round: Int, completed: Boolean = true, year: Int = 2024) = CatalogRace(
        RaceIdentity(year, round), "Race $round", LocalDate.of(year, 1, round),
        CatalogCircuit(null, "Circuit", "", "Country"), RaceCatalogSource.OPENF1, completed,
        meetingKey = round * 100, raceSessionKey = round * 10
    )
    private fun snapshot(round: Int, number: Int, position: Int?, points: Any) = JSONObject()
        .put("session_key", round * 10).put("meeting_key", round * 100).put("driver_number", number)
        .put("position_current", position ?: JSONObject.NULL).put("points_current", points)
        .put("position_start", 9).put("points_start", 999)
    private fun team(round: Int, name: String, position: Int?, points: Any) = JSONObject()
        .put("session_key", round * 10).put("meeting_key", round * 100)
        .put("team_name", name).put("position_current", position ?: JSONObject.NULL)
        .put("points_current", points).put("points_start", 999).put("position_start", 9)
    private fun profile(round: Int, number: Int, name: String) = JSONObject()
        .put("session_key", round * 10).put("meeting_key", round * 100).put("driver_number", number)
        .put("full_name", name).put("team_name", "McLaren").put("name_acronym", name.take(3).uppercase())
    private fun fixture(): MutableMap<String, JSONArray> = mutableMapOf(
        "sessions?year=2024&session_name=Race" to JSONArray("""[
            {"session_key":30,"meeting_key":300,"session_name":"Race","year":2024},
            {"session_key":20,"meeting_key":200,"session_name":"Race","year":2024},
            {"session_key":10,"meeting_key":100,"session_name":"Race","year":2024}
        ]"""),
        "championship_drivers?session_key=10&session_key=20" to JSONArray()
            .put(snapshot(2, 4, 1, "49.50")).put(snapshot(1, 1, 1, "25"))
            .put(snapshot(2, 1, 2, "43")),
        "championship_teams?session_key=10&session_key=20" to JSONArray()
            .put(team(2, "McLaren", 1, "49.50")).put(team(1, "Red Bull Racing", 1, "25"))
            .put(team(2, "Red Bull Racing", 2, "43")),
        "drivers?session_key=10&session_key=20" to JSONArray()
            .put(profile(2, 4, "Lando NORRIS")).put(profile(2, 1, "Max VERSTAPPEN"))
            .put(profile(1, 1, "Max VERSTAPPEN"))
    )
    private suspend fun load(data: Map<String, JSONArray> = fixture(), category: ProgressionCategory = ProgressionCategory.DRIVERS,
                             races: List<CatalogRace> = listOf(race(2), race(1))) =
        loadOpenF1Progression(CatalogSeason(2024, races), category, resolver) { path ->
            requireNotNull(data[path]) { "Unexpected request $path" }
        }

    @Test fun batchesCompletedRoundsUsesCurrentSnapshotAndKeepsExactDecimalText() = runBlocking {
        val requests = mutableListOf<String>()
        val data = fixture()
        val result = loadOpenF1Progression(CatalogSeason(2024, listOf(race(2), race(1))), ProgressionCategory.DRIVERS, resolver) {
            requests += it; requireNotNull(data[it])
        }
        assertEquals(listOf(1, 2), result.rounds.map { it.round })
        assertEquals(listOf("Race 1", "Race 2"), result.rounds.map { it.name })
        assertEquals(listOf("norris", "max_verstappen"), result.series.map { it.identity.id })
        assertEquals("Lando Norris", result.series.first().identity.name)
        assertEquals(listOf("49.50"), result.series.first().points.map { it.points })
        assertEquals(listOf(2), result.series.first().points.map { it.round })
        assertEquals(listOf("25", "43"), result.series.last().points.map { it.points })
        assertEquals(listOf(1, 2), result.series.last().points.map { it.position })
        assertTrue(result.completed)
        assertEquals(listOf("sessions?year=2024&session_name=Race",
            "championship_drivers?session_key=10&session_key=20", "drivers?session_key=10&session_key=20"), requests)
    }

    @Test fun constructorsUseCanonicalIdentityAndOnlyRequestedCategory() = runBlocking {
        val result = load(fixture().also { it.remove("drivers?session_key=10&session_key=20"); it.remove("championship_drivers?session_key=10&session_key=20") }, ProgressionCategory.CONSTRUCTORS)
        assertEquals(ProgressionCategory.CONSTRUCTORS, result.category)
        assertEquals(listOf("mclaren", "red_bull"), result.series.map { it.identity.id })
        assertEquals("49.50", result.series.first().points.single().points)
        assertEquals(listOf(1, 2), result.series.last().points.map { it.round })
    }

    @Test fun uncompletedFutureRaceIsExcludedRegardlessOfResponseDates() = runBlocking {
        val result = load(races = listOf(race(3, completed = false), race(1), race(2)))
        assertFalse(result.completed)
        assertEquals(listOf(1, 2), result.rounds.map { it.round })
    }

    @Test fun noCompletedRaceDoesNotFetchOrInventPoints() = runBlocking {
        val result = loadOpenF1Progression(CatalogSeason(2024, listOf(race(1, false))), ProgressionCategory.CONSTRUCTORS, resolver) {
            error("No completed snapshot to fetch")
        }
        assertTrue(result.rounds.isEmpty()); assertTrue(result.series.isEmpty()); assertFalse(result.completed)
    }

    @Test fun missingCompetitorSnapshotRemainsAGapAndFinalAbsentCompetitorsFollowById() = runBlocking {
        val data = fixture()
        data.getValue("championship_drivers?session_key=10&session_key=20")
            .put(snapshot(1, 3, 2, "-0.50"))
        data.getValue("drivers?session_key=10&session_key=20").put(profile(1, 3, "Daniel RICCIARDO"))
        val result = load(data)
        assertEquals(listOf("norris", "max_verstappen", "ricciardo"), result.series.map { it.identity.id })
        assertEquals(listOf(1), result.series.last().points.map { it.round })
        assertEquals("-0.50", result.series.last().points.single().points)
    }

    @Test fun cumulativeFormerEntrantUsesLastKnownEarlierProfile() = runBlocking {
        val data = fixture()
        data.getValue("championship_drivers?session_key=10&session_key=20").put(snapshot(1, 3, 3, "6")).put(snapshot(2, 3, 3, "6"))
        data.getValue("drivers?session_key=10&session_key=20").put(profile(1, 3, "Daniel RICCIARDO"))
        val result = load(data)
        assertEquals(listOf(1, 2), result.series.single { it.identity.id == "ricciardo" }.points.map { it.round })
    }

    @Test fun perRoundProfilesDoNotJoinDifferentPeopleByReusedNumber() = runBlocking {
        val data = fixture()
        data.getValue("championship_drivers?session_key=10&session_key=20").put(snapshot(1, 3, 3, "6")).put(snapshot(2, 3, 3, "2"))
        data.getValue("drivers?session_key=10&session_key=20")
            .put(profile(2, 3, "Liam LAWSON")).put(profile(1, 3, "Daniel RICCIARDO"))
        val result = load(data)
        assertEquals(listOf(1), result.series.single { it.identity.id == "ricciardo" }.points.map { it.round })
        assertEquals(listOf(2), result.series.single { it.identity.id == "lawson" }.points.map { it.round })
    }

    @Test fun futureProfileCannotProvideAnEarlierIdentity() = runBlocking {
        val data = fixture()
        data.getValue("championship_drivers?session_key=10&session_key=20").put(snapshot(1, 3, 3, "6"))
        data.getValue("drivers?session_key=10&session_key=20").put(profile(2, 3, "Daniel RICCIARDO"))
        assertFails { load(data) }
    }

    @Test fun officialTiesAndMissingPositionsArePreservedWithoutReranking() = runBlocking {
        val data = fixture()
        val rows = data.getValue("championship_drivers?session_key=10&session_key=20")
        rows.getJSONObject(0).put("position_current", 2)
        rows.getJSONObject(1).remove("position_current")
        val result = load(data)
        assertEquals(listOf(2, 2), result.series.map { it.points.last().position })
        assertNull(result.series.single { it.identity.id == "max_verstappen" }.points.first().position)
    }

    @Test fun missingMalformedForeignAndDuplicateRowsFailInsteadOfProducingZeroOrWrongIdentity() = runBlocking {
        val snapshots = "championship_drivers?session_key=10&session_key=20"
        val profiles = "drivers?session_key=10&session_key=20"
        val sessions = "sessions?year=2024&session_name=Race"
        listOf<(MutableMap<String, JSONArray>) -> Unit>(
            { it[snapshots] = JSONArray() },
            { it.getValue(snapshots).remove(1) },
            { it.getValue(snapshots).getJSONObject(0).remove("points_current") },
            { it.getValue(snapshots).getJSONObject(0).put("points_current", "NaN") },
            { it.getValue(snapshots).getJSONObject(0).put("points_current", JSONObject.NULL) },
            { it.getValue(snapshots).getJSONObject(0).put("position_current", 0) },
            { it.getValue(snapshots).getJSONObject(0).put("position_current", "1.5") },
            { it.getValue(snapshots).getJSONObject(0).put("driver_number", 999) },
            { it.getValue(snapshots).getJSONObject(0).put("session_key", 30) },
            { it.getValue(snapshots).getJSONObject(0).put("meeting_key", 100) },
            { it.getValue(snapshots).let { rows -> rows.put(JSONObject(rows.getJSONObject(0).toString())) } },
            { it.getValue(profiles).getJSONObject(0).put("meeting_key", 100) },
            { it.getValue(profiles).getJSONObject(0).put("session_key", 30) },
            { it.getValue(profiles).getJSONObject(0).put("full_name", " ") },
            { it.getValue(profiles).remove(2) },
            { it.getValue(profiles).let { rows -> rows.put(JSONObject(rows.getJSONObject(0).toString())) } },
            { it.getValue(sessions).getJSONObject(1).put("is_cancelled", true) },
            { it.getValue(sessions).getJSONObject(1).put("year", 2025) },
            { it.getValue(sessions).getJSONObject(1).put("session_key", 21) },
            { it.getValue(sessions).let { rows -> rows.put(JSONObject(rows.getJSONObject(1).toString()).put("session_key", 21)) } }
        ).forEachIndexed { index, mutate ->
            assertFails("Malformed fixture $index") { load(fixture().also(mutate)) }
        }
    }

    @Test fun duplicateCanonicalConstructorsFailEvenWhenApiNamesDiffer() = runBlocking {
        val data = fixture()
        data.getValue("championship_teams?session_key=10&session_key=20").put(team(2, "Red Bull", 3, "12"))
        assertFails { load(data, ProgressionCategory.CONSTRUCTORS) }
    }

    @Test fun malformedCalendarFailsBeforeAnyNetwork() = runBlocking {
        listOf(CatalogSeason(2024, listOf(race(1), race(1))), CatalogSeason(2024, listOf(race(1, year = 2025))))
            .forEach { season ->
                assertFails { loadOpenF1Progression(season, ProgressionCategory.DRIVERS, resolver) { error("Invalid calendar must not fetch") } }
            }
    }

    private suspend fun assertFails(message: String = "Invalid progression must fail", block: suspend () -> Unit) {
        try { block(); fail(message) } catch (error: Exception) {
            assertTrue("$message: $error", error is IllegalArgumentException || error is org.json.JSONException)
        }
    }
}
