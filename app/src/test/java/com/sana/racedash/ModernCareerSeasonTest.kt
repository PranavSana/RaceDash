package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class ModernCareerSeasonTest {
    private val resolver = ProfileIdentityResolver(
        listOf(ProfileIdentity("max_verstappen", "Max Verstappen", "VER"),
            ProfileIdentity("norris", "Lando Norris", "NOR"), ProfileIdentity("ricciardo", "Daniel Ricciardo", "RIC")),
        listOf(ProfileIdentity("red_bull", "Red Bull"), ProfileIdentity("mclaren", "McLaren"),
            ProfileIdentity("alfa", "Alfa Romeo"), ProfileIdentity("alphatauri", "AlphaTauri")))

    private fun race(round: Int, year: Int = 2024) = CatalogRace(
        RaceIdentity(year, round), "Race $round", LocalDate.of(year, 1, round),
        CatalogCircuit(null, "Circuit", "", "Country"), RaceCatalogSource.OPENF1, true,
        meetingKey = round * 100, raceSessionKey = round * 10)

    private fun season() = CatalogSeason(2024, listOf(race(2), race(1)))
    private fun standings() = SeasonChampionship(2024, true, listOf(
        ChampionshipStanding("openf1-driver:1", 1, "Max VERSTAPPEN", points = "-2.5"),
        ChampionshipStanding("openf1-driver:4", 2, "Lando NORRIS", points = "100.5"),
        ChampionshipStanding("openf1-driver:81", 3, "Oscar PIASTRI", points = "50"),
        ChampionshipStanding("openf1-driver:3", 4, "Daniel RICCIARDO", points = "0"),
        ChampionshipStanding("openf1-driver:30", 5, "Liam LAWSON", points = "1")
    ), listOf(
        ChampionshipStanding("openf1-team:red bull racing", 1, "Red Bull Racing", points = "98"),
        ChampionshipStanding("openf1-team:mclaren", 2, "McLaren", points = "50"),
        ChampionshipStanding("openf1-team:alfa romeo", 3, "Alfa Romeo", points = "0"),
        ChampionshipStanding("openf1-team:alphatauri", 4, "AlphaTauri", points = "1")
    ), snapshotRound = 2)

    private fun profile(session: Int, number: Int, name: String, team: String) = JSONObject()
        .put("session_key", session).put("meeting_key", session * 10).put("driver_number", number)
        .put("full_name", name).put("team_name", team)

    private fun result(session: Int, meeting: Int, number: Int, position: Int, dns: Boolean = false, dsq: Boolean = false) = JSONObject()
        .put("session_key", session).put("meeting_key", meeting).put("driver_number", number)
        .put("position", position).put("dns", dns).put("dsq", dsq).put("dnf", false).put("points", 999)

    private fun fixture() = mutableMapOf(
        "drivers?session_key=10&session_key=20" to JSONArray()
            .put(profile(10, 1, "Max VERSTAPPEN", "Red Bull Racing"))
            .put(profile(10, 4, "Lando NORRIS", "McLaren"))
            .put(profile(10, 81, "Oscar PIASTRI", "McLaren"))
            .put(profile(10, 3, "Daniel RICCIARDO", "Alfa Romeo"))
            .put(profile(20, 1, "Max Verstappen", "Red Bull Racing"))
            .put(profile(20, 4, "Lando Norris", "Red Bull Racing"))
            .put(profile(20, 81, "Oscar Piastri", "McLaren"))
            .put(profile(20, 3, "Liam LAWSON", "AlphaTauri")),
        "session_result?session_key=10&session_key=20" to JSONArray()
            .put(result(10, 100, 1, 1)).put(result(10, 100, 4, 2)).put(result(10, 100, 81, 3))
            .put(result(10, 100, 3, 1, dns = true)).put(result(20, 200, 1, 2))
            .put(result(20, 200, 4, 1)).put(result(20, 200, 81, 1, dsq = true)).put(result(20, 200, 3, 3)),
        "sessions?year=2024&session_name=Qualifying" to JSONArray("""[
            {"session_key":11,"meeting_key":100,"session_name":"Qualifying","year":2024},
            {"session_key":21,"meeting_key":200,"session_name":"Qualifying","year":2024},
            {"session_key":12,"meeting_key":100,"session_name":"Sprint Qualifying","year":2024}
        ]"""),
        "session_result?session_key=11&session_key=21" to JSONArray()
            .put(result(11, 100, 81, 1)).put(result(11, 100, 1, 2)).put(result(11, 100, 4, 3))
            .put(result(11, 100, 3, 1, dns = true)).put(result(21, 200, 1, 1))
            .put(result(21, 200, 4, 2)).put(result(21, 200, 81, 1, dsq = true)).put(result(21, 200, 3, 3))
    )

    private suspend fun load(data: Map<String, JSONArray> = fixture()) =
        loadModernCareerSeason(season(), standings(), resolver) { path -> requireNotNull(data[path]) { "Unexpected request: $path" } }

    @Test fun completedSeasonUsesCanonicalPeopleFinalStandingsAndGpOnlyResultRecords() = runBlocking {
        val actual = load()
        assertNull(actual.message)
        assertEquals(listOf("max_verstappen", "norris", "modern-oscar-piastri", "ricciardo", "modern-liam-lawson"), actual.drivers.keys.toList())
        val max = actual.drivers.getValue("max_verstappen")
        assertEquals(1, max.position)
        assertEquals("-2.5", max.points)
        assertEquals(1, max.wins)
        assertEquals(2, max.podiums)
        assertEquals(1, max.qualifyingFirsts)
        assertEquals(2, max.entries)
        assertEquals("openf1", max.source)
        assertTrue(max.completed)
        assertEquals(listOf("mclaren", "red_bull"), actual.drivers.getValue("norris").teams.map { it.id })
        assertEquals(0, actual.drivers.getValue("ricciardo").wins)
        assertEquals(1, actual.drivers.getValue("ricciardo").entries)
        assertEquals(0, actual.drivers.getValue("modern-oscar-piastri").wins)
        assertEquals(1, actual.drivers.getValue("modern-oscar-piastri").qualifyingFirsts)
        assertEquals(1, actual.drivers.getValue("modern-liam-lawson").entries)
        val redBull = actual.constructors.getValue("red_bull")
        assertEquals("98", redBull.points)
        assertEquals(2, redBull.wins)
        assertEquals(3, redBull.podiums)
        assertEquals(2, redBull.entries)
        assertEquals(listOf("max_verstappen", "norris"), redBull.drivers.map { it.id })
        assertEquals("Max Verstappen", actual.driverIdentities.getValue("max_verstappen").name)
        assertEquals("Red Bull", actual.constructorIdentities.getValue("red_bull").name)
    }

    @Test fun constructorWinsCountGpOnceEvenWhenMultipleCarsHaveWinningClassification() = runBlocking {
        val data = fixture()
        data.getValue("session_result?session_key=10&session_key=20").getJSONObject(4).put("position", 1)
        assertEquals(2, load(data).constructors.getValue("red_bull").wins)
    }

    @Test fun constructorEntriesCountGrandPrixWithAnyResultRecordWhileDriverEntriesIncludeDnsAndDsq() = runBlocking {
        val actual = load()
        assertEquals(2, actual.constructors.getValue("red_bull").entries)
        assertEquals(2, actual.constructors.getValue("mclaren").entries)
        assertEquals(1, actual.constructors.getValue("alfa").entries)
        assertEquals(1, actual.drivers.getValue("ricciardo").entries)
        assertEquals(2, actual.drivers.getValue("modern-oscar-piastri").entries)
    }

    @Test fun incompleteOrForeignGpResultsPreserveFinalStandingsWithUnknownMetrics() = runBlocking {
        listOf<(JSONArray) -> Unit>(
            { it.remove(0) },
            { while (it.length() > 4) it.remove(4) },
            { it.getJSONObject(0).put("meeting_key", 999) },
            { it.getJSONObject(0).put("session_key", 99) },
            { it.getJSONObject(0).put("driver_number", 99) },
            { it.put(JSONObject(it.getJSONObject(0).toString())) }
        ).forEach { mutate ->
            val data = fixture()
            mutate(data.getValue("session_result?session_key=10&session_key=20"))
            val actual = load(data)
            assertEquals("-2.5", actual.drivers.getValue("max_verstappen").points)
            assertEquals(1, actual.drivers.getValue("max_verstappen").position)
            assertTrue(actual.drivers.values.all { it.wins == null && it.podiums == null && it.entries == null })
            assertTrue(actual.constructors.values.all { it.wins == null && it.podiums == null && it.entries == null })
            assertNotNull(actual.message)
        }
    }

    @Test fun incompleteQualifyingCoverageStaysUnknownWithoutErasingGpMetrics() = runBlocking {
        listOf<(MutableMap<String, JSONArray>) -> Unit>(
            { it.getValue("sessions?year=2024&session_name=Qualifying").remove(1) },
            { it.getValue("sessions?year=2024&session_name=Qualifying").getJSONObject(1).put("is_cancelled", true) },
            { it.getValue("sessions?year=2024&session_name=Qualifying").getJSONObject(1).put("session_name", "Sprint Qualifying") },
            { it.getValue("session_result?session_key=11&session_key=21").remove(0) },
            { it.getValue("session_result?session_key=11&session_key=21").getJSONObject(0).put("meeting_key", 200) },
            { it.getValue("session_result?session_key=11&session_key=21").getJSONObject(0).put("driver_number", 99) },
            { it["session_result?session_key=11&session_key=21"] = JSONArray() }
        ).forEach { mutate ->
            val data = fixture()
            mutate(data)
            val actual = load(data)
            assertEquals(1, actual.drivers.getValue("max_verstappen").wins)
            assertTrue(actual.drivers.values.all { it.qualifyingFirsts == null })
            assertTrue(actual.constructors.values.all { it.qualifyingFirsts == null })
            assertNotNull(actual.message)
        }
    }

    @Test fun unavailableEndpointKeepsStandingsAndDoesNotCacheFalseZero() = runBlocking {
        val data = fixture()
        val first = loadModernCareerSeason(season(), standings(), resolver) { path ->
            if (path.startsWith("session_result?session_key=10")) throw IOException("Beta unavailable")
            data.getValue(path)
        }
        assertNull(first.drivers.getValue("max_verstappen").wins)
        assertEquals("-2.5", first.drivers.getValue("max_verstappen").points)
        assertNotNull(first.message)
        assertEquals(1, load(data).drivers.getValue("max_verstappen").wins)
    }

    @Test fun malformedOrIncompleteProfilesCannotJoinResultsToWrongPeople() = runBlocking {
        listOf<(JSONArray) -> Unit>(
            { it.remove(0) },
            { it.getJSONObject(0).put("meeting_key", 999) },
            { it.getJSONObject(0).put("full_name", " ") },
            { it.getJSONObject(0).put("team_name", " ") },
            { it.put(JSONObject(it.getJSONObject(0).toString())) }
        ).forEach { mutate ->
            val data = fixture()
            mutate(data.getValue("drivers?session_key=10&session_key=20"))
            val actual = load(data)
            assertEquals(5, actual.drivers.size)
            assertTrue(actual.drivers.values.all { it.wins == null && it.entries == null && it.qualifyingFirsts == null })
            assertNotNull(actual.message)
        }
    }

    @Test fun cancellationAlwaysPropagates() = runBlocking {
        val data = fixture()
        data.keys.forEach { cancelledPath ->
            try {
                loadModernCareerSeason(season(), standings(), resolver) { path ->
                    if (path == cancelledPath) throw CancellationException("cancel")
                    data.getValue(path)
                }
                fail("Cancellation swallowed for $cancelledPath")
            } catch (_: CancellationException) { }
        }
    }

    @Test fun currentOrIncompleteSeasonsNeverFetchCareerData() = runBlocking {
        listOf(
            season().copy(season = FirebaseRepository.ACTIVE_SEASON),
            season().copy(season = 2022),
            season().copy(races = listOf(race(1).copy(completed = false)))
        ).forEach { invalid ->
            try {
                loadModernCareerSeason(invalid, standings(), resolver) { error("Unexpected fetch") }
                fail("Invalid career season accepted")
            } catch (_: IllegalArgumentException) { }
        }
    }
}
