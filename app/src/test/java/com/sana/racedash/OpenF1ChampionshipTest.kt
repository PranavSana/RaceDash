package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class OpenF1ChampionshipTest {
    private fun race(round: Int, completed: Boolean = true, key: Int? = round * 10, year: Int = 2024) = CatalogRace(
        RaceIdentity(year, round), "Race $round", LocalDate.of(year, 1, round),
        CatalogCircuit(null, "Circuit", "", "Country"), RaceCatalogSource.OPENF1, completed,
        meetingKey = round * 100, raceSessionKey = key
    )

    private fun sessions() = JSONArray("""[
        {"session_key":10,"meeting_key":100,"session_name":"Race","year":2024},
        {"session_key":20,"meeting_key":200,"session_name":"Race","year":2024},
        {"session_key":30,"meeting_key":300,"session_name":"Race","year":2024}
    ]""")

    private fun driver(number: Int, position: Int, points: Any) = JSONObject()
        .put("driver_number", number).put("position_current", position).put("points_current", points)
        .put("position_start", position + 1).put("points_start", 0).put("session_key", 20).put("meeting_key", 200)

    private fun team(name: String, position: Int, points: Any) = JSONObject()
        .put("team_name", name).put("position_current", position).put("points_current", points)
        .put("position_start", position + 1).put("points_start", 0).put("session_key", 20).put("meeting_key", 200)

    private fun profiles(session: Int = 20, meeting: Int = 200) = JSONArray("""[
        {"driver_number":1,"full_name":"Max VERSTAPPEN","name_acronym":"VER","team_name":"Red Bull Racing","session_key":$session,"meeting_key":$meeting},
        {"driver_number":4,"full_name":"Lando NORRIS","name_acronym":"NOR","team_name":"McLaren","session_key":$session,"meeting_key":$meeting}
    ]""")

    private fun seasonProfiles(): JSONArray = JSONArray().also { all ->
        listOf(profiles(10, 100), profiles()).forEach { rows ->
            repeat(rows.length()) { all.put(rows.getJSONObject(it)) }
        }
    }

    private fun fixture(): MutableMap<String, JSONArray> = mutableMapOf(
        "sessions?year=2024&session_name=Race" to sessions(),
        "championship_drivers?session_key=20" to JSONArray().put(driver(4, 2, "99.50")).put(driver(1, 1, 123)),
        "championship_teams?session_key=20" to JSONArray().put(team(" McLaren ", 2, "99.50")).put(team("Red Bull Racing", 1, 123)),
        "drivers?session_key=10&session_key=20" to seasonProfiles()
    )

    private suspend fun load(races: List<CatalogRace>, data: Map<String, JSONArray> = fixture()) =
        loadOpenF1Championship(2024, races) { path -> requireNotNull(data[path]) { "Unexpected request: $path" } }

    @Test fun completedSeasonUsesFinalRoundSnapshotAndKeepsDecimalPoints() = runBlocking {
        val result = load(listOf(race(2), race(1)))
        assertTrue(result.completed)
        assertEquals(2, result.snapshotRound)
        assertEquals(listOf("Max VERSTAPPEN", "Lando NORRIS"), result.drivers.map { it.name })
        assertEquals(listOf("123", "99.5"), result.drivers.map { it.points })
        assertEquals("VER", result.drivers.first().code)
        assertEquals("Red Bull Racing", result.drivers.first().team)
        assertEquals(listOf("Red Bull Racing", "McLaren"), result.constructors.map { it.name })
        assertEquals("99.5", result.constructors.last().points)
        assertNull(result.drivers.first().wins)
    }

    @Test fun finiteNegativePenaltyPointsArePreserved() = runBlocking {
        val data = fixture()
        data.getValue("championship_drivers?session_key=20").getJSONObject(0).put("points_current", "-0.50")
        data.getValue("championship_teams?session_key=20").getJSONObject(0).put("points_current", -2)
        val result = load(listOf(race(1), race(2)), data)
        assertEquals("-0.5", result.drivers.last().points)
        assertEquals("-2", result.constructors.last().points)
    }

    @Test fun ongoingSeasonResolvesTrustedCompletedMeetingAndNeverSelectsLaterLiveSession() = runBlocking {
        val result = load(listOf(race(1), race(2, key = null), race(3, completed = false)))
        assertFalse(result.completed)
        assertEquals(2, result.snapshotRound)
        assertEquals("123", result.drivers.first().points)
    }

    @Test fun seasonBeforeFirstCompletedRaceDoesNotRequestStandings() = runBlocking {
        val result = loadOpenF1Championship(2024, listOf(race(1, completed = false))) { error("No snapshot exists") }
        assertFalse(result.completed)
        assertTrue(result.drivers.isEmpty())
        assertTrue(result.constructors.isEmpty())
        assertNull(result.snapshotRound)
    }

    @Test fun replacedDriverAbsentFromFinalGridResolvesThroughEarlierSeasonSession() = runBlocking {
        val data = fixture()
        data.getValue("championship_drivers?session_key=20").put(driver(3, 3, 6))
        data.getValue("drivers?session_key=10&session_key=20").put(JSONObject("""{
            "driver_number":3,"full_name":"Daniel RICCIARDO","name_acronym":"RIC","team_name":"McLaren","session_key":10,"meeting_key":100
        }"""))
        val result = load(listOf(race(1), race(2)), data)
        assertEquals("Daniel RICCIARDO", result.drivers.last().name)
        assertEquals("RIC", result.drivers.last().code)
        assertEquals("6", result.drivers.last().points)
    }

    @Test fun omittedTrailingReplacementCannotPassAsFullSeasonStandings() = runBlocking {
        val data = fixture()
        val earlier = profiles(10, 100).put(JSONObject("""{
            "driver_number":3,"full_name":"Daniel RICCIARDO","name_acronym":"RIC","team_name":"McLaren","session_key":10,"meeting_key":100
        }"""))
        data["drivers?session_key=10&session_key=20"] = JSONArray(earlier.toString()).also { rows ->
            profiles().let { latest -> repeat(latest.length()) { rows.put(latest.getJSONObject(it)) } }
        }
        assertFails { load(listOf(race(1), race(2)), data) }
    }

    @Test fun profileBatchMissingACompletedRaceCannotValidateChampionship() = runBlocking {
        val data = fixture()
        data["drivers?session_key=10&session_key=20"] = profiles()
        assertFails { load(listOf(race(1), race(2)), data) }
    }

    @Test fun earlierCompletedRaceMustResolveAnUnambiguousRaceSession() = runBlocking {
        listOf<(JSONArray) -> Unit>(
            { it.getJSONObject(0).put("is_cancelled", true) },
            { it.getJSONObject(0).put("session_name", "Sprint") },
            { it.put(JSONObject(it.getJSONObject(0).toString()).put("session_key", 11)) },
            { it.getJSONObject(0).put("session_key", 11) }
        ).forEach { mutate ->
            val data = fixture()
            mutate(data.getValue("sessions?year=2024&session_name=Race"))
            assertFails { load(listOf(race(1), race(2)), data) }
        }
    }

    @Test fun eachDriversLatestCompletedProfileSuppliesIdentityAndTeam() = runBlocking {
        val data = fixture()
        val rows = data.getValue("drivers?session_key=10&session_key=20")
        rows.getJSONObject(0).put("full_name", "Earlier NAME").put("team_name", "McLaren")
        // Put the old profile last so response order cannot decide identity.
        val older = rows.remove(0)
        rows.put(older)
        val result = load(listOf(race(2), race(1)), data)
        assertEquals("Max VERSTAPPEN", result.drivers.first().name)
        assertEquals("Red Bull Racing", result.drivers.first().team)
    }

    @Test fun unavailableReplacementIdentityFailsRatherThanInventingAChampion() = runBlocking {
        val data = fixture()
        data.getValue("championship_drivers?session_key=20").put(driver(3, 3, 6))
        assertFails { load(listOf(race(1), race(2)), data) }
    }

    @Test fun cancelledNonRaceAmbiguousAndMismatchedSessionCannotBecomeSnapshot() = runBlocking {
        listOf<(JSONArray) -> Unit>(
            { it.getJSONObject(1).put("is_cancelled", true) },
            { it.getJSONObject(1).put("session_name", "Sprint") },
            { it.put(JSONObject(it.getJSONObject(1).toString()).put("session_key", 21)) },
            { it.getJSONObject(1).put("meeting_key", 999) },
            { it.getJSONObject(1).put("session_key", 21) }
        ).forEach { mutate ->
            val data = fixture()
            mutate(data.getValue("sessions?year=2024&session_name=Race"))
            assertFails { load(listOf(race(1), race(2)), data) }
        }
    }

    @Test fun emptyMalformedPartialAndForeignSnapshotRowsFail() = runBlocking {
        listOf<(MutableMap<String, JSONArray>) -> Unit>(
            { it["championship_drivers?session_key=20"] = JSONArray() },
            { it["championship_teams?session_key=20"] = JSONArray() },
            { it.getValue("championship_drivers?session_key=20").remove(0) },
            { it.getValue("championship_teams?session_key=20").remove(0) },
            { it.getValue("championship_drivers?session_key=20").getJSONObject(0).put("position_current", 1) },
            { it.getValue("championship_drivers?session_key=20").getJSONObject(0).put("position_current", 0) },
            { it.getValue("championship_drivers?session_key=20").getJSONObject(0).put("driver_number", 1) },
            { it.getValue("championship_drivers?session_key=20").getJSONObject(0).put("points_current", "NaN") },
            { it.getValue("championship_drivers?session_key=20").getJSONObject(0).remove("points_current") },
            { it.getValue("championship_drivers?session_key=20").getJSONObject(0).put("session_key", 30) },
            { it.getValue("championship_teams?session_key=20").getJSONObject(0).put("meeting_key", 300) },
            { it.getValue("championship_teams?session_key=20").getJSONObject(0).put("team_name", " ") },
            { it.getValue("drivers?session_key=10&session_key=20").getJSONObject(0).put("meeting_key", 999) },
            { it.getValue("drivers?session_key=10&session_key=20").let { rows -> rows.put(JSONObject(rows.getJSONObject(0).toString())) } },
            { it.getValue("drivers?session_key=10&session_key=20").getJSONObject(0).put("full_name", " ") },
            { it.getValue("drivers?session_key=10&session_key=20").getJSONObject(0).put("session_key", 30) }
        ).forEachIndexed { index, mutate ->
            val data = fixture()
            mutate(data)
            assertFails("Fixture $index") { load(listOf(race(1), race(2)), data) }
        }
    }

    @Test fun transientEndpointFailureDoesNotPoisonNextLoad() = runBlocking {
        val data = fixture()
        var unavailable = true
        val fetch: suspend (String) -> JSONArray = { path ->
            if (unavailable && path.startsWith("championship_drivers")) throw java.io.IOException("Beta unavailable")
            requireNotNull(data[path])
        }
        assertFails { loadOpenF1Championship(2024, listOf(race(1), race(2)), fetch) }
        unavailable = false
        assertEquals("Max VERSTAPPEN", loadOpenF1Championship(2024, listOf(race(1), race(2)), fetch).drivers.first().name)
    }

    @Test fun betaErrorsRetryThroughSharedClientAndSuccessfulResponseIsCached() = runBlocking {
        var calls = 0
        val client = OpenF1Client(request = {
            calls++
            if (calls < 3) 503 to "busy" else 200 to "[{\"value\":7}]"
        }, pause = {})
        assertEquals(7, client.get("standings").getJSONObject(0).getInt("value"))
        assertEquals(7, client.get("standings").getJSONObject(0).getInt("value"))
        assertEquals(3, calls)
        client.get("standings", refresh = true)
        assertEquals(4, calls)
    }

    @Test fun emptyAndMissingResponsesAreNotCachedAndOldestEntriesAreEvicted() = runBlocking {
        var calls = 0
        val client = OpenF1Client(request = {
            calls++
            when (calls) {
                1 -> 404 to "No results"
                2 -> 200 to "[]"
                else -> 200 to "[{\"value\":7}]"
            }
        }, pause = {})
        assertEquals(0, client.get("same").length())
        assertEquals(0, client.get("same").length())
        assertEquals(7, client.get("same").getJSONObject(0).getInt("value"))
        repeat(100) { client.get("race-$it") }
        client.get("same")
        assertEquals(104, calls)
    }

    @Test fun persistentBetaErrorsAndMalformedResponsesFailWithoutCaching() = runBlocking {
        var calls = 0
        val client = OpenF1Client(request = {
            calls++
            if (calls <= 4) 500 to "busy" else 200 to "{\"error\":\"unavailable\"}"
        }, pause = {})
        assertFails { client.get("same") }
        assertEquals(4, calls)
        assertFails { client.get("same") }
        assertFails { client.get("same") }
        assertEquals(6, calls)
    }

    private suspend fun assertFails(message: String = "Expected unavailable standings", block: suspend () -> Unit) {
        try {
            block()
            fail(message)
        } catch (error: Exception) {
            assertTrue(message, error is IllegalArgumentException || error is org.json.JSONException || error is java.io.IOException)
        }
    }
}
