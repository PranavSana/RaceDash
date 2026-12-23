package com.sana.racedash.widget

import android.content.Context
import com.sana.racedash.Race
import com.sana.racedash.SessionStatus
import com.sana.racedash.data.*
import com.sana.racedash.data.Result
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.ZoneId
import java.util.Locale

/** A public-data-only snapshot shared by all widget instances; timestamps are UTC epoch milliseconds. */
data class WidgetSnapshot(
    val season: Int = FirebaseRepository.ACTIVE_SEASON,
    val updatedAt: Long = 0,
    val races: List<WidgetRace> = emptyList(),
    val drivers: List<WidgetStanding> = emptyList(),
    val teams: List<WidgetStanding> = emptyList(),
    val lastSession: WidgetSessionResult? = null,
    val timelines: Map<String, List<WidgetTimelinePoint>> = emptyMap(),
    val champions: List<WidgetChampion> = emptyList(),
    val gridDriverIds: Set<String> = emptySet(),
    val gridTeamIds: Set<String> = emptySet()
)
data class WidgetRace(val id: Int, val round: Int, val name: String, val shortName: String,
    val venue: String, val start: Long, val status: SessionStatus, val sessions: List<WidgetSession> = emptyList())
data class WidgetSession(val name: String, val start: Long, val durationMinutes: Long, val status: SessionStatus)
data class WidgetStanding(val id: String, val name: String, val code: String, val team: String,
    val rank: Int?, val points: String?, val wins: String?, val drivers: List<String> = emptyList())
data class WidgetSessionResult(val raceId: Int, val event: String, val session: String, val date: Long, val rows: List<WidgetResult>)
data class WidgetResult(val rank: Int?, val name: String, val code: String, val team: String, val value: String?)
data class WidgetTimelinePoint(val round: Int, val points: String?, val completed: Boolean)
data class WidgetChampion(val id: String, val name: String, val titles: Int, val wins: Int?, val podiums: Int?, val poles: Int?, val coverage: String)
data class WidgetProgress(val completed: Int, val total: Int, val percent: Int)

fun widgetPublishedPoints(raw: String?): String? = raw?.trim()?.replace(",", "")?.takeIf { it.isNotBlank() }
    ?.let { runCatching { BigDecimal(it).stripTrailingZeros().toPlainString() }.getOrNull() }

fun widgetProgress(races: List<WidgetRace>): WidgetProgress {
    val scheduled = races.filter { it.status != SessionStatus.CANCELLED }
    val completed = scheduled.count { it.status == SessionStatus.COMPLETED }
    return WidgetProgress(completed, scheduled.size, if (scheduled.isEmpty()) 0 else completed * 100 / scheduled.size)
}

fun widgetSessionStatus(session: WidgetSession, now: Long): SessionStatus = when {
    session.status in setOf(SessionStatus.CANCELLED, SessionStatus.COMPLETED, SessionStatus.POSTPONED, SessionStatus.DELAYED) -> session.status
    now >= session.start + session.durationMinutes * 60_000 -> SessionStatus.COMPLETED
    now >= session.start -> SessionStatus.LIVE
    else -> session.status
}

fun nextWidgetRace(races: List<WidgetRace>, now: Long = System.currentTimeMillis()): WidgetRace? = races
    .filter { race -> race.status !in setOf(SessionStatus.COMPLETED, SessionStatus.CANCELLED, SessionStatus.POSTPONED) &&
        (race.start > now || race.sessions.any { it.name.equals("Race", true) && widgetSessionStatus(it, now) in setOf(SessionStatus.LIVE, SessionStatus.DELAYED) }) }
    .minByOrNull { it.start }

