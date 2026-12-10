package com.sana.racedash

import com.sana.racedash.data.*
import com.sana.racedash.community.CommunityEditorial
import com.sana.racedash.community.communityArchive
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

class HistoricalDiscoveryTest {
    private val assets = File("src/main/assets/historical")
    private fun json(name: String) = JSONObject(File(assets, name).readText(Charsets.UTF_8))
    private val manifest by lazy { json("seasons.json") }
    private val seasons by lazy { (manifest.getInt("legacyFirstSeason")..manifest.getInt("legacyLastSeason")).map { parseLegacySeason(it, manifest, json("$it.json")) } }
    /** The real bundled 1950–2022 archive, projected exactly as the app does. */
    private val archive by lazy { seasons.flatMap { archiveRaces(it) } }

    @Test fun exactMonthDayFindsEveryRaceOnThatDateAcrossYears() {
        val day = discoveryForDay(archive, LocalDate.of(2026, 10, 30))
        assertTrue(day.exact)
        assertEquals("Today in F1", day.kicker)
        assertEquals(setOf(1988, 2011, 2016, 2022), day.items.map { it.year }.toSet())             // different years, same month/day
        assertTrue(day.items.all { it.date.month.value == 10 && it.date.dayOfMonth == 30 && it.category == DiscoveryCategory.ON_THIS_DAY })
        val senna = day.items.first { it.year == 1988 }
        assertEquals("1988-15-gp", senna.raceId)
        assertEquals("Japanese Grand Prix", senna.title)
        assertEquals("Senna clinched the title with one round left.", senna.context)                // curated note wins over "X won at Y"
        assertEquals("Round 15 · Suzuka", senna.detail)
    }

    @Test fun dailyDefaultIsDeterministicAndAnotherVisitsEveryItem() {
        val today = LocalDate.of(2026, 10, 30)
        val first = discoveryForDay(archive, today)
        repeat(3) { assertEquals(first.items, discoveryForDay(archive, today).items) }             // same day, every launch: same order and default
        assertEquals(4, first.items.map { it.id }.distinct().size)                                  // the rotation keeps all four, so Another cycles through each
        val plain = discoveryForDay(archive, LocalDate.of(2026, 5, 30), emptyMap())                 // a busy day with no curated notes: "<winner> won at <place>."
        assertTrue(plain.items.size > 1 && plain.items.all { it.context.endsWith(".") })
    }

    @Test fun dayWithoutARaceFallsBackToLabelledArchivePicksNeverCalledToday() {
        val taken = archive.map { it.date.monthValue to it.date.dayOfMonth }.toSet()
        val empty = generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(1) }.first { (it.monthValue to it.dayOfMonth) !in taken }
        val day = discoveryForDay(archive, empty)
        assertFalse(day.exact)
        assertEquals("From the archive", day.kicker)
        assertTrue(day.items.isNotEmpty() && day.items.all { it.category == DiscoveryCategory.ARCHIVE })
        assertEquals(day.items, discoveryForDay(archive, empty).items)                              // deterministic for that day too
        assertTrue(day.dateLine(day.items.first()).endsWith(day.items.first().year.toString()))   // shows the event's own date, never today's
    }

    @Test fun maidenWinIsEachCanonicalDriversFirstWinInDateOrder() {
        val maiden = maidenWins(archive)
        fun first(driverRef: String) = maiden.single { it.id.endsWith("-$driverRef") }.raceId
        assertEquals("2007-06-gp", first("hamilton"))                    // Canada 2007
        assertEquals("1985-02-gp", first("senna"))                       // Portugal 1985
        assertEquals("2016-05-gp", first("max_verstappen"))              // Spain 2016
        val winners = archive.flatMap { race -> race.winners.map { it.first } }.toSet()
        assertEquals(winners.size, maiden.size)                          // one per driver ever to win; none duplicated
        assertEquals(maiden.map { it.date }, maiden.map { it.date }.sortedDescending())
    }

    @Test fun randomRaceOnlyPicksCompletedNavigableRacesNotInTheFuture() {
        val today = LocalDate.of(2026, 6, 1)
        fun race(season: Int, round: Int, date: LocalDate, completed: Boolean) =
            ArchiveRace(RaceIdentity(season, round), "GP $season-$round", date, "Circuit", "Place", completed, emptyList())
        val ok = race(2000, 1, LocalDate.of(2000, 3, 1), true)
        val pool = listOf(ok, race(2001, 1, LocalDate.of(2001, 3, 1), false), race(2030, 1, LocalDate.of(2030, 3, 1), true))
        repeat(50) { assertEquals(ok.id, randomRace(pool, today, Random(it))) }
        assertNull(randomRace(pool.drop(1), today))
        assertNull(randomRace(emptyList(), today))
        assertNotNull(randomRace(archive, today))
    }

    @Test fun communityCurationHasSafeClassicNotesAndMarksOutcomeRevealingCollections() {
        val community = communityArchive(archive, LocalDate.of(2026, 12, 7))
        val classics = community.collections.single { it.editorial == CommunityEditorial.CLASSICS }
        assertEquals(CLASSIC_RACES.map { it.raceId }, classics.races.map { it.id })
        fun normalized(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        val resultLanguage = Regex("\\b(won|winner|beat|finished|podium|comeback|charge|margin)\\b")
        for (race in classics.races) {
            val entry = CLASSIC_RACES.single { it.raceId == race.id }
            val note = requireNotNull(entry.spoilerSafeNote) { "Missing safe note for ${race.id}" }
            assertEquals(note, classics.note(race))
            val copy = normalized(note)
            assertFalse("Outcome language in ${race.id}: $note", resultLanguage.containsMatchIn(copy))
            for ((_, winner) in race.winners) {
                val surname = normalized(winner.substringAfterLast(' '))
                assertFalse("Winner surname in ${race.id}: $note", Regex("\\b${Regex.escape(surname)}\\b").containsMatchIn(copy))
            }
        }
        assertEquals(setOf(CommunityEditorial.FIRST_WINS, CommunityEditorial.TITLE_DECIDERS),
            community.collections.map { it.editorial }.filter { it.revealsOutcome }.toSet())
        val firstWins = community.collections.single { it.editorial == CommunityEditorial.FIRST_WINS }
        assertEquals(FEATURED_FIRST_WINS, firstWins.races.map { it.id }.toSet())
    }

    @Test fun curatedCollectionsResolveToRealRacesAndTitleChampionsMatchOfficialStandings() {
        val byId = archive.associateBy { it.id }
        assertTrue(CLASSIC_RACES.size in 8..15)
        (CLASSIC_RACES + TITLE_DECIDERS).forEach { assertNotNull("${it.raceId} is not in the catalog", byId[it.raceId]) }
        assertEquals(CLASSIC_RACES.size, discoveryCollection(archive, DiscoveryCategory.CLASSIC).size)
        assertEquals(TITLE_DECIDERS.size, discoveryCollection(archive, DiscoveryCategory.TITLE).size)
        val bySeason = seasons.associateBy { it.season }
        TITLE_DECIDERS.forEach { entry ->
            val identity = requireNotNull(RaceIdentity.parse(entry.raceId))
            val season = bySeason.getValue(identity.season)
            val official = parseLegacyChampionship(identity.season, json("${identity.season}.json")).drivers.first { it.position == 1 }
            assertEquals("${entry.raceId} champion", official.id, entry.champion)                    // official final standings, never summed race points
            assertTrue("${entry.raceId} must be the last or second-last round", identity.round >= season.races.maxOf { it.round } - 1)
        }
    }
}
