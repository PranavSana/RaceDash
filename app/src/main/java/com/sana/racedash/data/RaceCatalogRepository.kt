package com.sana.racedash.data

import android.content.Context
import com.sana.racedash.Race
import com.sana.racedash.SessionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

/** One lazy catalog. Firestore is only a community ranking projection, never the owner of race history. */
class RaceCatalogRepository(context: Context) {
    private val assets = context.applicationContext.assets
    val historical = HistoricalRepository(context.applicationContext)
    val activeSeason get() = FirebaseRepository.ACTIVE_SEASON
    private var index: JSONObject? = null
    private val lock = Mutex()
    private val cache = object : LinkedHashMap<Int, CatalogSeason>(4, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, CatalogSeason>?) = size > 3
    }

    private fun manifest(): JSONObject = index ?: assets.open("historical/seasons.json").bufferedReader(Charsets.UTF_8)
        .use { JSONObject(it.readText()) }.also { index = it }

    suspend fun availableSeasons(): List<Int> = withContext(Dispatchers.IO) {
        lock.withLock {
            val source = manifest()
            val legacy = source.getJSONArray("seasons").let { years -> (0 until years.length()).map { years.getInt(it) } }
            (legacy + (source.getInt("openF1FirstSeason")..activeSeason)).distinct().sortedDescending()
        }
    }

    @Volatile private var archiveCache: List<ArchiveRace>? = null

    /**
     * Every bundled 1950–2022 race as a light row for history discovery. Parsed once off the main thread; it deliberately
     * bypasses the three-season UI cache so scanning the archive never evicts the season the user is reading.
     */
    suspend fun archive(): List<ArchiveRace> = withContext(Dispatchers.IO) {
        archiveCache ?: run {
            val source = lock.withLock { manifest() }
            val years = source.getJSONArray("seasons").let { values -> (0 until values.length()).map { values.getInt(it) } }
            years.flatMap { archiveRaces(legacy(it, source)) }.also { archiveCache = it }
        }
    }

    /** The legacy/modern cutoff lives here, not in Composables. Current data always comes from the BFF. */
    suspend fun season(year: Int, refresh: Boolean = false): CatalogSeason = withContext(Dispatchers.IO) {
        lock.withLock { cache[year] }?.takeIf { !refresh || year < OPENF1_FIRST_SEASON }?.let { return@withContext it }
        val source = lock.withLock { manifest() }
        val loaded = when (raceCatalogSource(year, activeSeason, source.getInt("legacyLastSeason"))) {
            RaceCatalogSource.KAGGLE_LEGACY -> legacy(year, source)
            RaceCatalogSource.OPENF1 -> modern(year, refresh)
            RaceCatalogSource.BFF -> throw IllegalArgumentException("Use the current BFF overlay for the active season")
        }
        if (loaded.races.isNotEmpty()) lock.withLock { cache[year] = loaded }
        loaded
    }

    /** Standings fail independently from the calendar; legacy values share its three-season cache. */
    suspend fun championship(season: CatalogSeason, refresh: Boolean = false): SeasonChampionship = withContext(Dispatchers.IO) {
        val source = lock.withLock { manifest() }
        if (season.season <= source.getInt("legacyLastSeason")) {
            lock.withLock { cache[season.season]?.championship }?.let { return@withContext it }
            val data = assets.open("historical/${season.season}.json").bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            val loaded = parseLegacyChampionship(season.season, data)
            lock.withLock { cache[season.season]?.let { cache[season.season] = it.copy(championship = loaded) } }
            loaded
        } else {
            historical.championship(season.season, season.races, refresh)
        }
    }

    /** Completed seasons only; the active season is built from live BFF state by [h2hFromCurrent]. Standings may fail independently. */
    suspend fun headToHead(year: Int, resolver: ProfileIdentityResolver, refresh: Boolean = false): H2HSeason {
        require(year < activeSeason) { "Use live data for the active season" }
        val season = season(year, refresh)
        val standings = try { championship(season, refresh) } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { null }
        return if (season.races.all { it.source == RaceCatalogSource.KAGGLE_LEGACY }) h2hFromArchive(season, standings)
        else historical.headToHead(season, standings, resolver, refresh)
    }

    suspend fun progression(season: CatalogSeason, category: ProgressionCategory, resolver: ProfileIdentityResolver?, refresh: Boolean = false): ChampionshipProgression = withContext(Dispatchers.IO) {
        if (!refresh && season.season < activeSeason) lock.withLock { cache[season.season]?.progressions?.get(category) }?.let { return@withContext it }
        val loaded = if (season.season <= 2022) {
            val data = assets.open("historical/${season.season}.json").bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            parseLegacyProgression(season, data, category)
        } else historical.progression(season, category, requireNotNull(resolver), refresh)
        if (season.season < activeSeason) lock.withLock {
            cache[season.season]?.let { cache[season.season] = it.copy(progressions = it.progressions + (category to loaded)) }
        }
        loaded
    }

    suspend fun race(id: String): CatalogRaceDetail {
        val identity = requireNotNull(RaceIdentity.parse(id)) { "Invalid race identity" }
        val season = season(identity.season)
        val race = season.races.firstOrNull { it.identity == identity } ?: throw IllegalArgumentException("Race unavailable")
        return CatalogRaceDetail(race, season.classification[id].orEmpty())
    }

    fun current(races: List<Race>, results: Map<Int, RoundResults>): CatalogSeason = CatalogSeason(activeSeason,
        races.sortedBy { it.round }.map { race ->
            CatalogRace(RaceIdentity(activeSeason, race.round), race.name, race.raceDateTime.toLocalDate(),
                CatalogCircuit(null, race.circuitName, race.city, race.country, race.circuitName), RaceCatalogSource.BFF,
                race.status == SessionStatus.COMPLETED, meetingKey = race.meetingKey.takeIf { it > 0 },
                winnerCode = results[race.round]?.raceResults?.firstOrNull { it.position == 1 }?.driverCode?.takeIf { it.isNotBlank() },
                currentRace = race)
        })

    private fun legacy(year: Int, manifest: JSONObject): CatalogSeason {
        val data = assets.open("historical/$year.json").bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        return parseLegacySeason(year, manifest, data)
    }

    private suspend fun modern(year: Int, refresh: Boolean): CatalogSeason {
        require(year < activeSeason) { "Season unavailable" }
        return CatalogSeason(year, historical.meetings(year, refresh).map { meeting ->
            CatalogRace(RaceIdentity(year, meeting.round), meeting.name, LocalDate.parse(meeting.date),
                CatalogCircuit(meeting.circuitKey?.toString(), meeting.circuit, meeting.location, meeting.country, meeting.circuit),
                RaceCatalogSource.OPENF1, meeting.completed, meetingKey = meeting.key, raceSessionKey = meeting.raceSessionKey)
        })
    }
}