internal fun mapWidgetSnapshot(
    previous: WidgetSnapshot, races: List<Race>?, drivers: List<DriverStanding>?, teams: List<ConstructorStanding>?,
    results: Map<Int, RoundResults>?, resolver: ProfileIdentityResolver, catalog: RaceCatalogRepository?, now: Long,
    zone: ZoneId = ZoneId.systemDefault()
): WidgetSnapshot {
    // A championship event needs a genuine dated Race session; malformed/testing entries cannot become a Grand Prix.
    val validRaces = races?.filter { it.round > 0 && it.sessions.any { session -> session.name.equals("Race", true) } }
    val mappedRaces = validRaces?.map { race ->
        WidgetRace(race.id, race.round, race.name, race.shortName, race.circuitName,
            race.raceDateTime.atZone(zone).toInstant().toEpochMilli(), race.status,
            race.sessions.map { WidgetSession(it.name, it.dateTime.atZone(zone).toInstant().toEpochMilli(), it.durationMinutes, it.status) })
    }?.sortedBy { it.round } ?: previous.races
    val mappedDrivers = drivers?.filter { it.driverName.isNotBlank() && it.driverCode.isNotBlank() }?.map { row ->
        WidgetStanding(resolver.driver(row.driverName).id, row.driverName, row.driverCode, row.team,
            row.position.takeIf { it > 0 }, widgetPublishedPoints(row.points), widgetPublishedPoints(row.wins))
    }?.sortedBy { it.rank ?: Int.MAX_VALUE } ?: previous.drivers
    val mappedTeams = teams?.filter { it.teamName.isNotBlank() }?.map { row ->
        val identity = resolver.constructor(row.teamName)
        WidgetStanding(identity.id, row.teamName, com.sana.racedash.mapConstructorId(row.teamName), row.teamName,
            row.position.takeIf { it > 0 }, widgetPublishedPoints(row.points), widgetPublishedPoints(row.wins),
            mappedDrivers.filter { it.team.isNotBlank() && resolver.constructor(it.team).id == identity.id }.map { it.code })
    }?.sortedBy { it.rank ?: Int.MAX_VALUE } ?: previous.teams
    val candidate = latestWidgetSession(mappedRaces, results.orEmpty(), now)
    val latest = if (results == null && candidate != null && previous.lastSession?.let {
            it.raceId == candidate.raceId && it.session == candidate.session && it.date == candidate.date
        } == true) previous.lastSession else candidate
    val timeline = if (validRaces != null && results != null && catalog != null) {
        val season = catalog.current(validRaces, results)
        val official = SeasonChampionship(previous.season, validRaces.isNotEmpty() && validRaces.all { it.status == SessionStatus.COMPLETED }, mappedDrivers.mapNotNull { row ->
            row.rank?.let { rank -> row.points?.let { points -> ChampionshipStanding(row.id, rank, row.name, row.code, row.team, points) } }
        }, emptyList())
        val progression = currentDriverProgression(season, results, official, resolver)
        progression.series.associate { series ->
            val byRound = series.points.associateBy { it.round }
            series.identity.id to mappedRaces.map { race -> WidgetTimelinePoint(race.round, byRound[race.round]?.points, race.status == SessionStatus.COMPLETED) }
        }
    } else previous.timelines
    return previous.copy(updatedAt = now, races = mappedRaces, drivers = mappedDrivers, teams = mappedTeams, lastSession = latest, timelines = timeline)
}

