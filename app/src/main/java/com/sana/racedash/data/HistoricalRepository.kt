package com.sana.racedash.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    val location: String = "", val circuitKey: Int? = null, val raceSessionKey: Int? = null, val completed: Boolean = false
)
data class HistSession(val key: Int, val name: String, val start: String)
data class HistRow(
    val position: Int, val code: String, val name: String, val team: String,
    val primary: String, val secondary: String, val note: String = ""
)

/**
 * Historical seasons straight from OpenF1 (free for 2023+), fetched on demand and cached in memory.
 * The live season keeps coming from Firebase; nothing here runs on the hourly workflow.
 */
object HistoricalRepository {
    private val client = OpenF1Client()

    private suspend fun get(path: String): JSONArray = client.get(path)

    /** The same GP-session join/date/key ordering is used by the trusted community backfill. */
    suspend fun meetings(year: Int): List<HistMeeting> {
        val gpSessions = get("sessions?year=$year&session_name=Race").objects()
            .filter { it.optString("session_name") == "Race" && !it.optBoolean("is_cancelled", false) }
            .groupBy { it.getInt("meeting_key") }
        require(gpSessions.values.none { it.size > 1 }) { "Ambiguous Grand Prix session identity" }
        return get("meetings?year=$year").objects()
            .filter { !it.optBoolean("is_cancelled", false) && gpSessions[it.getInt("meeting_key")]?.size == 1 }
            .sortedWith(compareBy<JSONObject> { it.getString("date_start") }.thenBy { it.getInt("meeting_key") })
            .mapIndexed { index, meeting ->
                val race = gpSessions.getValue(meeting.getInt("meeting_key")).single()
                if (year < FirebaseRepository.ACTIVE_SEASON) {
                    require(java.time.OffsetDateTime.parse(race.getString("date_end")).year == year) { "Missing historical GP completion metadata" }
                }
                val start = race.optString("date_start").takeIf { it.length >= 10 } ?: meeting.getString("date_start")
                HistMeeting(meeting.getInt("meeting_key"), index + 1, meeting.getString("meeting_name"), meeting.optString("circuit_short_name"),
                    meeting.optString("country_name"), start.take(10), CircuitRepository.imageUrl(meeting.optString("circuit_image")),
                    location = meeting.optString("location"), circuitKey = meeting.optInt("circuit_key").takeIf { it > 0 },
                    raceSessionKey = race.getInt("session_key"), completed = year < FirebaseRepository.ACTIVE_SEASON)
            }
    }

    suspend fun sessions(meetingKey: Int): List<HistSession> =
        get("sessions?meeting_key=$meetingKey").objects()
            .filter { !it.optBoolean("is_cancelled", false) }
            .sortedBy { it.optString("date_start") }
            .map { HistSession(it.getInt("session_key"), it.optString("session_name"), it.optString("date_start")) }

    private class Driver(val code: String, val name: String, val team: String)

    private suspend fun drivers(sessionKey: Int): Map<Int, Driver> =
        get("drivers?session_key=$sessionKey").objects().associate {
            it.getInt("driver_number") to Driver(it.optString("name_acronym"), it.optString("full_name"), it.optString("team_name"))
        }

    /** Classification for any session type: race/sprint (gap, laps down), qualifying (best time, gap to pole), practice (best lap, gap). */
    suspend fun results(session: HistSession): List<HistRow> {
        val d = drivers(session.key)
        val rows = get("session_result?session_key=${session.key}").objects()
        val winnerLaps = rows.firstOrNull { it.optInt("position", 0) == 1 }?.optInt("number_of_laps") ?: 0
        val isQuali = session.name.contains("Qualifying")
        val isPractice = session.name.startsWith("Practice")
        var next = (rows.mapNotNull { it.optInt("position", 0).takeIf { p -> p > 0 } }.maxOrNull() ?: 0) + 1
        return rows.sortedBy { r -> r.optInt("position", 0).let { if (it > 0) it else Int.MAX_VALUE } }.map { r ->
            val driver = d[r.optInt("driver_number")] ?: Driver("#${r.optInt("driver_number")}", "Driver ${r.optInt("driver_number")}", "")
            val pos = r.optInt("position", 0).takeIf { it > 0 } ?: next++
            val status = when { r.optBoolean("dsq") -> "DSQ"; r.optBoolean("dns") -> "DNS"; r.optBoolean("dnf") -> "DNF"; else -> "" }
            val dur = r.opt("duration"); val gap = r.opt("gap_to_leader")
            val (primary, secondary) = when {
                status.isNotEmpty() -> status to ""
                isQuali -> lastNumber(dur)?.let { lapText(it) }.orEmpty() to (lastNumber(gap)?.takeIf { it > 0 }?.let { "+%.3f".format(it) } ?: "")
                isPractice -> (dur as? Number)?.let { lapText(it.toDouble()) }.orEmpty() to ((gap as? Number)?.toDouble()?.takeIf { it > 0 }?.let { "+%.3f".format(it) } ?: "")
                pos == 1 -> "Winner" to ""
                else -> {
                    val g = gap
                    val behind = winnerLaps - r.optInt("number_of_laps")
                    when {
                        g is Number -> "+%.3fs".format(g.toDouble()) to ""
                        g is String && g.isNotBlank() && g != "null" -> g to ""
                        behind > 0 -> "+$behind LAP${if (behind > 1) "S" else ""}" to ""
                        else -> "" to ""
                    }
                }
            }
            val pts = r.optDouble("points", 0.0)
            HistRow(pos, driver.code, driver.name, driver.team, primary, secondary, if (pts > 0) "${pts.toInt()} pts" else "")
        }
    }

    suspend fun championship(year: Int, races: List<CatalogRace>, refresh: Boolean = false): SeasonChampionship {
        val requested = mutableListOf<String>()
        return try {
            loadOpenF1Championship(year, races) { path ->
                requested += path
                client.get(path, refresh || (year == FirebaseRepository.ACTIVE_SEASON && path.startsWith("sessions?")))
            }
        } catch (error: Exception) {
            client.invalidate(requested)
            throw error
        }
    }

    private fun lastNumber(v: Any?): Double? = when (v) {
        is Number -> v.toDouble()
        is JSONArray -> (0 until v.length()).mapNotNull { (v.opt(it) as? Number)?.toDouble() }.lastOrNull()
        else -> null
    }

    private fun lapText(seconds: Double): String { val m = (seconds / 60).toInt(); return "%d:%06.3f".format(m, seconds - m * 60) }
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
    private val pause: suspend (Long) -> Unit = { delay(it) }
) {
    private val cache = object : LinkedHashMap<String, JSONArray>(96, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONArray>?) = size > 96
    }

    suspend fun get(path: String, refresh: Boolean = false): JSONArray {
        synchronized(cache) {
            if (refresh) cache.remove(path) else cache[path]?.let { return it }
        }
        return withContext(Dispatchers.IO) {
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
                            if (rows.length() > 0) synchronized(cache) { cache[path] = rows }
                            return@withContext rows
                        }
                        404 -> return@withContext JSONArray()
                        408, 429, 500, 502, 503, 504 -> Unit
                        else -> throw IOException("OpenF1 request failed ($status)")
                    }
                }
                if (attempt < 3) { pause(wait); wait *= 2 }
            }
            throw IOException("OpenF1 is busy, try again in a moment")
        }
    }

    fun invalidate(paths: List<String>) = synchronized(cache) { paths.forEach { cache.remove(it) } }
}
