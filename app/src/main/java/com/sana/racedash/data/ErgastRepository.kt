package com.sana.racedash.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

/* ── Response Models ── */

data class DriverStanding(
    val position: Int,
    val driverCode: String,
    val driverName: String,
    val team: String,
    val points: String,
    val wins: String,
    /** Championship position before this round; 0 if unknown. */
    val positionStart: Int = 0
) {
    /** Places gained (+) or lost (-) at the latest round. */
    val movement: Int get() = if (positionStart > 0 && position > 0) positionStart - position else 0
}

data class ConstructorStanding(
    val position: Int,
    val teamName: String,
    val nationality: String,
    val points: String,
    val wins: String,
    val positionStart: Int = 0
) {
    val movement: Int get() = if (positionStart > 0 && position > 0) positionStart - position else 0
}

data class RaceResult(
    val position: Int,
    val driverCode: String,
    val driverName: String,
    val team: String,
    val time: String,
    val points: String,
    val grid: Int,
    /** "Finished", "DNF", "DNS", "DSQ" or "NC" (running but not classified). */
    val status: String,
    /** Points awarded by the FIA as reported by OpenF1; null if the backend hasn't supplied them. */
    val officialPoints: Int? = null,
    /** Fractional points where publication can be established. Legacy BFF zeros are ambiguous. */
    val publishedPoints: Double? = officialPoints?.toDouble()
) {
    val isClassifiedFinish: Boolean get() = status == "Finished"
    val started: Boolean get() = status != "DNS"
}

data class QualifyingResult(
    val position: Int,
    val driverCode: String,
    val driverName: String,
    val team: String,
    val q1: String,
    val q2: String,
    val q3: String
)

data class LatestRaceInfo(
    val raceName: String,
    val round: Int,
    val season: String,
    val date: String,
    val results: List<RaceResult>
)

/* ─────────────────────────────────────────────
   HARDCODED 2026 STANDINGS  (after Round 8 — Monaco)
   Source: the-race.com standings table
   Antonelli leads with 100 pts after strong run of wins
───────────────────────────────────────────── */

val FALLBACK_DRIVER_STANDINGS = listOf(
    DriverStanding(1,  "ANT", "Kimi Antonelli",    "Mercedes",         "100", "3"),
    DriverStanding(2,  "RUS", "George Russell",    "Mercedes",         "80",  "2"),
    DriverStanding(3,  "LEC", "Charles Leclerc",   "Ferrari",          "59",  "1"),
    DriverStanding(4,  "NOR", "Lando Norris",      "McLaren",          "51",  "1"),
    DriverStanding(5,  "HAM", "Lewis Hamilton",    "Ferrari",          "51",  "1"),
    DriverStanding(6,  "PIA", "Oscar Piastri",     "McLaren",          "43",  "0"),
    DriverStanding(7,  "VER", "Max Verstappen",    "Red Bull Racing",  "26",  "0"),
    DriverStanding(8,  "BEA", "Oliver Bearman",    "Haas",             "17",  "0"),
    DriverStanding(9,  "GAS", "Pierre Gasly",      "Alpine",           "16",  "0"),
    DriverStanding(10, "LAW", "Liam Lawson",       "Racing Bulls",     "10",  "0"),
    DriverStanding(11, "HAD", "Isack Hadjar",      "Red Bull Racing",  "8",   "0"),
    DriverStanding(12, "COL", "Franco Colapinto",  "Alpine",           "7",   "0"),
    DriverStanding(13, "SAI", "Carlos Sainz",      "Williams",         "6",   "0"),
    DriverStanding(14, "ALO", "Fernando Alonso",   "Aston Martin",     "4",   "0"),
    DriverStanding(15, "ALB", "Alexander Albon",   "Williams",         "2",   "0"),
    DriverStanding(16, "OCO", "Esteban Ocon",      "Haas",             "1",   "0"),
    DriverStanding(17, "STR", "Lance Stroll",      "Aston Martin",     "0",   "0"),
    DriverStanding(18, "LIN", "Arvid Lindblad",    "Racing Bulls",     "0",   "0"),
    DriverStanding(19, "BOR", "Gabriel Bortoleto", "Audi",             "0",   "0"),
    DriverStanding(20, "HUL", "Nico Hulkenberg",   "Audi",             "0",   "0"),
    DriverStanding(21, "BOT", "Valtteri Bottas",   "Cadillac",         "0",   "0"),
    DriverStanding(22, "PER", "Sergio Perez",      "Cadillac",         "0",   "0")
)

