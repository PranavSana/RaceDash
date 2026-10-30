package com.sana.racedash.data

import com.sana.racedash.DashboardStanding
import com.sana.racedash.Race
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/* ───────── Active season: live BFF data already in memory ───────── */

private fun currentEntry(r: RaceResult): H2HEntry? {
    val grid = r.grid.takeIf { it > 0 }
    return when (r.status) {
        "Finished" -> r.position.takeIf { it > 0 }?.let { H2HEntry(H2HOutcome.CLASSIFIED, it, grid) }
        "DNF" -> H2HEntry(H2HOutcome.RETIRED, grid = grid)
        "NC" -> H2HEntry(H2HOutcome.NOT_CLASSIFIED, grid = grid)
        "DSQ" -> H2HEntry(H2HOutcome.DISQUALIFIED, grid = grid)
        "DNS" -> H2HEntry(H2HOutcome.DID_NOT_START, grid = grid)
        else -> null // unknown status: never guess an outcome
    }
}

/** [identity] maps a full driver name to the canonical career-profile ID; codes only join rows within this one season. */
fun h2hFromCurrent(
    season: Int,
    standings: List<DashboardStanding>,
    resultsByRound: Map<Int, RoundResults>,
    races: List<Race>,
    identity: (String) -> String
): H2HSeason {
    val byCode = LinkedHashMap<String, H2HDriver>()
    standings.forEach { s ->
        val name = "${s.firstName} ${s.lastName}".trim()
        if (s.driverCode.isNotBlank() && name.isNotBlank()) byCode.putIfAbsent(s.driverCode.uppercase(), H2HDriver(identity(name), name, s.driverCode, s.constructorId))
    }
    resultsByRound.values.forEach { round ->
        round.raceResults.forEach { r ->
            if (r.driverCode.isNotBlank() && r.driverName.isNotBlank()) byCode.putIfAbsent(r.driverCode.uppercase(), H2HDriver(identity(r.driverName), r.driverName, r.driverCode, r.team))
        }
    }
    val results = HashMap<String, MutableMap<Int, H2HEntry>>()
    val qualifying = HashMap<String, MutableMap<Int, Int>>()
    resultsByRound.forEach { (round, data) ->
        data.raceResults.forEach { r ->
            val id = byCode[r.driverCode.uppercase()]?.id ?: return@forEach
            currentEntry(r)?.let { results.getOrPut(id) { mutableMapOf() }[round] = it }
        }
        data.qualiResults.forEach { q ->
            val id = byCode[q.driverCode.uppercase()]?.id ?: return@forEach
            if (q.position > 0) qualifying.getOrPut(id) { mutableMapOf() }[round] = q.position
        }
    }
    val raceByRound = races.associateBy { it.round }
    return H2HSeason(
        season, byCode.values.distinctBy { it.id },
        resultsByRound.filterValues { it.raceResults.isNotEmpty() }.keys.sorted().map { round ->
            val race = raceByRound[round]
            H2HRace(round, race?.shortName?.takeIf { it.isNotBlank() } ?: race?.name ?: "Round $round", race?.flagEmoji ?: "🏁")
        },
        results, qualifying.takeIf { it.isNotEmpty() },
        // Official BFF standings, never reconstructed from results.
        standings.mapNotNull { s -> byCode[s.driverCode.uppercase()]?.let { it.id to H2HStanding(s.position, BigDecimal(s.points.toString()).displayPoints()) } }
            .toMap().takeIf { it.isNotEmpty() }
    )
}

/* ───────── Ergast archive (1950–2022) ───────── */