internal fun latestWidgetSession(races: List<WidgetRace>, results: Map<Int, RoundResults>, now: Long): WidgetSessionResult? {
    val latest = races.flatMap { race -> race.sessions.filter { session ->
        race.status !in setOf(SessionStatus.CANCELLED, SessionStatus.POSTPONED) || session.status == SessionStatus.COMPLETED
    }.map { race to it } }
        .filter { (_, session) -> widgetSessionStatus(session, now) == SessionStatus.COMPLETED }
        .maxByOrNull { (_, session) -> session.start } ?: return null
    val (race, session) = latest
    val round = results[race.round]
    val name = session.name.lowercase(Locale.ROOT)
    fun raceRows(rows: List<RaceResult>) = rows.map { row -> WidgetResult(row.position.takeIf { it > 0 }, row.driverName,
        row.driverCode, row.team, row.time.takeIf { it.isNotBlank() } ?: row.status.takeIf { it != "Finished" }) }
    fun qualiRows(rows: List<QualiResult>) = rows.map { row -> WidgetResult(row.position.takeIf { it > 0 }, row.driverName,
        row.driverCode, row.team, listOf(row.q3, row.q2, row.q1).firstOrNull { it.isNotBlank() && it != "—" }) }
    val rows = when {
        name.contains("sprint") && (name.contains("qualifying") || name.contains("shootout")) -> qualiRows(round?.sprintQualiResults.orEmpty())
        name.contains("qualifying") -> qualiRows(round?.qualiResults.orEmpty())
        name == "sprint" -> raceRows(round?.sprintResults.orEmpty())
        name == "race" -> raceRows(round?.raceResults.orEmpty())
        name.contains("practice") -> {
            val index = name.filter(Char::isDigit).ifEmpty { "1" }
            round?.practiceResults?.get("fp$index").orEmpty().map { row -> WidgetResult(row.position.takeIf { it > 0 }, row.driverName,
                row.driverCode, row.team, row.time.takeIf { it.isNotBlank() }) }
        }
        else -> emptyList()
    }.filter { it.name.isNotBlank() }.sortedBy { it.rank ?: Int.MAX_VALUE }
    return WidgetSessionResult(race.id, race.name, session.name, session.start, rows)
}

/** Render reads only this persisted cache. Network work belongs to the shared worker or app-data publisher. */
object WidgetData {
    private const val PREFS = "widget_public_snapshot_v2"
    private val lock = Mutex()
    @Volatile private var champions: List<WidgetChampion>? = null
    private var profiles: ProfileRepository? = null

    fun read(context: Context): WidgetSnapshot {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("snapshot", null)
        val snapshot = raw?.let { runCatching { decodeWidgetSnapshot(it) }.getOrNull() } ?: WidgetSnapshot()
        return snapshot.copy(champions = champions ?: synchronized(this) {
            champions ?: runCatching { bundledWidgetChampions(context.assets.open("historical/driver_careers.json").bufferedReader().use { it.readText() }) }
                .getOrDefault(emptyList()).also { champions = it }
        })
    }

    fun readPrior(context: Context): WidgetSnapshot? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("previous", null)
            ?.let { runCatching { decodeWidgetSnapshot(it) }.getOrNull() }

