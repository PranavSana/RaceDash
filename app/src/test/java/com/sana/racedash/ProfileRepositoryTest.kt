package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.toList
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ProfileRepositoryTest {
    private fun asset(path: String) = File("src/main/assets/$path").readText()
    @Test fun constructionIsLazyAndRetiredCodeLessProfileIsCompleteOffline() = runBlocking {
        var reads = 0
        var network = 0
        val repo = ProfileRepository({ reads++; asset(it) }, { _, _, _ -> network++; error("offline") })
        assertEquals(0, reads)
        val states = repo.profile(ProfileKind.DRIVER, "prost").toList()
        val prost = states.last()
        assertTrue(prost.complete)
        assertEquals(4, prost.championships)
        assertEquals(51, prost.wins)
        assertEquals(106, prost.podiums)
        assertEquals(13, prost.seasons.size)
        assertEquals(0, network)
        assertEquals("prost", repo.resolveDriver("Alain PROST").id)
        assertEquals("prost", repo.resolveDriver("A source display alias", "prost").id)
    }
    @Test fun bundledGridLoadsAllRecentYearsWithoutNetworkOrTransientUndercount() = runBlocking {
        var calls = 0
        val repo = ProfileRepository(::asset, { _, _, _ -> calls++; error("offline") })
        val max = repo.profile(ProfileKind.DRIVER, "max_verstappen").toList().single()
        assertTrue(max.complete)
        assertFalse(max.loading)
        assertEquals((2015..2026).toList(), max.seasons.map { it.year })
        assertEquals(4, max.championships)
        assertEquals(76, max.wins)
        assertNotNull(max.podiums)
        assertNotNull(max.qualifyingFirsts)
        assertEquals(listOf(13, 10, 8, 2), max.seasons.takeLast(4).map { it.qualifyingFirsts })
        val mclaren = repo.profile(ProfileKind.CONSTRUCTOR, "mclaren", refresh = true).toList().single()
        assertEquals(10, mclaren.championships)
        assertNotNull(mclaren.wins)
        assertEquals(listOf(2023, 2024, 2025, 2026), mclaren.seasons.takeLast(4).map { it.year })
        assertEquals(listOf(2024, 2025), mclaren.seasons.takeLast(4).filter { it.position == 1 }.map { it.year })
        assertEquals(9, repo.profile(ProfileKind.CONSTRUCTOR, "mercedes").toList().single().championships)
        assertEquals(1, repo.profile(ProfileKind.DRIVER, "norris").toList().single().championships)
        assertEquals(0, calls)
    }

    @Test fun joinsEveryBundledGridToCanonicalEntrantsAndConstructors() = runBlocking {
        val repo = ProfileRepository(::asset, { _, _, _ -> error("offline") })
        val resolver = repo.identityResolver()
        val archive = JSONObject(asset("historical/modern_careers.json")).getJSONArray("seasons")
        for (i in 0 until archive.length()) {
            val season = parseCareerSnapshot(archive.getJSONObject(i), 2023 + i, resolver)
            season.drivers.forEach { (id, record) ->
                assertTrue(record.teams.isNotEmpty())
                record.teams.forEach { team ->
                    assertTrue(season.constructors.getValue(team.id).drivers.any { it.id == id })
                }
            }
            season.constructors.forEach { (id, record) ->
                assertTrue(record.drivers.isNotEmpty())
                record.drivers.forEach { driver ->
                    assertTrue(season.drivers.getValue(driver.id).teams.any { it.id == id })
                }
            }
        }
        assertEquals("alpine", resolver.constructor("Alpine F1 Team").id)
        val alpine = repo.profile(ProfileKind.CONSTRUCTOR, resolver.constructor("Alpine").id).toList().single()
        assertEquals((2021..2026).toList(), alpine.seasons.map { it.year })
        val rb = repo.profile(ProfileKind.CONSTRUCTOR, resolver.constructor("Racing Bulls").id).toList().single()
        assertEquals((2024..2026).toList(), rb.seasons.map { it.year })
    }

    @Test fun substitutesResolveOfflineWithoutRegistryAndRemainAccessibleAfterRollover() = runBlocking {
        var year = 2026
        val repo = ProfileRepository(::asset, { _, _, _ -> error("offline") }, { year })
        for ((name, entries) in listOf("Ryo Hirakawa" to 1, "Rafael Câmara" to 4)) {
            val id = repo.resolveDriver(name).id
            val profile = repo.profile(ProfileKind.DRIVER, id).toList().single()
            assertEquals(name, profile.identity.name)
            assertEquals(entries, profile.seasons.single().entries)
            assertEquals("haas", profile.seasons.single().teams.single().id)
            assertTrue(repo.withCurrent(profile, emptyList(), emptyList(), emptyList(), emptyMap()).active)
        }
        year = 2027
        val archived = repo.profile(ProfileKind.DRIVER, "modern-rafael-camara").toList().single()
        assertEquals("CAM", archived.identity.code)
        assertFalse(repo.withCurrent(archived, emptyList(), emptyList(), emptyList(), emptyMap()).active)
    }

    @Test fun completedSnapshotSurvivesListenerGapsAndStaleStandings() = runBlocking {
        val repo = ProfileRepository(::asset, { _, _, _ -> error("offline") })
        val champion = repo.profile(ProfileKind.DRIVER, "modern-andrea-kimi-antonelli").toList().single()
        val stale = DashboardStanding(2, 80f, "Kimi", "Antonelli", "mercedes", "Mercedes", "ANT")
        val shown = repo.withCurrent(champion, listOf(stale), emptyList(), emptyList(), emptyMap())
        assertTrue(shown.active)
        assertEquals(1, shown.championships)
        assertEquals("442", shown.seasons.last().points)
        assertEquals(champion.wins, shown.wins)
        assertEquals(champion.qualifyingFirsts, shown.qualifyingFirsts)
        assertEquals("2025–2026 · completed seasons", shown.coverageLabel)
    }

    @Test fun earlyConstructorParticipationHasNoChampionshipAndFactsAreContextual() = runBlocking {
        val repo = ProfileRepository(::asset, { _, _, _ -> error("no network") })
        val profile = repo.profile(ProfileKind.CONSTRUCTOR, "alta").toList().last()
        assertTrue(profile.complete)
        assertEquals(0, profile.championships)
        assertNull(profile.bestChampionshipPosition)
        assertTrue(profile.seasons.all { it.year < 1958 && it.position == null })
        val tyrrell = repo.profile(ProfileKind.CONSTRUCTOR, "tyrrell").toList().last()
        assertTrue(tyrrell.facts.isNotEmpty())
        assertTrue(tyrrell.facts.flatMap { it.sources }.all { it.url.startsWith("https://") })
    }
    @Test fun activeSeasonUsesBffAndOngoingP1IsNotAnExtraTitle() = runBlocking {
        var calls = 0
        val repo = ProfileRepository(::asset, { _, _, _ -> calls++; error("offline") }, { 2027 })
        val baseline = repo.profile(ProfileKind.DRIVER, "hamilton").toList().last()
        val driver = DashboardStanding(1, 100.5f, "Lewis", "Hamilton", "ferrari", "Ferrari", "HAM")
        val result = RaceResult(1, "HAM", "Lewis Hamilton", "Ferrari", "1:00", "25", 1, "Finished")
        val race = Race(1, "Test GP", "Test", "UK", "Test", "Test", 50, 5.0, 1950,
            java.time.LocalDateTime.of(2027, 1, 1, 12, 0), 0, "1 Jan", false, "", 2025, "", 1,
            SessionStatus.COMPLETED)
        val scheduled = race.copy(id = 2, round = 2, status = SessionStatus.SCHEDULED)
        val enriched = repo.withCurrent(baseline, listOf(driver), emptyList(), listOf(race, scheduled),
            mapOf(1 to RoundResults(raceResults = listOf(result), qualiResults = listOf(QualiResult(1, "HAM", "Lewis Hamilton", "Ferrari")))))
        assertTrue(enriched.active)
        assertEquals(baseline.championships, enriched.championships)
        assertEquals("100.5", enriched.seasons.last().points)
        assertEquals("bff", enriched.seasons.last().source)
        assertFalse(enriched.seasons.last().completed)
        assertEquals("ferrari", enriched.seasons.last().teams.single().id)
        assertEquals(1, enriched.seasons.last().wins)
        assertEquals(0, calls)
        val missing = repo.withCurrent(baseline, listOf(driver), emptyList(), listOf(race, scheduled), emptyMap())
        assertNull(missing.seasons.last().wins)
        assertNotNull(missing.message)
        val final = repo.withCurrent(baseline, listOf(driver), emptyList(), listOf(race), mapOf(1 to RoundResults(raceResults = listOf(result))))
        assertEquals(baseline.championships + 1, final.championships)
    }

    @Test fun futureSeasonsLoadIndependentlyRetryAndKeepValidatedRowsOnFailure() = runBlocking {
        var missing: Int? = 2028
        val calls = mutableListOf<Int>()
        val repo = ProfileRepository(::asset, { year, _, _ ->
            calls += year
            if (year == missing) error("offline")
            val record = CareerSeason(year, 1, "100", wins = 1, qualifyingFirsts = 2, source = "bff")
            ModernCareerSeason(year, mapOf("max_verstappen" to record), mapOf("red_bull" to record), emptyMap(), emptyMap())
        }, { 2029 })
        val failed = repo.profile(ProfileKind.DRIVER, "max_verstappen").toList()
        assertTrue(failed.first().loading)
        assertEquals(2027, failed.last().seasons.last().year)
        assertFalse(failed.last().complete)
        assertFalse(failed.last().loading)
        assertNotNull(failed.last().message)
        assertEquals(listOf(2028, 2027), calls)
        missing = null
        val recovered = repo.profile(ProfileKind.CONSTRUCTOR, "red_bull").toList().last()
        assertEquals(listOf(2028, 2027, 2028), calls)
        assertTrue(recovered.complete)
        missing = 2027
        val retried = repo.profile(ProfileKind.DRIVER, "max_verstappen", refresh = true).toList()
        assertTrue(retried.all { it.wins == 78 && it.complete })
        assertNotNull(retried.last().message)
    }

    @Test fun newEntrantCanBeDiscoveredFromFutureBffWithoutStaticMetadata() = runBlocking {
        val repo = ProfileRepository(::asset, { year, _, resolver ->
            val id = resolver.driver("New Driver").copy(code = "NEW")
            ModernCareerSeason(year, mapOf(id.id to CareerSeason(year, entries = 1)),
                emptyMap(), mapOf(id.id to id), emptyMap())
        }, { 2028 })
        val driver = repo.profile(ProfileKind.DRIVER, "modern-new-driver").toList().single()
        assertEquals("NEW", driver.identity.code)
        assertEquals(2027, driver.seasons.single().year)
        assertTrue(driver.complete)
    }

    @Test fun invalidSnapshotsAndIncompleteRefreshCannotReplaceKnownMetrics() = runBlocking {
        val resolver = ProfileRepository(::asset, { _, _, _ -> error("offline") }).identityResolver()
        val data = JSONObject(asset("historical/modern_careers.json")).getJSONArray("seasons").getJSONObject(0)
        val original = parseCareerSnapshot(data, 2023, resolver)
        data.getJSONArray("drivers").getJSONObject(0).remove("qualifyingFirsts")
        assertFalse(parseCareerSnapshot(data, 2023, resolver).preserves(original))
        assertThrows(IllegalArgumentException::class.java) { parseCareerSnapshot(data, 2024, resolver) }
        data.getJSONArray("drivers").getJSONObject(1).put("position", 1)
        assertThrows(IllegalArgumentException::class.java) { parseCareerSnapshot(data, 2023, resolver) }
        Unit
    }
    @Test fun finalCorrectionIsOptionalSharedAndNeverReplacesFullHistoryWithThinData() = runBlocking {
        var requests = 0
        val repo = ProfileRepository(::asset, { year, _, resolver ->
            requests++
            val data = JSONObject(asset("historical/modern_careers.json")).getJSONArray("seasons")
                .getJSONObject(3)
            data.getJSONArray("drivers").getJSONObject(0).put("points", "443.0")
            val full = parseCareerSnapshot(data, year, resolver)
            if (requests == 1) full else full.copy(drivers = emptyMap())
        }, checkCorrections = true)
        val id = "modern-andrea-kimi-antonelli"
        val initial = repo.profile(ProfileKind.DRIVER, id).toList()
        assertEquals(listOf("442", "443"), initial.map { it.seasons.last().points })
        assertEquals("443", repo.profile(ProfileKind.DRIVER, id).toList().single().seasons.last().points)
        assertEquals(1, requests)
        val retried = repo.profile(ProfileKind.DRIVER, id, refresh = true).toList().single()
        assertEquals("443", retried.seasons.last().points)
        assertNull(retried.message)
        assertTrue(retried.complete)
    }
}
