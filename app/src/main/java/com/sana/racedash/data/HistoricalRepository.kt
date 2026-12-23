package com.sana.racedash.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.Context
import java.io.File
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.IOException

/** First season OpenF1 serves without authentication (per the OpenF1 docs). */
const val OPENF1_FIRST_SEASON = 2023

data class HistMeeting(
    val key: Int, val round: Int, val name: String, val circuit: String, val country: String,
    val date: String, val circuitImage: String,
    val location: String = "", val circuitKey: Int? = null, val raceSessionKey: Int? = null, val completed: Boolean = false, val circuitType: String = ""
)
data class HistSession(val key: Int, val name: String, val start: String)
data class HistRow(
    val position: Int, val code: String, val name: String, val team: String,
    val primary: String, val secondary: String, val note: String = ""
)

/**
 * Historical seasons straight from OpenF1 (free for 2023+), fetched on demand with bounded RAM and app-private persistent responses.
 * The live season keeps coming from Firebase; nothing here runs on the hourly workflow.
 */
class HistoricalRepository internal constructor(
    private val client: OpenF1Client,
    private val seasonYear: () -> Int = { FirebaseRepository.FALLBACK_SEASON }
) {
    constructor(context: Context, seasonYear: () -> Int = { FirebaseRepository.FALLBACK_SEASON }) :
        this(OpenF1Client(disk = OpenF1DiskCache(File(context.applicationContext.filesDir, "openf1/v1"))), seasonYear)

    private val winners = MutableStateFlow<Map<Int, String>>(emptyMap())
    internal val loadedWinners = winners.asStateFlow()

    internal suspend fun cachedWinner(session: Int): String? {
        val result = client.cached("session_result?session_key=$session")
            ?.objects()?.firstOrNull { it.optInt("position") == 1 } ?: return null
        val driver = client.cached("drivers?session_key=$session")?.objects()
            ?.firstOrNull { it.optInt("driver_number") == result.optInt("driver_number") } ?: return null
        return driver.optString("name_acronym").takeIf { it.isNotBlank() }
    }

    /** The same GP-session join/date/key ordering is used by the trusted community backfill. */
    suspend fun meetings(year: Int, refresh: Boolean = false): List<HistMeeting> {
        val durable = year < seasonYear()
        return client.validatedBatch(durable) { fetch ->
            val gpSessions = fetch("sessions?year=$year&session_name=Race", refresh).objects()
                .filter { it.optString("session_name") == "Race" && !it.optBoolean("is_cancelled", false) }
                .groupBy { it.getInt("meeting_key") }
            require(gpSessions.values.none { it.size > 1 }) { "Ambiguous Grand Prix session identity" }
            fetch("meetings?year=$year", refresh).objects()
                .filter { !it.optBoolean("is_cancelled", false) && gpSessions[it.getInt("meeting_key")]?.size == 1 }
                .sortedWith(compareBy<JSONObject> { it.getString("date_start") }.thenBy { it.getInt("meeting_key") })
                .mapIndexed { index, meeting ->
                    val race = gpSessions.getValue(meeting.getInt("meeting_key")).single()
                    if (year < seasonYear()) {
                        require(java.time.OffsetDateTime.parse(race.getString("date_end")).year == year) { "Missing historical GP completion metadata" }
                    }
                    val start = race.optString("date_start").takeIf { it.length >= 10 } ?: meeting.getString("date_start")
                    HistMeeting(meeting.getInt("meeting_key"), index + 1, meeting.getString("meeting_name"), meeting.optString("circuit_short_name"),
                        meeting.optString("country_name"), utcRaceDate(start).toString(), "",
                        location = meeting.optString("location"), circuitKey = meeting.optInt("circuit_key").takeIf { it > 0 },
                        raceSessionKey = race.getInt("session_key"), completed = year < seasonYear(), circuitType = meeting.optString("circuit_type"))
                }
        }
    }

    suspend fun sessions(meetingKey: Int, refresh: Boolean = false, year: Int? = null): List<HistSession> =
        client.validatedBatch(year != seasonYear()) { fetch ->
            fetch("sessions?meeting_key=$meetingKey", refresh).objects()
                .filter { !it.optBoolean("is_cancelled", false) }
                .sortedBy { it.optString("date_start") }
                .map { HistSession(it.getInt("session_key"), it.optString("session_name"), it.optString("date_start")) }
        }

    private class Driver(val code: String, val name: String, val team: String)

    private fun drivers(rows: JSONArray): Map<Int, Driver> = rows.objects().associate {
        it.getInt("driver_number") to Driver(it.optString("name_acronym"), driverDisplayName(it.optString("full_name")), it.optString("team_name"))
    }

    /** Classification for any session type: race/sprint (gap, laps down), qualifying (best time, gap to pole), practice (best lap, gap). */
    suspend fun results(session: HistSession, refresh: Boolean = false): List<HistRow> {
        val durable = session.start.take(4).toIntOrNull()?.let { it < seasonYear() } == true
        val (classification, winner) = client.validatedBatch(durable) { fetch ->
            val d = drivers(fetch("drivers?session_key=${session.key}", refresh))
            val rows = fetch("session_result?session_key=${session.key}", refresh).objects()
            val winnerLaps = rows.firstOrNull { it.optInt("position", 0) == 1 }?.optInt("number_of_laps") ?: 0
            val isQuali = session.name.contains("Qualifying")
            val isPractice = session.name.startsWith("Practice")
            var next = (rows.mapNotNull { it.optInt("position", 0).takeIf { p -> p > 0 } }.maxOrNull() ?: 0) + 1
            val classification = rows.sortedBy { r -> r.optInt("position", 0).let { if (it > 0) it else Int.MAX_VALUE } }.map { r ->
                val driver = d[r.optInt("driver_number")] ?: Driver("#${r.optInt("driver_number")}", "Driver ${r.optInt("driver_number")}", "")
                val pos = r.optInt("position", 0).takeIf { it > 0 } ?: next++
                val status = when { r.optBoolean("dsq") -> "DSQ"; r.optBoolean("dns") -> "DNS"; r.optBoolean("dnf") -> "DNF"; else -> "" }
                val dur = r.opt("duration"); val gap = r.opt("gap_to_leader")
                val (primary, secondary) = when {
                    status.isNotEmpty() -> status to ""
                    isQuali -> lastNumber(dur)?.let { lapText(it) }.orEmpty() to (lastNumber(gap)?.takeIf { it > 0 }?.let { "+%.3f".fmt(it) } ?: "")
                    isPractice -> (dur as? Number)?.let { lapText(it.toDouble()) }.orEmpty() to ((gap as? Number)?.toDouble()?.takeIf { it > 0 }?.let { "+%.3f".fmt(it) } ?: "")
                    pos == 1 -> "Winner" to ""
                    else -> {
                        val g = gap
                        val behind = winnerLaps - r.optInt("number_of_laps")
                        when {
                            g is Number -> "+%.3fs".fmt(g.toDouble()) to ""
                            g is String && g.isNotBlank() && g != "null" -> g to ""
                            behind > 0 -> "+$behind LAP${if (behind > 1) "S" else ""}" to ""
                            else -> "" to ""
                        }
                    }
                }
                val pts = r.optDouble("points", 0.0)
                val laps = r.optInt("number_of_laps", -1)
                val note = when {
                    isPractice && laps >= 0 -> if (laps == 1) "1 lap" else "$laps laps"
                    pts > 0 -> "${pts.toInt()} pts"
                    else -> ""
                }
                HistRow(pos, driver.code, driver.name, driver.team, primary, secondary, note)
            }
            val winner = rows.firstOrNull { it.optInt("position") == 1 }
                ?.let { d[it.optInt("driver_number")]?.code }
                ?.takeIf { it.isNotBlank() }
            classification to winner
        }
        if (session.name == "Race" && winner != null) {
            winners.update { it + (session.key to winner) }
        }
        return classification
    }

    /** Timing from a session that ended days ago no longer changes, so it can stay on disk whatever the season. */
    private fun settled(session: HistSession): Boolean =
        runCatching { java.time.OffsetDateTime.parse(session.start).isBefore(java.time.OffsetDateTime.now().minusDays(2)) }.getOrDefault(false)

    suspend fun replay(meetingKey: Int, race: HistSession, sessions: List<HistSession>, refresh: Boolean = false): RaceReplay = withContext(Dispatchers.Default) {
        val grid = sessions.firstOrNull { it.name in if (race.name == "Sprint") setOf("Sprint Qualifying", "Sprint Shootout") else setOf("Qualifying") }
        client.validatedBatch(settled(race)) { fetch -> loadRaceReplay(race.key, grid?.key, meetingKey) { fetch(it, refresh) } }
    }

    suspend fun duelEntries(session: HistSession, refresh: Boolean = false): List<DuelEntry> = withContext(Dispatchers.Default) {
        client.validatedBatch(settled(session)) { fetch -> loadDuelEntries(session.key) { fetch(it, refresh) } }
    }

    suspend fun duel(session: HistSession, a: DuelEntry, b: DuelEntry, refresh: Boolean = false): LapDuel = withContext(Dispatchers.Default) {
        client.validatedBatch(settled(session)) { fetch -> loadLapDuel(session.key, a, b) { fetch(it, refresh) } }
    }

    suspend fun championship(year: Int, races: List<CatalogRace>, refresh: Boolean = false): SeasonChampionship {
        return client.validatedBatch(year < seasonYear()) { fetch ->
            loadOpenF1Championship(year, races) { path ->
                fetch(path, refresh || (year == seasonYear() && path.startsWith("sessions?")))
            }
        }
    }

    suspend fun careerSeason(season: CatalogSeason, resolver: ProfileIdentityResolver, refresh: Boolean = false): ModernCareerSeason {
        require(season.season in OPENF1_FIRST_SEASON until seasonYear())
        val standings = championship(season.season, season.races, refresh)
        return client.validatedBatch(true, publishIf = { result, path -> path in result.validatedPaths }) { fetch ->
            loadModernCareerSeason(season, standings, resolver) { path -> fetch(path, refresh) }
        }
    }

    suspend fun headToHead(season: CatalogSeason, standings: SeasonChampionship?, resolver: ProfileIdentityResolver, refresh: Boolean = false): H2HSeason =
        client.validatedBatch(true) { fetch -> loadOpenF1HeadToHead(season, standings, resolver) { path -> fetch(path, refresh) } }

    suspend fun progression(season: CatalogSeason, category: ProgressionCategory, resolver: ProfileIdentityResolver, refresh: Boolean = false): ChampionshipProgression =
        client.validatedBatch(season.season < seasonYear()) { fetch ->
            loadOpenF1Progression(season, category, resolver) { path -> fetch(path, refresh || (season.season == seasonYear() && path.startsWith("sessions?"))) }
        }

    private fun lastNumber(v: Any?): Double? = when (v) {
        is Number -> v.toDouble()
        is JSONArray -> (0 until v.length()).mapNotNull { (v.opt(it) as? Number)?.toDouble() }.lastOrNull()
        else -> null
    }

    private fun lapText(seconds: Double): String { val m = (seconds / 60).toInt(); return "%d:%06.3f".fmt(m, seconds - m * 60) }
    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
}