    suspend fun publish(context: Context, races: List<Race>? = null, drivers: List<DriverStanding>? = null,
        teams: List<ConstructorStanding>? = null, results: Map<Int, RoundResults>? = null, updatedAt: Long? = null,
        gridProfiles: Map<String, DriverProfile>? = null) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val catalog = RaceCatalogRepository(context.applicationContext)
                val profileRepository = profiles ?: ProfileRepository(context.applicationContext, catalog).also { profiles = it }
                val year = catalog.activeSeason
                val saved = read(context)
                val previous = saved.takeIf { it.season == year } ?: WidgetSnapshot(season = year)
                val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val resolver = profileRepository.identityResolver()
                val availableGrid = gridProfiles?.values?.takeIf { it.isNotEmpty() }
                val snapshot = mapWidgetSnapshot(previous, races, drivers, teams, results,
                    resolver, catalog, System.currentTimeMillis()).copy(
                    gridDriverIds = availableGrid?.flatMap { profile ->
                        listOf(profile.code) + profile.fullName.takeIf { it.isNotBlank() }
                            ?.let { listOf(resolver.driver(it).id) }.orEmpty()
                    }?.toSet() ?: previous.gridDriverIds,
                    gridTeamIds = availableGrid?.mapNotNull { profile ->
                        profile.teamName.takeIf { it.isNotBlank() }?.let { resolver.constructor(it).id }
                    }?.toSet() ?: previous.gridTeamIds,
                    updatedAt = if (races != null && drivers != null && teams != null && results != null) updatedAt ?: 0 else previous.updatedAt)
                preferences.edit().apply {
                    if (saved.season < year && (saved.drivers.isNotEmpty() || saved.teams.isNotEmpty())) {
                        putString("previous", encodeWidgetSnapshot(saved.copy(races = emptyList(), lastSession = null, timelines = emptyMap())))
                    }
                    putString("snapshot", encodeWidgetSnapshot(snapshot))
                }.commit()
            }
        }

    suspend fun refresh(context: Context): Boolean = coroutineScope {
        val repository = (context.applicationContext as com.sana.racedash.RaceDashApplication).raceData
        val season = withTimeoutOrNull(20_000) { repository.season.first { it != null } } ?: return@coroutineScope false
        suspend fun <T> value(flow: Flow<Result<T>>): T? = withTimeoutOrNull(20_000) {
            (flow.first { it !is Result.Loading } as? Result.Success)?.data
        }
        val calendar = async { value(repository.getCalendarFlow()) }
        val drivers = async { value(repository.getStandingsFlow()) }
        val teams = async { value(repository.getConstructorStandingsFlow()) }
        val results = async { value(repository.getResultsByRoundFlow()) }
        val sourceTime = async { value(repository.getLastUpdatedFlow()) }
        val profiles = async { value(repository.getDriverProfilesFlow()) }
        val racesValue = calendar.await()
        val driverValue = drivers.await()
        val teamValue = teams.await()
        val resultValue = results.await()
        val sourceTimestamp = widgetSourceTimestamp(sourceTime.await())
        val grid = profiles.await()
        if (repository.activeYear != season || listOf(racesValue, driverValue, teamValue, resultValue).all { it == null }) {
            return@coroutineScope false
        }
        publish(context, racesValue, driverValue, teamValue, resultValue, sourceTimestamp, grid)
    }
}

internal fun widgetSourceTimestamp(raw: String?): Long? = raw?.takeIf { it.isNotBlank() }?.let { value ->
    runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.LocalDateTime.parse(value).toInstant(java.time.ZoneOffset.UTC).toEpochMilli() }.getOrNull()
}

internal fun bundledWidgetChampions(raw: String): List<WidgetChampion> {
    val root = JSONObject(raw)
    val profiles = root.getJSONObject("profiles")
    return profiles.keys().asSequence().map { profiles.getJSONObject(it) }.mapNotNull { profile ->
        val seasons = profile.getJSONArray("seasons").objects().filter { it.optBoolean("completed", true) }
        val titles = seasons.count { it.optInt("position") == 1 }
        if (titles == 0) return@mapNotNull null
        fun total(key: String): Int? = if (seasons.isEmpty() || seasons.any { it.isNull(key) }) null else seasons.sumOf { it.getInt(key) }
        WidgetChampion(profile.getString("id"), profile.getString("name"), titles, total("wins"), total("podiums"), total("qualifyingFirsts"),
            "Records through " + root.getInt("lastSeason"))
    }.sortedBy { it.name }.toList()
}