val FALLBACK_CONSTRUCTOR_STANDINGS = listOf(
    ConstructorStanding(1,  "Mercedes",        "German",    "180", "5"),
    ConstructorStanding(2,  "Ferrari",         "Italian",   "110", "2"),
    ConstructorStanding(3,  "McLaren",         "British",   "94",  "1"),
    ConstructorStanding(4,  "Red Bull Racing", "Austrian",  "34",  "0"),
    ConstructorStanding(5,  "Haas",            "American",  "18",  "0"),
    ConstructorStanding(6,  "Alpine",          "French",    "23",  "0"),
    ConstructorStanding(7,  "Racing Bulls",    "Italian",   "10",  "0"),
    ConstructorStanding(8,  "Williams",        "British",   "8",   "0"),
    ConstructorStanding(9,  "Aston Martin",    "British",   "4",   "0"),
    ConstructorStanding(10, "Audi",            "German",    "0",   "0"),
    ConstructorStanding(11, "Cadillac",        "American",  "0",   "0")
)

/* ─────────────────────────────────────────────
   REPOSITORY
───────────────────────────────────────────── */

object ErgastRepository {

    private const val OPENF1  = "https://api.openf1.org/v1"
    private const val JOLPICA = "https://api.jolpi.ca/ergast/f1"

    private suspend fun fetchJson(url: String): JSONObject? = withContext(Dispatchers.IO) {
        try { JSONObject(URL(url).readText()) } catch (e: Exception) { null }
    }

    private suspend fun fetchArray(url: String): JSONArray? = withContext(Dispatchers.IO) {
        try { JSONArray(URL(url).readText()) } catch (e: Exception) { null }
    }

    /* ── Driver Standings ──
       Returns hardcoded instantly, then tries to refresh from OpenF1 / Jolpica.
       Call this with a callback pattern from the UI for live updates. */

    fun getDriverStandingsFallback(): List<DriverStanding> = FALLBACK_DRIVER_STANDINGS

    suspend fun getDriverStandingsLive(): List<DriverStanding> {
        // Try OpenF1 championship_drivers endpoint
        val openF1 = tryOpenF1DriverStandings()
        if (openF1.isNotEmpty()) return openF1

        // Try Jolpica 2026
        val jolpica = tryJolpicaDriverStandings()
        if (jolpica.isNotEmpty()) return jolpica

        return FALLBACK_DRIVER_STANDINGS
    }

    suspend fun getDriverStandings(): List<DriverStanding> = getDriverStandingsLive()

    /* ── Constructor Standings ── */

    fun getConstructorStandingsFallback(): List<ConstructorStanding> = FALLBACK_CONSTRUCTOR_STANDINGS

    suspend fun getConstructorStandingsLive(): List<ConstructorStanding> {
        val openF1 = tryOpenF1ConstructorStandings()
        if (openF1.isNotEmpty()) return openF1

        val jolpica = tryJolpicaConstructorStandings()
        if (jolpica.isNotEmpty()) return jolpica

        return FALLBACK_CONSTRUCTOR_STANDINGS
    }

    suspend fun getConstructorStandings(): List<ConstructorStanding> = getConstructorStandingsLive()

    /* ── OpenF1 attempts ── */