/** The shared historical HTTP client: bounded successful responses, with beta endpoint retries. */
internal class OpenF1Client(
    private val request: suspend (String) -> Pair<Int, String> = { path ->
        val connection = (URL("https://api.openf1.org/v1/$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 25_000
        }
        try {
            val status = connection.responseCode
            status to if (status == 200) connection.inputStream.bufferedReader().use { it.readText() } else ""
        } finally {
            connection.disconnect()
        }
    },
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val disk: OpenF1DiskCache? = null
) {
    private val cache = object : LinkedHashMap<String, JSONArray>(96, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONArray>?) = size > 96
    }

    private val requests = Array(16) { Mutex() }

    suspend fun get(path: String, refresh: Boolean = false, durable: Boolean = true): JSONArray = load(path, refresh, durable, null)

    suspend fun cached(path: String): JSONArray? = withContext(Dispatchers.IO) {
        synchronized(cache) { cache[path] } ?: disk?.read(path)
    }

    /** Championship responses are published only after cross-endpoint normalization succeeds. */
    suspend fun <T> validatedBatch(durable: Boolean, publishIf: (T, String) -> Boolean = { _, _ -> true }, block: suspend (suspend (String, Boolean) -> JSONArray) -> T): T {
        val pending = java.util.Collections.synchronizedMap(linkedMapOf<String, JSONArray>()) // loaders may fetch in parallel
        val result = block { path, refresh -> load(path, refresh, durable, pending) }
        withContext(Dispatchers.IO) { pending.forEach { (path, rows) -> if (publishIf(result, path)) publish(path, rows, durable) } }
        return result
    }

    private fun publish(path: String, rows: JSONArray, durable: Boolean) {
        synchronized(cache) { cache[path] = rows }
        if (durable) disk?.write(path, rows)
    }

    private suspend fun load(path: String, refresh: Boolean, durable: Boolean, pending: MutableMap<String, JSONArray>?): JSONArray = withContext(Dispatchers.IO) {
        requests[(path.hashCode() and Int.MAX_VALUE) % requests.size].withLock {
            if (!refresh) {
                synchronized(cache) { cache[path]?.let { return@withLock it } }
                if (durable) disk?.read(path)?.let { rows ->
                    synchronized(cache) { cache[path] = rows }
                    return@withLock rows
                }
            }
            var wait = 1500L
            repeat(4) { attempt ->
                val response = try { request(path) } catch (error: IOException) {
                    if (attempt == 3) throw error
                    null
                }
                if (response != null) {
                    val (status, body) = response
                    when (status) {
                        200 -> {
                            if (!body.trimStart().startsWith("[")) throw IOException("Invalid OpenF1 response")
                            val rows = JSONArray(body)
                            if (rows.length() > 0) {
                                if (pending != null) pending[path] = rows else publish(path, rows, durable)
                            }
                            return@withLock rows
                        }
                        404 -> return@withLock JSONArray()
                        408, 429, 500, 502, 503, 504 -> Unit
                        else -> throw IOException("OpenF1 request failed ($status)")
                    }
                }
                if (attempt < 3) { pause(wait); wait *= 2 }
            }
            throw IOException("OpenF1 is busy, try again in a moment")
        }
    }
}
