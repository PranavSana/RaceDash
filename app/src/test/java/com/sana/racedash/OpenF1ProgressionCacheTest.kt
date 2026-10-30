package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

class OpenF1ProgressionCacheTest {
    @get:Rule val files = TemporaryFolder()
    private val resolver = ProfileIdentityResolver(listOf(ProfileIdentity("norris", "Lando Norris")), listOf(ProfileIdentity("mclaren", "McLaren")))
    private fun disk() = OpenF1DiskCache(files.root)
    private fun season(year: Int = 2024) = CatalogSeason(year, listOf(CatalogRace(
        RaceIdentity(year, 1), "Race 1", LocalDate.of(year, 3, 1), CatalogCircuit(null, "Circuit", "", "Country"),
        RaceCatalogSource.OPENF1, true, meetingKey = 100, raceSessionKey = 10
    )))
    private fun fixture(year: Int = 2024, points: String = "25.50"): Map<String, String> = mapOf(
        "sessions?year=$year&session_name=Race" to """[{"session_key":10,"meeting_key":100,"session_name":"Race","year":$year}]""",
        "championship_drivers?session_key=10" to """[{"session_key":10,"meeting_key":100,"driver_number":4,"points_current":"$points","position_current":1}]""",
        "championship_teams?session_key=10" to """[{"session_key":10,"meeting_key":100,"team_name":"McLaren","points_current":"$points","position_current":1}]""",
        "drivers?session_key=10" to """[{"session_key":10,"meeting_key":100,"driver_number":4,"full_name":"Lando NORRIS","name_acronym":"NOR","team_name":"McLaren"}]"""
    )

    @Test fun completedProgressionCachesValidatedBatchAndFreshOfflineRepositoryReusesIt() = runBlocking {
        var calls = 0
        val repository = HistoricalRepository(OpenF1Client(request = { calls++; 200 to fixture().getValue(it) }, disk = disk()))
        assertEquals("25.50", repository.progression(season(), ProgressionCategory.DRIVERS, resolver).series.single().points.single().points)
        repository.progression(season(), ProgressionCategory.DRIVERS, resolver)
        assertEquals(3, calls)
        val offline = HistoricalRepository(OpenF1Client(request = { error("Completed progression should use disk") }, disk = disk()))
        assertEquals("25.50", offline.progression(season(), ProgressionCategory.DRIVERS, resolver).series.single().points.single().points)
    }

    @Test fun existingSessionAndProfileResponsesAreSharedRatherThanRequestedAgain() = runBlocking {
        val calls = mutableListOf<String>()
        val client = OpenF1Client(request = { calls += it; 200 to fixture().getValue(it) }, disk = disk())
        client.get("sessions?year=2024&session_name=Race")
        client.get("drivers?session_key=10")
        val result = HistoricalRepository(client).progression(season(), ProgressionCategory.DRIVERS, resolver)
        assertEquals("norris", result.series.single().identity.id)
        assertEquals(listOf("sessions?year=2024&session_name=Race", "drivers?session_key=10", "championship_drivers?session_key=10"), calls)
    }

    @Test fun explicitRefreshBypassesBothCachesAndPersistsNewValidatedPoints() = runBlocking {
        var calls = 0
        var points = "25.50"
        val repository = HistoricalRepository(OpenF1Client(request = { calls++; 200 to fixture(points = points).getValue(it) }, disk = disk()))
        repository.progression(season(), ProgressionCategory.DRIVERS, resolver)
        points = "30.25"
        val refreshed = repository.progression(season(), ProgressionCategory.DRIVERS, resolver, refresh = true)
        assertEquals("30.25", refreshed.series.single().points.single().points)
        assertEquals(6, calls)
        val offline = HistoricalRepository(OpenF1Client(request = { error("Refresh must save validated responses") }, disk = disk()))
        assertEquals("30.25", offline.progression(season(), ProgressionCategory.DRIVERS, resolver).series.single().points.single().points)
    }

    @Test fun malformedRefreshDoesNotPublishAnyPendingResponseOrReplaceKnownGoodDisk() = runBlocking {
        var invalid = false
        val repository = HistoricalRepository(OpenF1Client(request = {
            val data = fixture(points = if (invalid) "NaN" else "25.50")
            200 to data.getValue(it)
        }, disk = disk()))
        repository.progression(season(), ProgressionCategory.DRIVERS, resolver)
        val old = files.root.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }
        invalid = true
        try {
            repository.progression(season(), ProgressionCategory.DRIVERS, resolver, refresh = true)
            fail("Malformed progression must fail")
        } catch (_: IllegalArgumentException) { }
        assertEquals(old, files.root.listFiles().orEmpty().associate { it.name to it.readBytes().toList() })
        assertEquals("25.50", repository.progression(season(), ProgressionCategory.DRIVERS, resolver).series.single().points.single().points)
        val offline = HistoricalRepository(OpenF1Client(request = { error("Failed refresh must preserve valid disk") }, disk = disk()))
        assertEquals("25.50", offline.progression(season(), ProgressionCategory.DRIVERS, resolver).series.single().points.single().points)
    }

    @Test fun activeConstructorsReadNetworkWithoutReadingOrWritingDurableCache() = runBlocking {
        val year = FirebaseRepository.ACTIVE_SEASON
        fixture(year, "999").forEach { (path, body) -> disk().write(path, JSONArray(body)) }
        val old = files.root.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }
        val requests = mutableListOf<String>()
        val repository = HistoricalRepository(OpenF1Client(request = { requests += it; 200 to fixture(year, "34.25").getValue(it) }, disk = disk()))
        val result = repository.progression(season(year), ProgressionCategory.CONSTRUCTORS, resolver)
        assertEquals("34.25", result.series.single().points.single().points)
        assertEquals(listOf("sessions?year=$year&session_name=Race", "championship_teams?session_key=10"), requests)
        assertEquals(old, files.root.listFiles().orEmpty().associate { it.name to it.readBytes().toList() })
    }
}