    private suspend fun tryOpenF1DriverStandings(): List<DriverStanding> {
        return try {
            val sessions = fetchArray("$OPENF1/sessions?session_name=Race&year=2026") ?: return emptyList()
            if (sessions.length() == 0) return emptyList()
            val sessionKey = sessions.getJSONObject(sessions.length() - 1).getInt("session_key")
            val arr = fetchArray("$OPENF1/championship_drivers?session_key=$sessionKey") ?: return emptyList()
            if (arr.length() == 0) return emptyList()
            (0 until arr.length()).map { i ->
                val s = arr.getJSONObject(i)
                val pts = s.optDouble("points", 0.0)
                DriverStanding(
                    position   = s.optInt("position", i + 1),
                    driverCode = driverNumberToCode(s.optInt("driver_number", 0)),
                    driverName = s.optString("full_name", "Unknown"),
                    team       = s.optString("team_name", "—"),
                    points     = if (pts == pts.toLong().toDouble()) pts.toLong().toString() else pts.toString(),
                    wins       = s.optInt("wins", 0).toString()
                )
            }.sortedBy { it.position }
        } catch (e: Exception) { emptyList() }
    }

    private suspend fun tryOpenF1ConstructorStandings(): List<ConstructorStanding> {
        return try {
            val sessions = fetchArray("$OPENF1/sessions?session_name=Race&year=2026") ?: return emptyList()
            if (sessions.length() == 0) return emptyList()
            val sessionKey = sessions.getJSONObject(sessions.length() - 1).getInt("session_key")
            val arr = fetchArray("$OPENF1/championship_teams?session_key=$sessionKey") ?: return emptyList()
            if (arr.length() == 0) return emptyList()
            (0 until arr.length()).map { i ->
                val s = arr.getJSONObject(i)
                val pts = s.optDouble("points", 0.0)
                ConstructorStanding(
                    position    = s.optInt("position", i + 1),
                    teamName    = s.optString("team_name", "—"),
                    nationality = "—",
                    points      = if (pts == pts.toLong().toDouble()) pts.toLong().toString() else pts.toString(),
                    wins        = s.optInt("wins", 0).toString()
                )
            }.sortedBy { it.position }
        } catch (e: Exception) { emptyList() }
    }

    private suspend fun tryJolpicaDriverStandings(): List<DriverStanding> {
        return try {
            val json = fetchJson("$JOLPICA/2026/driverStandings.json") ?: return emptyList()
            val lists = json.getJSONObject("MRData").getJSONObject("StandingsTable").getJSONArray("StandingsLists")
            if (lists.length() == 0) return emptyList()
            val arr = lists.getJSONObject(0).getJSONArray("DriverStandings")
            (0 until arr.length()).map { i ->
                val e = arr.getJSONObject(i); val d = e.getJSONObject("Driver")
                val c = e.getJSONArray("Constructors")
                DriverStanding(
                    position   = e.getString("position").toIntOrNull() ?: i + 1,
                    driverCode = d.optString("code", d.getString("familyName").take(3).uppercase()),
                    driverName = "${d.getString("givenName")} ${d.getString("familyName")}",
                    team       = if (c.length() > 0) c.getJSONObject(0).getString("name") else "—",
                    points     = e.getString("points"),
                    wins       = e.getString("wins")
                )
            }
        } catch (e: Exception) { emptyList() }
    }

    private suspend fun tryJolpicaConstructorStandings(): List<ConstructorStanding> {
        return try {
            val json = fetchJson("$JOLPICA/2026/constructorStandings.json") ?: return emptyList()
            val lists = json.getJSONObject("MRData").getJSONObject("StandingsTable").getJSONArray("StandingsLists")
            if (lists.length() == 0) return emptyList()
            val arr = lists.getJSONObject(0).getJSONArray("ConstructorStandings")
            (0 until arr.length()).map { i ->
                val e = arr.getJSONObject(i); val c = e.getJSONObject("Constructor")
                ConstructorStanding(
                    position    = e.getString("position").toIntOrNull() ?: i + 1,
                    teamName    = c.getString("name"),
                    nationality = c.getString("nationality"),
                    points      = e.getString("points"),
                    wins        = e.getString("wins")
                )
            }
        } catch (e: Exception) { emptyList() }
    }

    /* ── Race Results ── */

