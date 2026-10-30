package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.LocalDate

class ModernCareerCacheTest {
    @get:Rule val files = TemporaryFolder()
    private val resolver = ProfileIdentityResolver(listOf(ProfileIdentity("max_verstappen", "Max Verstappen", "VER")),
        listOf(ProfileIdentity("red_bull", "Red Bull")))
    private fun season() = CatalogSeason(2024, (1..2).map { round ->
        CatalogRace(RaceIdentity(2024, round), "Race $round", LocalDate.of(2024, 1, round),
            CatalogCircuit(null, "Circuit", "", "Country"), RaceCatalogSource.OPENF1, true,
            meetingKey = round * 100, raceSessionKey = round * 10)
    })

    private fun fixture() = mutableMapOf(
        "sessions?year=2024&session_name=Race" to JSONArray("""[
            {"session_key":10,"meeting_key":100,"session_name":"Race","year":2024},
            {"session_key":20,"meeting_key":200,"session_name":"Race","year":2024}
        ]"""),
        "championship_drivers?session_key=20" to JSONArray("""[
            {"session_key":20,"meeting_key":200,"driver_number":1,"position_current":1,"points_current":"47.5"}
        ]"""),
        "championship_teams?session_key=20" to JSONArray("""[
            {"session_key":20,"meeting_key":200,"team_name":"Red Bull Racing","position_current":1,"points_current":"47.5"}
        ]"""),
        "drivers?session_key=10&session_key=20" to JSONArray("""[
            {"session_key":10,"meeting_key":100,"driver_number":1,"full_name":"Max VERSTAPPEN","name_acronym":"VER","team_name":"Red Bull Racing"},
            {"session_key":20,"meeting_key":200,"driver_number":1,"full_name":"Max VERSTAPPEN","name_acronym":"VER","team_name":"Red Bull Racing"}
        ]"""),
        "session_result?session_key=10&session_key=20" to JSONArray("""[
            {"session_key":10,"meeting_key":100,"driver_number":1,"position":1,"dns":false,"dsq":false,"dnf":false,"points":25},
            {"session_key":20,"meeting_key":200,"driver_number":1,"position":1,"dns":false,"dsq":false,"dnf":false,"points":25}
        ]"""),
        "sessions?year=2024&session_name=Qualifying" to JSONArray("""[
            {"session_key":11,"meeting_key":100,"session_name":"Qualifying","year":2024},
            {"session_key":21,"meeting_key":200,"session_name":"Qualifying","year":2024}
        ]"""),
        "session_result?session_key=11&session_key=21" to JSONArray("""[
            {"session_key":11,"meeting_key":100,"driver_number":1,"position":1,"dns":false,"dsq":false,"dnf":false},
            {"session_key":21,"meeting_key":200,"driver_number":1,"position":1,"dns":false,"dsq":false,"dnf":false}
        ]""")
    )

    @Test fun validatedCareerSeasonRestoresAllMetricsAfterProcessRecreationWithoutNetwork() = runBlocking {
        val data = fixture()
        val online = HistoricalRepository(OpenF1Client(request = { path -> 200 to data.getValue(path).toString() },
            pause = {}, disk = OpenF1DiskCache(files.root)))
        val saved = online.careerSeason(season(), resolver)
        assertNull(saved.message)
        var calls = 0
        val offline = HistoricalRepository(OpenF1Client(request = { calls++; throw IOException("offline") },
            pause = {}, disk = OpenF1DiskCache(files.root)))
        val restored = offline.careerSeason(season(), resolver)
        assertEquals(saved, restored)
        assertEquals(0, calls)
        assertEquals("47.5", restored.drivers.getValue("max_verstappen").points)
        assertEquals(2, restored.drivers.getValue("max_verstappen").wins)
        assertEquals(2, restored.drivers.getValue("max_verstappen").qualifyingFirsts)
        assertEquals(2, restored.constructors.getValue("red_bull").entries)
    }

    @Test fun partialRefreshCannotReplaceValidatedCareerRecordsInMemoryOrOnDisk() = runBlocking {
        val data = fixture()
        val repository = HistoricalRepository(OpenF1Client(request = { path -> 200 to data.getValue(path).toString() },
            pause = {}, disk = OpenF1DiskCache(files.root)))
        val original = repository.careerSeason(season(), resolver)
        data.getValue("session_result?session_key=10&session_key=20").remove(1)
        val partial = repository.careerSeason(season(), resolver, refresh = true)
        assertEquals("47.5", partial.drivers.getValue("max_verstappen").points)
        assertNull(partial.drivers.getValue("max_verstappen").wins)
        assertNotNull(partial.message)
        assertEquals(original, repository.careerSeason(season(), resolver))
        var calls = 0
        val offline = HistoricalRepository(OpenF1Client(request = { calls++; throw IOException("offline") },
            pause = {}, disk = OpenF1DiskCache(files.root)))
        assertEquals(original, offline.careerSeason(season(), resolver))
        assertEquals(0, calls)
    }

    @Test fun firstLoadWithUnavailableQualifyingPreservesValidatedGpTotalsForOfflineRecreation() = runBlocking {
        val data = fixture()
        val online = HistoricalRepository(OpenF1Client(request = { path ->
            if (path == "session_result?session_key=11&session_key=21") throw IOException("Qualifying unavailable")
            200 to data.getValue(path).toString()
        }, pause = {}, disk = OpenF1DiskCache(files.root)))
        val first = online.careerSeason(season(), resolver)
        assertEquals(2, first.drivers.getValue("max_verstappen").wins)
        assertNull(first.drivers.getValue("max_verstappen").qualifyingFirsts)
        assertNotNull(first.message)

        val requested = mutableListOf<String>()
        val offline = HistoricalRepository(OpenF1Client(request = { path ->
            requested += path
            throw IOException("offline")
        }, pause = {}, disk = OpenF1DiskCache(files.root)))
        val restored = offline.careerSeason(season(), resolver)
        val driver = restored.drivers.getValue("max_verstappen")
        assertEquals("47.5", driver.points)
        assertEquals(2, driver.wins)
        assertEquals(2, driver.podiums)
        assertEquals(2, driver.entries)
        assertNull(driver.qualifyingFirsts)
        assertEquals(2, restored.constructors.getValue("red_bull").wins)
        assertNull(restored.constructors.getValue("red_bull").qualifyingFirsts)
        assertNotNull(restored.message)
        assertFalse(requested.contains("session_result?session_key=10&session_key=20"))
    }
}