private fun archiveEntry(row: CatalogClassification): H2HEntry? {
    val grid = row.grid?.takeIf { it > 0 }
    row.position?.takeIf { it > 0 }?.let { return H2HEntry(H2HOutcome.CLASSIFIED, it, grid) }
    return when (row.positionText?.trim()?.uppercase()) {
        "R" -> H2HEntry(H2HOutcome.RETIRED, grid = grid)
        "N" -> H2HEntry(H2HOutcome.NOT_CLASSIFIED, grid = grid)
        "D", "E" -> H2HEntry(H2HOutcome.DISQUALIFIED, grid = grid)
        "W", "F" -> H2HEntry(H2HOutcome.DID_NOT_START, grid = grid)
        else -> null
    }
}

/** The archive carries no qualifying results, so qualifying and poles are unavailable for these seasons. */
fun h2hFromArchive(season: CatalogSeason, standings: SeasonChampionship?): H2HSeason {
    val calendar = season.races.associateBy { it.id }
    val drivers = LinkedHashMap<String, H2HDriver>()
    val lastRound = HashMap<String, Int>()
    val results = HashMap<String, MutableMap<Int, H2HEntry>>()
    val raced = sortedSetOf<Int>()
    season.classification.forEach { (raceId, rows) ->
        val race = calendar[raceId]?.takeIf { it.season == season.season } ?: return@forEach // other seasons never leak in
        rows.forEach { row ->
            if (row.driverRef.isBlank()) return@forEach
            val entry = archiveEntry(row) ?: return@forEach
            raced += race.round
            results.getOrPut(row.driverRef) { mutableMapOf() }[race.round] = entry
            if (race.round >= (lastRound[row.driverRef] ?: 0)) {
                lastRound[row.driverRef] = race.round
                drivers[row.driverRef] = H2HDriver(row.driverRef, row.driverName, row.driverCode?.takeIf { it.isNotBlank() }, row.constructorName)
            }
        }
    }
    return H2HSeason(
        season.season, drivers.values.toList(),
        season.races.filter { it.round in raced }.sortedBy { it.round }.map { H2HRace(it.round, it.name, RaceCountryFlags.flag(it.circuit.country)) },
        results, qualifying = null,
        standings = standings?.takeIf { it.season == season.season }?.drivers
            ?.associate { it.id to H2HStanding(it.position, it.points) }?.takeIf { it.isNotEmpty() }
    )
}

/* ───────── OpenF1 (2023 to last completed season) ───────── */

/** "Max VERSTAPPEN" -> "Max Verstappen"; single capitals and mixed-case words are left alone. */
private fun tidyName(name: String) = name.trim().split(' ').joinToString(" ") {
    if (it.length > 1 && it == it.uppercase() && it.any(Char::isLetter)) it.lowercase().replaceFirstChar(Char::titlecase) else it
}

private fun JSONArray.rows(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key) || !has(key)) null else get(key).toString().toBigDecimalOrNull()?.toInt()

/**
 * Race (required) and grid/qualifying (best effort) for every completed Grand Prix in one batched request each.
 * Missing optional data stays unavailable; a failed race-result fetch fails the load so the screen can offer a retry.
 */
