package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class HistoricalPersistenceTest {
    @get:Rule val files = TemporaryFolder()
    private val sessions = """[{"meeting_key":1,"session_key":10,"session_name":"Race","date_start":"2025-12-07T13:00:00Z","date_end":"2025-12-07T15:00:00Z"}]"""
    private val meetings = """[{"meeting_key":1,"meeting_name":"Abu Dhabi Grand Prix","date_start":"2025-12-05T09:00:00Z","circuit_short_name":"Yas Marina","country_name":"UAE"}]"""

    @Test fun rejectedCalendarRefreshPreservesGoodResponsesForFreshOfflineRepository() = runBlocking {
        var broken = false
        val disk = OpenF1DiskCache(files.root)
        val client = OpenF1Client(request = { path -> 200 to when {
            path.startsWith("sessions?") -> if (broken) sessions.replace("2025-12-07T15:00:00Z", "broken") else sessions
            else -> meetings
        } }, disk = disk)
        val repository = HistoricalRepository(client)
        assertEquals("Abu Dhabi Grand Prix", repository.meetings(2025).single().name)
        val before = files.root.listFiles()!!.associate { it.name to it.readBytes() }
        broken = true
        try { repository.meetings(2025, refresh = true); fail("Invalid metadata must fail") } catch (_: java.time.format.DateTimeParseException) { }
        before.forEach { (name, bytes) -> assertArrayEquals(name, bytes, files.root.resolve(name).readBytes()) }
        val offline = HistoricalRepository(OpenF1Client(request = { throw IOException("offline") }, pause = {}, disk = OpenF1DiskCache(files.root)))
        assertEquals("Abu Dhabi Grand Prix", offline.meetings(2025).single().name)
    }
    @Test fun activeChampionshipBypassesDurableStorageWhileHistoricalBoundaryRemains2023() = runBlocking {
        val year = FirebaseRepository.ACTIVE_SEASON
        val disk = OpenF1DiskCache(files.root)
        val client = OpenF1Client(request = { path ->
            200 to when {
                path.startsWith("sessions?") -> sessions.replace("2025", year.toString())
                path.startsWith("championship_drivers?") -> """[{"session_key":10,"meeting_key":1,"driver_number":1,"position_current":1,"points_current":10}]"""
                path.startsWith("championship_teams?") -> """[{"session_key":10,"meeting_key":1,"team_name":"Team","position_current":1,"points_current":10}]"""
                else -> """[{"session_key":10,"meeting_key":1,"driver_number":1,"full_name":"Driver","team_name":"Team"}]"""
            }
        }, disk = disk)
        val race = CatalogRace(RaceIdentity(year, 1), "Race", LocalDate.of(year, 3, 1),
            CatalogCircuit(null, "Circuit", "", "Country"), RaceCatalogSource.BFF, true, meetingKey = 1, raceSessionKey = 10)
        val state = HistoricalRepository(client).championship(year, listOf(race, race.copy(identity = RaceIdentity(year, 2), completed = false)))
        assertEquals("Driver", state.drivers.single().name)
        assertFalse(state.completed)
        assertTrue("Active OpenF1 responses must not enter persistent storage", files.root.listFiles().orEmpty().isEmpty())
        assertEquals(RaceCatalogSource.KAGGLE_LEGACY, raceCatalogSource(2022, year, 2022))
        assertEquals(RaceCatalogSource.OPENF1, raceCatalogSource(2023, year, 2022))
        assertEquals(RaceCatalogSource.BFF, raceCatalogSource(year, year, 2022))
    }

}