    suspend fun getLatestRaceResults(): LatestRaceInfo? {
        return try {
            val json = fetchJson("$JOLPICA/2026/last/results.json") ?: return null
            val races = json.getJSONObject("MRData").getJSONObject("RaceTable").getJSONArray("Races")
            if (races.length() == 0) return null
            val race = races.getJSONObject(0)
            val arr = race.getJSONArray("Results")
            LatestRaceInfo(
                raceName = race.getString("raceName"),
                round    = race.getString("round").toIntOrNull() ?: 0,
                season   = race.getString("season"),
                date     = race.getString("date"),
                results  = (0 until arr.length()).map { i ->
                    val r = arr.getJSONObject(i)
                    val d = r.getJSONObject("Driver"); val c = r.getJSONObject("Constructor")
                    RaceResult(
                        position   = r.getString("position").toIntOrNull() ?: i + 1,
                        driverCode = d.optString("code", d.getString("familyName").take(3).uppercase()),
                        driverName = "${d.getString("givenName")} ${d.getString("familyName")}",
                        team       = c.getString("name"),
                        time       = r.optJSONObject("Time")?.optString("time") ?: r.optString("status", "DNF"),
                        points     = r.getString("points"),
                        grid       = r.getString("grid").toIntOrNull() ?: 0,
                        status     = r.getString("status")
                    )
                }
            )
        } catch (e: Exception) { null }
    }

    suspend fun getLatestQualifyingResults(): List<QualifyingResult> {
        return try {
            val json = fetchJson("$JOLPICA/2026/last/qualifying.json") ?: return emptyList()
            val races = json.getJSONObject("MRData").getJSONObject("RaceTable").getJSONArray("Races")
            if (races.length() == 0) return emptyList()
            val arr = races.getJSONObject(0).getJSONArray("QualifyingResults")
            (0 until arr.length()).map { i ->
                val q = arr.getJSONObject(i); val d = q.getJSONObject("Driver"); val c = q.getJSONObject("Constructor")
                QualifyingResult(
                    position   = q.getString("position").toIntOrNull() ?: i + 1,
                    driverCode = d.optString("code", d.getString("familyName").take(3).uppercase()),
                    driverName = "${d.getString("givenName")} ${d.getString("familyName")}",
                    team       = c.getString("name"),
                    q1 = q.optString("Q1", "—"), q2 = q.optString("Q2", "—"), q3 = q.optString("Q3", "—")
                )
            }
        } catch (e: Exception) { emptyList() }
    }

    suspend fun getRaceResults(year: Int, round: Int): List<RaceResult> {
        return try {
            val json = fetchJson("$JOLPICA/$year/$round/results.json") ?: return emptyList()
            val races = json.getJSONObject("MRData").getJSONObject("RaceTable").getJSONArray("Races")
            if (races.length() == 0) return emptyList()
            val arr = races.getJSONObject(0).getJSONArray("Results")
            (0 until arr.length()).map { i ->
                val r = arr.getJSONObject(i); val d = r.getJSONObject("Driver"); val c = r.getJSONObject("Constructor")
                RaceResult(
                    position   = r.getString("position").toIntOrNull() ?: i + 1,
                    driverCode = d.optString("code", d.getString("familyName").take(3).uppercase()),
                    driverName = "${d.getString("givenName")} ${d.getString("familyName")}",
                    team       = c.getString("name"),
                    time       = r.optJSONObject("Time")?.optString("time") ?: r.optString("status", "DNF"),
                    points     = r.getString("points"),
                    grid       = r.getString("grid").toIntOrNull() ?: 0,
                    status     = r.getString("status")
                )
            }
        } catch (e: Exception) { emptyList() }
    }

    private fun driverNumberToCode(number: Int): String = when (number) {
        1 -> "VER"; 4 -> "NOR"; 5 -> "BOR"; 6 -> "HAD"; 10 -> "GAS"
        12 -> "ANT"; 14 -> "ALO"; 16 -> "LEC"; 18 -> "STR"; 22 -> "TSU"
        23 -> "ALB"; 27 -> "HUL"; 30 -> "LAW"; 31 -> "OCO"; 38 -> "LIN"
        44 -> "HAM"; 55 -> "SAI"; 63 -> "RUS"; 81 -> "PIA"; 87 -> "BEA"
        43 -> "COL"; 77 -> "BOT"; 11 -> "PER"
        else -> number.toString()
    }
}
