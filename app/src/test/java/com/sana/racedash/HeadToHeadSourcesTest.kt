package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class HeadToHeadSourcesTest {
    /* ───── active season ───── */
    private fun standing(pos: Int, pts: Float, first: String, last: String, code: String) =
        DashboardStanding(pos, pts, first, last, "red_bull", "Red Bull", code)
    private fun rr(pos: Int, code: String, name: String, status: String, grid: Int = 0) =
        RaceResult(pos, code, name, "Team", "", "0", grid, status)

    @Test fun currentSeasonUsesCanonicalIdsOfficialStandingsAndStartSemantics() {
        val s = h2hFromCurrent(
            2026, listOf(standing(1, 101.5f, "Max", "Verstappen", "VER"), standing(2, 100f, "Lando", "Norris", "NOR")),
            mapOf(
                1 to RoundResults(listOf(rr(1, "VER", "Max Verstappen", "Finished", 2), rr(0, "NOR", "Lando Norris", "DNS", 5)), listOf(QualiResult(1, "VER"), QualiResult(2, "NOR"))),
                2 to RoundResults(listOf(rr(3, "VER", "Max Verstappen", "Finished", 1), rr(2, "NOR", "Lando Norris", "Finished", 3)), listOf(QualiResult(1, "NOR"), QualiResult(4, "VER")))
            ), emptyList()
        ) { name -> name.lowercase().replace(' ', '_') }
        assertEquals(listOf("max_verstappen", "lando_norris"), s.drivers.map { it.id })
        assertEquals(listOf("Round 1", "Round 2"), s.races.map { it.name })
        val c = requireNotNull(compareHeadToHead(s, "max_verstappen", "lando_norris"))
        assertEquals(1, c.leftStats.position); assertEquals("101.5", c.leftStats.points)
        assertEquals("100", c.rightStats.points)            // Float 100.0 is shown as published, not "100.0"
        assertEquals(1, c.rightStats.starts)                // the DNS is not a start
        assertEquals(H2HScore(0, 1, 1), c.raceScore)        // round 1 had a DNS: no decision; round 2 Norris P2 < Verstappen P3
        assertEquals(H2HScore(1, 1, 2), c.qualifyingScore)
        assertEquals(1, c.leftStats.poles); assertEquals(1, c.rightStats.poles)
    }

    @Test fun unknownCurrentStatusIsNeverGuessed() {
        val s = h2hFromCurrent(2026, listOf(standing(1, 1f, "A", "One", "ONE")),
            mapOf(1 to RoundResults(listOf(rr(1, "ONE", "A One", "Mystery")))), emptyList()) { it }
        assertTrue(s.results.isEmpty())
    }

    /* ───── Ergast archive ───── */
    private fun cls(ref: String, pos: Int?, text: String, grid: Int?, name: String = ref) = CatalogClassification(
        "$ref$pos$text", pos, pos ?: 99, text, 1, ref, ref.take(3).uppercase(), name, 1, "team", "Team", grid, "0", 50, "", null, null, null, null)
    private fun race(season: Int, round: Int) = CatalogRace(RaceIdentity(season, round), "Race $round Grand Prix", LocalDate.of(season, 3, round),
        CatalogCircuit("c", "Circuit", "City", "Italy"), RaceCatalogSource.KAGGLE_LEGACY, true)

    @Test fun archiveMapsErgastPositionTextAndNeverLeaksOtherSeasons() {
        val season = CatalogSeason(2019, listOf(race(2019, 1), race(2019, 2)), mapOf(
            "2019-01-gp" to listOf(cls("hamilton", 1, "1", 1), cls("bottas", 2, "2", 0), cls("vettel", null, "R", 3), cls("kubica", null, "W", 0)),
            "2019-02-gp" to listOf(cls("hamilton", null, "D", 2), cls("bottas", 1, "1", 3), cls("vettel", 7, "7", 5)),
            "2018-05-gp" to listOf(cls("hamilton", 1, "1", 1), cls("alonso", 1, "1", 1)) // a different season's key must be ignored
        ))
        val standings = SeasonChampionship(2019, true,
            listOf(ChampionshipStanding("bottas", 1, "Valtteri Bottas", "BOT", "Mercedes", "999"), ChampionshipStanding("hamilton", 2, "Lewis Hamilton", "HAM", "Mercedes", "413.5")), emptyList())
        val s = h2hFromArchive(season, standings)
        assertEquals(setOf("hamilton", "bottas", "vettel", "kubica"), s.drivers.map { it.id }.toSet()) // no 'alonso'
        assertNull(s.qualifying)
        val c = requireNotNull(compareHeadToHead(s, "hamilton", "bottas"))
        assertEquals(1, c.leftStats.wins)
        assertEquals(2, c.leftStats.starts) // a win and a later disqualification: both were starts
        assertEquals(1, c.rightStats.wins)
        assertEquals(H2HScore(1, 1, 2), c.raceScore) // round 2: classified Bottas beats disqualified Hamilton
        assertTrue(c.qualifyingUnavailable)
        // official standings are used as published, including a leader with fewer race wins and decimal points
        assertEquals(2, c.leftStats.position); assertEquals("413.5", c.leftStats.points)
        assertEquals(1, c.rightStats.position); assertEquals("999", c.rightStats.points)
        // retirement and withdrawal semantics
        val v = requireNotNull(compareHeadToHead(s, "vettel", "kubica"))
        assertEquals(1, v.leftStats.dnfs)
        assertEquals(0, v.rightStats.starts) // kubica only has a withdrawal (DNS): zero starts, but real data
        assertEquals(4.0, v.leftStats.averageGrid!!, 1e-9) // grids 3 and 5
    }

    @Test fun archiveStandingsFromAnotherSeasonAreIgnored() {
        val season = CatalogSeason(2019, listOf(race(2019, 1)), mapOf("2019-01-gp" to listOf(cls("hamilton", 1, "1", 1))))
        val wrong = SeasonChampionship(2018, true, listOf(ChampionshipStanding("hamilton", 1, "Lewis Hamilton", null, null, "408")), emptyList())
        assertNull(h2hFromArchive(season, wrong).standings)
        assertNull(h2hFromArchive(season, null).standings)
    }

    /* ───── OpenF1 (2023+) ───── */
    private val resolver = ProfileIdentityResolver(
        listOf(ProfileIdentity("max_verstappen", "Max Verstappen", "VER"), ProfileIdentity("hamilton", "Lewis Hamilton", "HAM")), emptyList())
    private fun modernRace(round: Int) = CatalogRace(RaceIdentity(2024, round), "Race $round Grand Prix", LocalDate.of(2024, 3, round),
        CatalogCircuit("c", "Circuit", "City", "Italy"), RaceCatalogSource.OPENF1, true, meetingKey = 100 + round, raceSessionKey = 1000 + round)
    private val modern = CatalogSeason(2024, listOf(modernRace(1), modernRace(2)))
    private val driversJson = """[
        {"session_key":1001,"driver_number":1,"full_name":"Max VERSTAPPEN","name_acronym":"VER","team_name":"Red Bull Racing"},
        {"session_key":1001,"driver_number":44,"full_name":"Lewis HAMILTON","name_acronym":"HAM","team_name":"Mercedes"},
        {"session_key":1002,"driver_number":1,"full_name":"Max VERSTAPPEN","name_acronym":"VER","team_name":"Red Bull Racing"},
        {"session_key":1002,"driver_number":44,"full_name":"Lewis HAMILTON","name_acronym":"HAM","team_name":"Mercedes"}]"""
    private val raceJson = """[
        {"session_key":1001,"driver_number":1,"position":1,"dnf":false,"dns":false,"dsq":false},
        {"session_key":1001,"driver_number":44,"position":3,"dnf":false,"dns":false,"dsq":false},
        {"session_key":1002,"driver_number":1,"position":null,"dnf":true,"dns":false,"dsq":false},
        {"session_key":1002,"driver_number":44,"position":2,"dnf":false,"dns":false,"dsq":false}]"""
    private val gridJson = """[{"session_key":1001,"driver_number":1,"position":2},{"session_key":1001,"driver_number":44,"position":4},
        {"session_key":1002,"driver_number":1,"position":1},{"session_key":1002,"driver_number":44,"position":0}]"""
    private val qualiSessions = """[{"session_key":2001,"meeting_key":101,"session_name":"Qualifying","is_cancelled":false},
        {"session_key":2002,"meeting_key":102,"session_name":"Qualifying","is_cancelled":false}]"""
    private val qualiJson = """[{"session_key":2001,"driver_number":1,"position":1},{"session_key":2001,"driver_number":44,"position":2},
        {"session_key":2002,"driver_number":1,"position":2},{"session_key":2002,"driver_number":44,"position":1}]"""
    private val standings = SeasonChampionship(2024, true,
        listOf(ChampionshipStanding("openf1-driver:1", 1, "Max Verstappen", "VER", "Red Bull Racing", "437"),
            ChampionshipStanding("openf1-driver:44", 5, "Lewis Hamilton", "HAM", "Mercedes", "223")), emptyList())

    private fun fetcher(grid: Boolean = true, quali: Boolean = true, races: Boolean = true): suspend (String) -> JSONArray = { path ->
        when {
            path.startsWith("drivers?") -> JSONArray(driversJson)
            path.startsWith("starting_grid?") -> if (grid) JSONArray(gridJson) else error("grid down")
            path.startsWith("sessions?year=2024&session_name=Qualifying") -> if (quali) JSONArray(qualiSessions) else error("quali down")
            path.startsWith("session_result?session_key=2001") -> JSONArray(qualiJson)
            path.startsWith("session_result?") -> if (races) JSONArray(raceJson) else error("results down")
            else -> error("unexpected $path")
        }
    }

    @Test fun modernSeasonJoinsRaceGridAndQualifyingThroughCanonicalIdentity() = runBlocking {
        val s = loadOpenF1HeadToHead(modern, standings, resolver, fetcher())
        assertEquals(setOf("max_verstappen", "hamilton"), s.drivers.map { it.id }.toSet()) // canonical IDs, not numbers or codes
        assertEquals(setOf("Max Verstappen", "Lewis Hamilton"), s.drivers.map { it.name }.toSet()) // OpenF1's "VERSTAPPEN" is tidied
        val c = requireNotNull(compareHeadToHead(s, "max_verstappen", "hamilton"))
        assertEquals(H2HScore(1, 1, 2), c.raceScore)       // R1 Verstappen P1 < P3; R2 Verstappen DNF vs Hamilton P2
        assertEquals(1, c.leftStats.wins); assertEquals(1, c.leftStats.dnfs)
        assertEquals(1.5, c.leftStats.averageGrid!!, 1e-9)  // grids 2 and 1
        assertEquals(4.0, c.rightStats.averageGrid!!, 1e-9) // grid 0 (unknown) is not averaged in
        assertEquals(H2HScore(1, 1, 2), c.qualifyingScore)
        assertEquals(1, c.leftStats.poles); assertEquals(1, c.rightStats.poles)
        assertEquals(1, c.leftStats.position); assertEquals(5, c.rightStats.position)
        assertEquals("437", c.leftStats.points)
    }

    @Test fun missingGridAndQualifyingDegradeToUnavailableWithoutLosingRaceResults() = runBlocking {
        val s = loadOpenF1HeadToHead(modern, null, resolver, fetcher(grid = false, quali = false))
        val c = requireNotNull(compareHeadToHead(s, "max_verstappen", "hamilton"))
        assertEquals(H2HScore(1, 1, 2), c.raceScore)
        assertNull(c.leftStats.averageGrid); assertNull(c.qualifyingScore); assertNull(c.leftStats.poles)
        assertTrue(c.qualifyingUnavailable)
        assertNull(c.leftStats.position); assertNull(c.leftStats.points) // no official standings -> unavailable
    }

    @Test fun modernRaceResultFailureFailsTheLoadInsteadOfShowingEmptyData() {
        runBlocking {
            try { loadOpenF1HeadToHead(modern, standings, resolver, fetcher(races = false)); fail("expected failure") }
            catch (e: IllegalStateException) { assertEquals("results down", e.message) }
        }
    }
}