internal fun raceCatalogSource(year: Int, activeSeason: Int, legacyLastSeason: Int): RaceCatalogSource {
    require(year in 1950..activeSeason) { "Season unavailable" }
    return when {
        year == activeSeason -> RaceCatalogSource.BFF
        year <= legacyLastSeason -> RaceCatalogSource.KAGGLE_LEGACY
        else -> RaceCatalogSource.OPENF1
    }
}

internal fun parseLegacySeason(year: Int, manifest: JSONObject, data: JSONObject): CatalogSeason {
    val available = manifest.getJSONArray("seasons")
    require((0 until available.length()).any { available.getInt(it) == year }) { "Season unavailable" }
    require(data.getInt("season") == year && data.getInt("schemaVersion") == 1)
    val fields = manifest.getJSONArray("resultFields").let { names -> (0 until names.length()).associate { names.getString(it) to it } }
    val classifications = mutableMapOf<String, List<CatalogClassification>>()
    val races = data.getJSONArray("races").objects().map { row ->
        val identity = RaceIdentity(year, row.getInt("round"))
        require(row.getString("id") == identity.id && row.getBoolean("completed") && row.getString("sessionKind") == "gp")
        val rows = row.getJSONArray("classification").let { values -> (0 until values.length()).map { i ->
            val value = values.getJSONArray(i)
            fun text(field: String) = value.text(fields.getValue(field))
            fun int(field: String) = text(field)?.toIntOrNull()
            CatalogClassification(text("resultId").orEmpty(), int("position"), requireNotNull(int("positionOrder")), text("positionText"),
                requireNotNull(int("driverId")), text("driverRef").orEmpty(), text("driverCode"), text("driverName").orEmpty(),
                requireNotNull(int("constructorId")), text("constructorRef").orEmpty(), text("constructorName").orEmpty(),
                int("grid"), text("points"), int("laps"), text("status"), text("time"), int("fastestLap"), text("fastestLapTime"), text("fastestLapSpeed"))
        } }.sortedWith(compareBy<CatalogClassification> { it.positionOrder }.thenBy { it.id })
        classifications[identity.id] = rows
        val circuit = row.getJSONObject("circuit")
        val ref = circuit.getString("ref")
        CatalogRace(identity, row.getString("name"), LocalDate.parse(row.getString("date")),
            CatalogCircuit(ref, circuit.getString("name"), circuit.text("location").orEmpty(), circuit.getString("country"), legacyOutline(ref, year)),
            RaceCatalogSource.KAGGLE_LEGACY, true, sourceRaceId = row.getInt("sourceRaceId"),
            winnerCode = rows.firstOrNull { it.position == 1 }?.driverCode)
    }.sortedBy { it.round }
    return CatalogSeason(year, races, classifications)
}

/** Reuse only layouts whose source identity AND era match; other circuits get a neutral fallback. */
internal fun legacyOutline(refOrName: String, year: Int): String? = when (refOrName) {
    "baku", "Baku City Circuit" -> "Baku".takeIf { year >= 2016 }
    "americas", "Circuit of the Americas" -> "Austin".takeIf { year >= 2012 }
    "losail", "Losail International Circuit", "Lusail International Circuit" -> "Lusail".takeIf { year >= 2021 }
    "yas_marina", "Yas Marina Circuit" -> "Yas Marina Circuit".takeIf { year >= 2021 }
    else -> null
}

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.text(index: Int): String? = if (isNull(index)) null else get(index).toString().takeUnless { it == "\\N" || it == "null" || it.isBlank() }
private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).takeUnless { it == "\\N" || it == "null" || it.isBlank() }

/** Same country flags as current RaceDash/BFF; preserve country text and use a flag fallback for unknown names. */
object RaceCountryFlags {
    private val codes by lazy {
        Locale.getISOCountries().associateBy { Locale("", it).getDisplayCountry(Locale.ENGLISH) } +
            mapOf("UK" to "GB", "USA" to "US", "UAE" to "AE", "Korea" to "KR", "Turkey" to "TR")
    }
    fun flag(country: String): String {
        val code = codes[country] ?: return "🏁"
        return code.map { Character.toChars(0x1F1E6 + it.code - 'A'.code).concatToString() }.joinToString("")
    }
}