internal suspend fun loadOpenF1HeadToHead(
    season: CatalogSeason,
    standings: SeasonChampionship?,
    resolver: ProfileIdentityResolver,
    fetch: suspend (String) -> JSONArray
): H2HSeason {
    val year = season.season
    require(year in OPENF1_FIRST_SEASON until FirebaseRepository.ACTIVE_SEASON && season.races.all { it.season == year }) { "Head to head season unavailable" }
    val races = season.races.filter { it.completed }.sortedBy { it.round }
    require(races.isNotEmpty() && races.all { it.raceSessionKey != null && it.meetingKey != null }) { "Race sessions unavailable" }
    val bySession = races.associateBy { requireNotNull(it.raceSessionKey) }
    val query = bySession.keys.joinToString("&") { "session_key=$it" }

    val entrants = HashMap<Pair<Int, Int>, H2HDriver>() // (session, driver number) -> canonical driver
    fetch("drivers?$query").rows().forEach { row ->
        val session = row.intOrNull("session_key") ?: return@forEach
        val number = row.intOrNull("driver_number") ?: return@forEach
        val name = row.optString("full_name").trim().takeIf { it.isNotEmpty() && it != "null" } ?: return@forEach
        if (session in bySession) {
            val identity = resolver.driver(name) // canonical ID and display name; OpenF1 spells surnames in capitals
            entrants[session to number] = H2HDriver(identity.id, tidyName(identity.name), row.optString("name_acronym").takeIf { it.isNotBlank() && it != "null" }, row.optString("team_name").takeIf { it.isNotBlank() && it != "null" })
        }
    }
    val grids = try {
        fetch("starting_grid?$query").rows().mapNotNull { row ->
            val key = (row.intOrNull("session_key") ?: return@mapNotNull null) to (row.intOrNull("driver_number") ?: return@mapNotNull null)
            row.intOrNull("position")?.takeIf { it > 0 }?.let { key to it }
        }.toMap()
    } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyMap() }

    val results = HashMap<String, MutableMap<Int, H2HEntry>>()
    val raced = sortedSetOf<Int>()
    fetch("session_result?$query").rows().forEach { row ->
        val session = row.intOrNull("session_key") ?: return@forEach
        val number = row.intOrNull("driver_number") ?: return@forEach
        val race = bySession[session] ?: return@forEach
        val driver = entrants[session to number] ?: return@forEach
        val position = row.intOrNull("position")?.takeIf { it > 0 }
        val grid = grids[session to number]
        val entry = when {
            row.optBoolean("dsq", false) -> H2HEntry(H2HOutcome.DISQUALIFIED, grid = grid)
            row.optBoolean("dns", false) -> H2HEntry(H2HOutcome.DID_NOT_START, grid = grid)
            row.optBoolean("dnf", false) -> H2HEntry(H2HOutcome.RETIRED, grid = grid)
            position != null -> H2HEntry(H2HOutcome.CLASSIFIED, position, grid)
            else -> null // no flag and no position: unknown, not a result
        } ?: return@forEach
        raced += race.round
        results.getOrPut(driver.id) { mutableMapOf() }[race.round] = entry
    }
    require(results.isNotEmpty()) { "Race results unavailable" }

    val qualifying = try {
        val sessions = fetch("sessions?year=$year&session_name=Qualifying").rows()
            .filter { it.optString("session_name") == "Qualifying" && !it.optBoolean("is_cancelled", false) }
            .groupBy { it.intOrNull("meeting_key") }
        val roundBySession = races.mapNotNull { race ->
            val quali = sessions[race.meetingKey]?.singleOrNull()?.intOrNull("session_key") ?: return@mapNotNull null
            quali to race
        }.toMap()
        if (roundBySession.isEmpty()) null else {
            val out = HashMap<String, MutableMap<Int, Int>>()
            fetch("session_result?" + roundBySession.keys.joinToString("&") { "session_key=$it" }).rows().forEach { row ->
                val race = roundBySession[row.intOrNull("session_key")] ?: return@forEach
                val number = row.intOrNull("driver_number") ?: return@forEach
                // Qualifying entrants are matched through the same weekend's race entry list (substitutions stay unknown).
                val driver = entrants[(race.raceSessionKey ?: return@forEach) to number] ?: return@forEach
                val position = row.intOrNull("position")?.takeIf { it > 0 } ?: return@forEach
                if (!row.optBoolean("dsq", false) && !row.optBoolean("dns", false)) out.getOrPut(driver.id) { mutableMapOf() }[race.round] = position
            }
            out.takeIf { it.isNotEmpty() }
        }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    return H2HSeason(
        year, entrants.values.distinctBy { it.id }.sortedBy { it.name },
        races.filter { it.round in raced }.map { H2HRace(it.round, it.name, RaceCountryFlags.flag(it.circuit.country)) },
        results, qualifying,
        standings?.takeIf { it.season == year }?.drivers?.associate { resolver.driver(it.name).id to H2HStanding(it.position, it.points) }?.takeIf { it.isNotEmpty() }
    )
}