internal fun encodeWidgetSnapshot(value: WidgetSnapshot): String = JSONObject().apply {
    put("season", value.season); put("updatedAt", value.updatedAt)
    put("gridDriverIds", JSONArray(value.gridDriverIds))
    put("gridTeamIds", JSONArray(value.gridTeamIds))
    put("races", JSONArray(value.races.map { race -> JSONObject().apply {
        put("id", race.id); put("round", race.round); put("name", race.name); put("shortName", race.shortName); put("venue", race.venue)
        put("start", race.start); put("status", race.status.name)
        put("sessions", JSONArray(race.sessions.map { session -> JSONObject().apply {
            put("name", session.name); put("start", session.start); put("duration", session.durationMinutes); put("status", session.status.name)
        } }))
    } }))
    fun standings(rows: List<WidgetStanding>) = JSONArray(rows.map { row -> JSONObject().apply {
        put("id", row.id); put("name", row.name); put("code", row.code); put("team", row.team); put("rank", row.rank ?: JSONObject.NULL)
        put("points", row.points ?: JSONObject.NULL); put("wins", row.wins ?: JSONObject.NULL); put("drivers", JSONArray(row.drivers))
    } })
    put("drivers", standings(value.drivers)); put("teams", standings(value.teams))
    value.lastSession?.let { result -> put("lastSession", JSONObject().apply {
        put("raceId", result.raceId); put("event", result.event); put("session", result.session); put("date", result.date)
        put("rows", JSONArray(result.rows.map { row -> JSONObject().apply {
            put("rank", row.rank ?: JSONObject.NULL); put("name", row.name); put("code", row.code); put("team", row.team); put("value", row.value ?: JSONObject.NULL)
        } }))
    }) }
    put("timelines", JSONObject().apply { value.timelines.forEach { (id, points) -> put(id, JSONArray(points.map { point -> JSONObject().apply {
        put("round", point.round); put("points", point.points ?: JSONObject.NULL); put("completed", point.completed)
    } })) } })
}.toString()

internal fun decodeWidgetSnapshot(raw: String): WidgetSnapshot {
    val root = JSONObject(raw)
    require(root.getInt("season") in FirebaseRepository.FALLBACK_SEASON..9999)
    fun standings(key: String) = root.optJSONArray(key)?.objects().orEmpty().map { row -> WidgetStanding(
        row.getString("id"), row.getString("name"), row.getString("code"), row.getString("team"), row.nullableInt("rank"),
        widgetPublishedPoints(row.nullableText("points")), widgetPublishedPoints(row.nullableText("wins")),
        row.optJSONArray("drivers")?.let { array -> (0 until array.length()).map { array.getString(it) } }.orEmpty()) }
    val races = root.optJSONArray("races")?.objects().orEmpty().map { race -> WidgetRace(race.getInt("id"), race.getInt("round"),
        race.getString("name"), race.getString("shortName"), race.getString("venue"), race.getLong("start"), SessionStatus.valueOf(race.getString("status")),
        race.getJSONArray("sessions").objects().map { session -> WidgetSession(session.getString("name"), session.getLong("start"), session.getLong("duration"), SessionStatus.valueOf(session.getString("status"))) }) }
    val lastSession = root.optJSONObject("lastSession")?.let { session -> WidgetSessionResult(session.getInt("raceId"), session.getString("event"),
        session.getString("session"), session.getLong("date"), session.getJSONArray("rows").objects().map { row -> WidgetResult(row.nullableInt("rank"),
            row.getString("name"), row.getString("code"), row.getString("team"), row.nullableText("value")) }) }
    val timelines = root.optJSONObject("timelines")?.let { timelines -> timelines.keys().asSequence().associateWith { id ->
        timelines.getJSONArray(id).objects().map { point -> WidgetTimelinePoint(point.getInt("round"), widgetPublishedPoints(point.nullableText("points")), point.getBoolean("completed")) }
    } }.orEmpty()
    fun identifiers(key: String) = root.optJSONArray(key)?.let { ids ->
        (0 until ids.length()).mapTo(mutableSetOf(), ids::getString)
    }.orEmpty()
    return WidgetSnapshot(root.getInt("season"), root.getLong("updatedAt"), races, standings("drivers"),
        standings("teams"), lastSession, timelines, gridDriverIds = identifiers("gridDriverIds"),
        gridTeamIds = identifiers("gridTeamIds"))
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
private fun JSONObject.nullableText(key: String): String? = if (isNull(key)) null else getString(key)
private fun JSONObject.nullableInt(key: String): Int? = if (isNull(key)) null else getInt(key)
