package com.sana.racedash.data

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.sana.racedash.Race
import com.sana.racedash.Session
import com.sana.racedash.SessionStatus
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.DriverStanding
import com.sana.racedash.data.RaceResult
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class TestingResult(val code: String, val time: String, val laps: Int?)
internal data class FrozenSeason(val races: List<Race>, val results: Map<Int, RoundResults>, val championship: SeasonChampionship?)
data class TestingSession(val name: String, val start: LocalDateTime, val results: List<TestingResult>)

/** One row of a practice classification: best lap and gap to the fastest car. */
data class PracticeResult(
    val position: Int = 0, val driverCode: String = "", val driverName: String = "", val team: String = "",
    val time: String = "", val gap: String = "", val laps: Int = 0
)

data class RoundResults(
    val raceResults:        List<RaceResult>  = emptyList(),
    val qualiResults:       List<QualiResult> = emptyList(),
    val sprintResults:      List<RaceResult>  = emptyList(),
    val sprintQualiResults: List<QualiResult> = emptyList(),
    val telemetry:          TelemetryData     = TelemetryData(),
    val championshipSwing:  ChampionshipSwingData? = null,
    /** Keys "fp1" / "fp2" / "fp3". */
    val practiceResults:    Map<String, List<PracticeResult>> = emptyMap(),
    val awardStats: RoundAwardStats? = null,
    val substituteDrivers: Set<String> = emptySet(),
    val sourceSeason: Int? = null
)

data class QualiResult(
    val position: Int = 0,
    val driverCode: String = "",
    val driverName: String = "",
    val team: String = "",
    val q1: String = "—",
    val q2: String = "—",
    val q3: String = "—",
    /** Best lap minus pole's best lap, seconds; null if unknown. */
    val gapToPole: Double? = null,
    /** "Q1" / "Q2" if knocked out there, else "". */
    val eliminatedIn: String = ""
)

data class StintData(
    val driverCode: String = "",
    val driverName: String = "",
    val team: String = "",
    val compound: String = "UNKNOWN",
    val lapStart: Int = 0,
    val lapEnd: Int = 0,
    val tyreAge: Int = 0,
    val stintNumber: Int = 1,
    val driverNumber: String = ""
)

data class PitStopData(
    val driverCode: String = "",
    val driverName: String = "",
    val team: String = "",
    val lap: Int = 0,
    val stopDuration: Double = 0.0,
    val laneDuration: Double = 0.0,
    val driverNumber: String = ""
)

data class FastestLapData(
    val rank: Int = 0,
    val driverCode: String = "",
    val driverName: String = "",
    val team: String = "",
    val lapTime: String = "",
    val lapNumber: Int = 0,
    val sector1: String = "",
    val sector2: String = "",
    val sector3: String = "",
    val speedTrap: Int = 0
)

data class RaceControlIncident(
    val lap:      Int    = 0,
    val category: String = "",
    val flag:     String = "",
    val message:  String = ""
)

data class TopOvertaker(
    val driverCode: String = "",
    val driverName: String = "",
    val team:       String = "",
    val count:      Int    = 0
)

data class OvertakesSummary(
    val totalOvertakes: Int = 0,
    val topOvertakers:  List<TopOvertaker> = emptyList(),
    val breakdown: List<DriverOvertakes> = emptyList()
)

/** One sample of the session weather; [t] is minutes since the first sample. */
data class WeatherPoint(
    val t: Int, val air: Double, val track: Double, val rain: Boolean, val wind: Double, val humidity: Double
)

data class WeatherSummary(
    val maxTrackTemp: Double  = 0.0,
    val avgAirTemp:   Double  = 0.0,
    val avgWindSpeed: Double  = 0.0,
    val wasWetRace:   Boolean = false,
    val avgHumidity:  Double  = 0.0,
    val timeline:     List<WeatherPoint> = emptyList(),
    val hasWetRace: Boolean = false
)

data class SectorBest(val driverCode: String, val team: String, val s1: Double, val s2: Double, val s3: Double, val ideal: Double)

data class TopSpeed(val driverCode: String, val team: String, val speedTrap: Int, val i1: Int, val i2: Int)

/** Lap durations in seconds, index 0 = lap 1; 0.0 where OpenF1 has no time. */
data class DriverLapTimes(val driverCode: String, val team: String, val laps: List<Double>)

/** Race position at the end of each lap, index 0 = lap 1; 0 where unknown. */
data class DriverPositions(val driverCode: String, val team: String, val positions: List<Int>)

data class ChampionshipSwingEntry(
    val driverCode:    String = "",
    val driverName:    String = "",
    val team:          String = "",
    val pointsStart:   Double = 0.0,
    val pointsCurrent: Double = 0.0,
    val pointsGained:  Double = 0.0,
    val hasSnapshot: Boolean = false,
    val hasPointsGain: Boolean = false
)

data class ChampionshipSwingData(
    val drivers: List<ChampionshipSwingEntry> = emptyList()
)

data class TelemetryData(
    val stints:      List<StintData>      = emptyList(),
    val pitStops:     List<PitStopData>    = emptyList(),
    val fastestLaps:  List<FastestLapData> = emptyList(),
    val raceControl:  List<RaceControlIncident> = emptyList(),
    val overtakes:    OvertakesSummary?    = null,
    val weather:      WeatherSummary?      = null,
    val lapTimes:     List<DriverLapTimes> = emptyList(),
    val sectorBests:  List<SectorBest>     = emptyList(),
    val topSpeeds:    List<TopSpeed>       = emptyList(),
    val positions:    List<DriverPositions> = emptyList(),
    val gapToLeader: List<RaceGapSeries> = emptyList(),
    val lapsLed: List<DriverLapLead> = emptyList(),
    val penaltyDigest: PenaltyDigest? = null,
    val qualifying: QualifyingAnalysis? = null,
    val practicePace: PracticePace? = null
)

/** OpenF1 `gmt_offset` ("08:00:00", "-05:00:00") to seconds; null when missing or malformed. */
internal fun parseGmtOffsetSeconds(raw: String?): Int? {
    if (raw.isNullOrBlank()) return null
    val negative = raw.trim().startsWith("-")
    val parts = raw.trim().removePrefix("-").removePrefix("+").split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val s = parts.getOrNull(2)?.toIntOrNull() ?: 0
    val total = h * 3600 + m * 60 + s
    return if (negative) -total else total
}

/** A Firebase listener flow that re-attaches with backoff after a cancelled read, instead of dying until restart. */
private fun <T> firebaseFlow(block: suspend ProducerScope<Result<T>>.() -> Unit): Flow<Result<T>> =
    callbackFlow(block).retryWhen { _, attempt ->
        delay(minOf(30_000L, 1_000L shl attempt.toInt().coerceAtMost(5)))
        true
    }

/** Listener callbacks run outside any coroutine, so an unexpected payload has to become an error instead of a crash. */
private inline fun <T> parsed(block: () -> T): Result<T> = try {
    Result.Success(block())
} catch (error: Exception) {
    CrashReporting.logBreadcrumb("Unexpected live data shape: ${error.javaClass.simpleName}")
    Result.Error("This data could not be read.")
}

/** Identity + headshot for one driver, from the BFF's `driverProfiles` node (mirrors OpenF1 /drivers). */
data class DriverProfile(
    val code: String,
    val number: Int?,
    val teamName: String,
    val headshotUrl: String,
    val fullName: String = "",
    val teamColour: String = "",
    val season: Int = FirebaseRepository.FALLBACK_SEASON
) {
    /** Image candidates, best first; see [HeadshotUrls]. */
    val headshots: List<String> get() = HeadshotUrls.candidates(teamName, headshotUrl, season, fullName)
}

@OptIn(ExperimentalCoroutinesApi::class)
class FirebaseRepository private constructor(
    private val fixedDatabase: DatabaseReference?,
    private val firebase: FirebaseDatabase?,
    initialSeason: Int?
) {
    constructor(database: DatabaseReference) : this(database, null, FALLBACK_SEASON)

    internal constructor(
        firebase: FirebaseDatabase,
        preferences: com.sana.racedash.SettingsPreferences,
        scope: CoroutineScope,
        onSeasonChanged: () -> Unit
    ) : this(null, firebase, null) {
        scope.launch {
            val cached = try {
                preferences.cachedSeason.first()
            } catch (_: java.io.IOException) {
                null
            }
            selectSeason(resolveActiveSeason(null, cached))
            firebase.getReference("meta/activeSeason").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val previous = selectedSeason.value
                    val next = resolveActiveSeason(snapshot.value, previous)
                    if (next == previous) return
                    selectSeason(next)
                    scope.launch {
                        try {
                            preferences.cacheSeason(next)
                        } catch (error: java.io.IOException) {
                            android.util.Log.w("RaceDash", "Could not retain the season for offline use", error)
                        }
                        onSeasonChanged()
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    CrashReporting.logBreadcrumb("Active season unavailable: code=${error.code}")
                }
            })
        }
    }

    companion object {
        const val FALLBACK_SEASON = 2026
        const val ACTIVE_SEASON = FALLBACK_SEASON
        private val syncedChildren = listOf("calendar", "driverStandings", "constructorStandings",
            "driverProfiles", "resultsByRound", "lastUpdated", "testing", "nextSeasonCalendarYear")
    }

    private val selectedSeason = MutableStateFlow(initialSeason)
    val season = selectedSeason.asStateFlow()
    val activeYear: Int get() = selectedSeason.value ?: FALLBACK_SEASON

    init {
        fixedDatabase?.let { root -> syncedChildren.forEach { root.child(it).keepSynced(true) } }
    }

    private fun seasonRoot(year: Int): DatabaseReference =
        fixedDatabase ?: checkNotNull(firebase).getReference("season_${year}/live_data")

    internal fun selectSeason(year: Int) {
        val previous = selectedSeason.value
        if (previous == year) return
        if (previous != null) syncedChildren.forEach { seasonRoot(previous).child(it).keepSynced(false) }
        syncedChildren.forEach { seasonRoot(year).child(it).keepSynced(true) }
        selectedSeason.value = year
    }

    private suspend fun activeRoot(): DatabaseReference = seasonRoot(season.filterNotNull().first())

    private fun <T> seasonFlow(block: suspend ProducerScope<Result<T>>.(DatabaseReference) -> Unit): Flow<Result<T>> =
        seasonFlowWithYear { database, _ -> block(database) }

    private fun <T> seasonFlowWithYear(block: suspend ProducerScope<Result<T>>.(DatabaseReference, Int) -> Unit): Flow<Result<T>> =
        season.filterNotNull().flatMapLatest { year -> firebaseFlow { block(seasonRoot(year), year) } }

    fun getTestingFlow(): Flow<Result<List<TestingSession>>> = childFlow("testing") { snapshot ->
        snapshot.children.mapNotNull { child ->
            val start = (child.child("dateTime").value as? String)?.let {
                runCatching { parseUtcToLocalDateTime(it) }.getOrNull()
            } ?: return@mapNotNull null
            TestingSession((child.child("name").value as? String).orEmpty(), start,
                child.child("results").children.map { row ->
                    TestingResult((row.child("driverCode").value as? String).orEmpty(),
                        (row.child("time").value as? String).orEmpty(),
                        (row.child("laps").value as? Number)?.toInt())
                })
        }
    }

    internal fun seasonPreview(): Flow<Result<SeasonPreview?>> = childFlow("seasonPreview") { snapshot ->
        (snapshot.value as? Map<*, *>)?.let { value ->
            runCatching { parseSeasonPreview(org.json.JSONObject(value)) }.getOrNull()
        }
    }

    fun getNextSeasonCalendarFlow(): Flow<Result<Int?>> =
        childFlow("nextSeasonCalendarYear") { (it.value as? Number)?.toInt() }

    private fun <T> childFlow(path: String, parse: (DataSnapshot) -> T): Flow<Result<T>> = seasonFlow { root ->
        val ref = root.child(path)
        trySend(Result.Loading)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(parsed { parse(snapshot) })
            }

            override fun onCancelled(error: DatabaseError) {
                trySend(Result.Error(error.message))
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    internal suspend fun wetRounds(year: Int): Set<Int> {
        val root = if (year < FALLBACK_SEASON) firebase?.getReference("archive/$year/wetRaces")
            else seasonRoot(year).child("wetRaces")
        return root?.get()?.await()?.children?.mapNotNull { row ->
            row.key?.toIntOrNull()?.takeIf { row.value == true }
        }?.toSet().orEmpty()
    }

    private fun parseUtcToLocalDateTime(dateTimeStr: String): LocalDateTime {
        // Firebase stores these as naive UTC strings with no 'Z'/offset.
        // Parse as UTC explicitly, then convert to the DEVICE's local zone
        // so all downstream Duration.between(LocalDateTime.now(), ...)
        // comparisons are apples-to-apples.
        val naiveUtc = LocalDateTime.parse(dateTimeStr, DateTimeFormatter.ISO_DATE_TIME)
        return naiveUtc
            .atZone(java.time.ZoneOffset.UTC)
            .withZoneSameInstant(java.time.ZoneId.systemDefault())
            .toLocalDateTime()
    }

    suspend fun getNextRaceOnce(): Race? {
        val database = activeRoot()
        return suspendCancellableCoroutine { cont ->
            val ref = database.child("calendar")
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val races = snapshot.children.mapNotNull { parseRace(it) }
                    val next = races.filter { it.status != SessionStatus.COMPLETED }
                        .minByOrNull { it.raceDateTime }
                        ?: races.maxByOrNull { it.raceDateTime }
                    if (cont.isActive) cont.resume(next)
                }
                override fun onCancelled(error: DatabaseError) {
                    if (cont.isActive) cont.resume(null)
                }
            }
            ref.addListenerForSingleValueEvent(listener)
            cont.invokeOnCancellation { ref.removeEventListener(listener) }
        }
    }

    suspend fun getStandingsOnce(): List<DriverStanding> {
        val database = activeRoot()
        return suspendCancellableCoroutine { cont ->
            val ref = database.child("driverStandings")
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val standings = snapshot.children.mapNotNull { parseDriverStanding(it) }
                    if (cont.isActive) cont.resume(standings)
                }
                override fun onCancelled(error: DatabaseError) {
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
            ref.addListenerForSingleValueEvent(listener)
            cont.invokeOnCancellation { ref.removeEventListener(listener) }
        }
    }

    fun getCalendarFlow(): Flow<Result<List<Race>>> = seasonFlowWithYear { database, year ->
        val ref = database.child("calendar")
        trySend(Result.Loading)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    val races = snapshot.children.mapNotNull { child ->
                        parseRace(child)?.copy(sourceSeason = year)
                    }
                    trySend(Result.Success(races))
                } catch (e: Exception) {
                    trySend(Result.Error(e.message ?: "Failed to load calendar data"))
                }
            }

            override fun onCancelled(error: DatabaseError) {
                CrashReporting.logBreadcrumb(
                    "Firebase read cancelled: code=${error.code}"
                )
                trySend(Result.Error(error.message))
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun getStandingsFlow(): Flow<Result<List<DriverStanding>>> = seasonFlow { database ->
        val ref = database.child("driverStandings")
        trySend(Result.Loading)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    val standings = snapshot.children.mapNotNull { child ->
                        parseDriverStanding(child)
                    }
                    trySend(Result.Success(standings))
                } catch (e: Exception) {
                    trySend(Result.Error(e.message ?: "Failed to load standings"))
                }
            }
            override fun onCancelled(error: DatabaseError) {
                CrashReporting.logBreadcrumb(
                    "Firebase read cancelled: code=${error.code}"
                )
                trySend(Result.Error(error.message))
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun getDriverProfilesFlow(): Flow<Result<Map<String, DriverProfile>>> = seasonFlowWithYear { database, year ->
        trySend(Result.Loading)
        val ref = database.child("driverProfiles")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(parsed { snapshot.children.mapNotNull { c ->
                    val code = c.key?.trim()?.uppercase() ?: return@mapNotNull null
                    code to DriverProfile(
                        season = year,
                        code = code,
                        number = c.child("driverNumber").value?.toString()?.toIntOrNull(),
                        teamName = c.child("teamName").getValue(String::class.java) ?: "",
                        headshotUrl = c.child("headshotUrl").getValue(String::class.java) ?: "",
                        fullName = driverDisplayName(c.child("fullName").getValue(String::class.java).orEmpty().ifBlank {
                            listOf("firstName", "lastName").mapNotNull { c.child(it).value as? String }.joinToString(" ").trim()
                        }),
                        teamColour = c.child("teamColour").getValue(String::class.java) ?: ""
                    )
                }.toMap() })
            }
            override fun onCancelled(error: DatabaseError) {
                trySend(Result.Error(error.message))
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun getResultsByRoundFlow(): Flow<Result<Map<Int, RoundResults>>> = seasonFlowWithYear { database, year ->
        val ref = database.child("resultsByRound")
        trySend(Result.Loading)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    val map = mutableMapOf<Int, RoundResults>()
                    snapshot.children.forEach { roundSnap ->
                        val roundNum = roundSnap.key?.toIntOrNull() ?: return@forEach

                        // One malformed round must not hide the rest of the season.
                        (parsed { parseRound(roundSnap).copy(sourceSeason = year) } as? Result.Success)?.let { map[roundNum] = it.data }
                    }
                    trySend(Result.Success(map))
                } catch (e: Exception) {
                    trySend(Result.Error(e.message ?: "Failed to load results by round"))
                }
            }
            override fun onCancelled(error: DatabaseError) {
                CrashReporting.logBreadcrumb(
                    "Firebase read cancelled: code=${error.code}"
                )
                trySend(Result.Error(error.message))
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    private fun DataSnapshot.roundColumn(index: Int, name: String): DataSnapshot =
        if (hasChild(name)) child(name) else child(index.toString())

    private fun parseRound(roundSnap: DataSnapshot): RoundResults {
        val raceResults = roundSnap.child("raceResults").children.mapNotNull { parseRaceResult(it) }

        val qualiResults = roundSnap.child("qualiResults").children.mapNotNull { r ->
            try {
                QualiResult(
                    position   = r.child("position").getValue(Long::class.java)?.toInt() ?: 0,
                    driverCode = r.child("driverCode").getValue(String::class.java) ?: "",
                    driverName = driverDisplayName(r.child("driverName").getValue(String::class.java).orEmpty()),
                    team       = r.child("team").getValue(String::class.java) ?: "",
                    q1         = r.child("q1").getValue(String::class.java) ?: "—",
                    q2         = r.child("q2").getValue(String::class.java) ?: "—",
                    q3         = r.child("q3").getValue(String::class.java) ?: "—",
                    gapToPole    = r.child("gapToPole").getValue(Double::class.java),
                    eliminatedIn = r.child("eliminatedIn").getValue(String::class.java) ?: ""
                )
            } catch (e: Exception) { null }
        }

        val sprintResults = roundSnap.child("sprintResults").children.mapNotNull { parseRaceResult(it) }

        val sprintQualiResults = roundSnap.child("sprintQualiResults").children.mapNotNull { r ->
            try {
                QualiResult(
                    position   = r.child("position").getValue(Long::class.java)?.toInt() ?: 0,
                    driverCode = r.child("driverCode").getValue(String::class.java) ?: "",
                    driverName = driverDisplayName(r.child("driverName").getValue(String::class.java).orEmpty()),
                    team       = r.child("team").getValue(String::class.java) ?: "",
                    q1         = r.child("q1").getValue(String::class.java) ?: "—",
                    q2         = r.child("q2").getValue(String::class.java) ?: "—",
                    q3         = r.child("q3").getValue(String::class.java) ?: "—",
                    gapToPole    = r.child("gapToPole").getValue(Double::class.java),
                    eliminatedIn = r.child("eliminatedIn").getValue(String::class.java) ?: ""
                )
            } catch (e: Exception) { null }
        }

        val championshipSwingSnap = roundSnap.child("championshipSwing")
        val championshipSwing = if (championshipSwingSnap.exists()) {
            try {
                val drivers = championshipSwingSnap.child("drivers").children.mapNotNull { d ->
                    try {
                        ChampionshipSwingEntry(
                            driverCode    = d.roundColumn(0, "driverCode").getValue(String::class.java) ?: "",
                            driverName    = driverDisplayName(d.roundColumn(1, "driverName").getValue(String::class.java).orEmpty()),
                            team          = d.roundColumn(2, "team").getValue(String::class.java) ?: "",
                            pointsStart   = d.roundColumn(3, "pointsStart").getValue(Double::class.java) ?: 0.0,
                            pointsCurrent = d.roundColumn(4, "pointsCurrent").getValue(Double::class.java) ?: 0.0,
                            pointsGained  = d.roundColumn(5, "pointsGained").getValue(Double::class.java) ?: 0.0,
                            hasSnapshot = d.roundColumn(4, "pointsCurrent").getValue(Double::class.java)?.isFinite() == true,
                            hasPointsGain = d.roundColumn(3, "pointsStart").getValue(Double::class.java)?.isFinite() == true &&
                                d.roundColumn(5, "pointsGained").getValue(Double::class.java)?.isFinite() == true
                        )
                    } catch (e: Exception) { null }
                }
                ChampionshipSwingData(drivers = drivers)
            } catch (e: Exception) { null }
        } else null

        return RoundResults(
            raceResults        = raceResults,
            qualiResults       = qualiResults,
            sprintResults      = sprintResults,
            sprintQualiResults = sprintQualiResults,
            practiceResults    = roundSnap.child("practiceResults").children.associate { fp ->
                (fp.key ?: "") to fp.children.map { r ->
                    PracticeResult(
                        position   = r.roundColumn(0, "position").getValue(Long::class.java)?.toInt() ?: 0,
                        driverCode = r.roundColumn(1, "driverCode").getValue(String::class.java) ?: "",
                        driverName = driverDisplayName(r.roundColumn(2, "driverName").getValue(String::class.java).orEmpty()),
                        team       = r.roundColumn(3, "team").getValue(String::class.java) ?: "",
                        time       = r.roundColumn(4, "time").getValue(String::class.java) ?: "",
                        gap        = r.roundColumn(5, "gap").getValue(String::class.java) ?: "",
                        laps       = r.roundColumn(6, "laps").getValue(Long::class.java)?.toInt() ?: 0
                    )
                }
            },
            telemetry = parseTelemetry(roundSnap.child("telemetry")),
            awardStats = roundSnap.child("awardStats").takeIf { it.exists() }?.let { stats ->
                RoundAwardStats(parseTelemetry(stats), stats.child("pitCrews").children.map { crew ->
                    TeamStopSamples((crew.child("team").value as? String).orEmpty(),
                        crew.child("seconds").children.mapNotNull { (it.value as? Number)?.toDouble()?.takeIf { seconds -> seconds > 0 } })
                })
            },
            substituteDrivers = roundSnap.child("substituteDrivers").children.mapNotNull { it.value as? String }.toSet(),
            championshipSwing = championshipSwing
        )
    }

    /** One completed season for the whole grid. The season pointer never changes the path mid-read. */
    internal suspend fun career(year: Int): Map<*, *> {
        require(year in FALLBACK_SEASON..activeYear)
        return requireNotNull(seasonRoot(year).child("careers").get().await().value as? Map<*, *>)
    }

    internal suspend fun archive(year: Int): FrozenSeason? {
        val root = firebase ?: return null
        if (year !in FALLBACK_SEASON until activeYear) return null
        val frozen = root.getReference("season_$year/bff_meta/final").get().await()
        if (frozen.value != true && year != activeYear - 1) return null
        val calendar = seasonRoot(year).child("calendar").get().await().children.mapNotNull { parseRace(it) }
        if (calendar.isEmpty()) return null
        val results = seasonRoot(year).child("resultsByRound").get().await().children.mapNotNull { snap ->
            snap.key?.toIntOrNull()?.let { round -> (parsed { parseRound(snap) } as? Result.Success)?.let { round to it.data } }
        }.toMap()
        val drivers = seasonRoot(year).child("driverStandings").get().await().children.mapNotNull { parseDriverStanding(it) }
        val teams = seasonRoot(year).child("constructorStandings").get().await().children.mapNotNull { parseConstructorStanding(it) }
        val championship = if (drivers.isEmpty() || teams.isEmpty()) null else SeasonChampionship(
            year, true,
            drivers.map { ChampionshipStanding(it.driverCode, it.position, it.driverName, it.driverCode, it.team, it.points, it.wins.toIntOrNull()) },
            teams.map { ChampionshipStanding(it.teamName, it.position, it.teamName, points = it.points, wins = it.wins.toIntOrNull()) },
            snapshotRound = calendar.filter { it.status == SessionStatus.COMPLETED }.maxOfOrNull { it.round }
        )
        return FrozenSeason(calendar, results, championship)
    }

    fun telemetry(year: Int, round: Int, meetingKey: Int? = null): Flow<Result<TelemetryData>> {
        require(round > 0 && year in 2023..9999)
        val ref = if (year < FALLBACK_SEASON) {
            checkNotNull(firebase).getReference("archive/$year/telemetryByRound/$round")
        } else {
            seasonRoot(year).child("telemetryByRound").child(round.toString())
        }
        return firebaseFlow {
            trySend(Result.Loading)
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val actualMeeting = (snapshot.child("meetingKey").value as? Number)?.toInt()
                    if (year < FALLBACK_SEASON && meetingKey != null && actualMeeting != meetingKey) {
                        trySend(Result.Success(TelemetryData()))
                    } else {
                        trySend(parsed { parseTelemetry(snapshot) })
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    trySend(Result.Error(error.message))
                    close(error.toException())
                }
            }
            ref.addValueEventListener(listener)
            awaitClose { ref.removeEventListener(listener) }
        }
    }

    private fun parseTelemetry(telSnap: DataSnapshot): TelemetryData {

        val stints = telSnap.child("stints").children.mapNotNull { s ->
            try {
                StintData(
                    driverCode  = s.child("driverCode").getValue(String::class.java) ?: "",
                    driverName  = driverDisplayName(s.child("driverName").getValue(String::class.java).orEmpty()),
                    team        = s.child("team").getValue(String::class.java) ?: "",
                    compound    = s.child("compound").getValue(String::class.java) ?: "UNKNOWN",
                    lapStart    = s.child("lapStart").getValue(Long::class.java)?.toInt() ?: 0,
                    lapEnd      = s.child("lapEnd").getValue(Long::class.java)?.toInt() ?: 0,
                    tyreAge     = s.child("tyreAge").getValue(Long::class.java)?.toInt() ?: 0,
                    stintNumber = s.child("stintNumber").getValue(Long::class.java)?.toInt() ?: 1,
                    driverNumber = s.child("driverNumber").getValue(String::class.java) ?: ""
                )
            } catch (e: Exception) { null }
        }

        val pitStops = telSnap.child("pitStops").children.mapNotNull { p ->
            try {
                PitStopData(
                    driverCode   = p.child("driverCode").getValue(String::class.java) ?: "",
                    driverName   = driverDisplayName(p.child("driverName").getValue(String::class.java).orEmpty()),
                    team         = p.child("team").getValue(String::class.java) ?: "",
                    lap          = p.child("lap").getValue(Long::class.java)?.toInt() ?: 0,
                    stopDuration = p.child("stopDuration").getValue(Double::class.java) ?: 0.0,
                    laneDuration = p.child("laneDuration").getValue(Double::class.java) ?: 0.0,
                    driverNumber = p.child("driverNumber").getValue(String::class.java) ?: ""
                )
            } catch (e: Exception) { null }
        }

        val fastestLaps = telSnap.child("fastestLaps").children.mapNotNull { f ->
            try {
                FastestLapData(
                    rank       = f.child("rank").getValue(Long::class.java)?.toInt() ?: 0,
                    driverCode = f.child("driverCode").getValue(String::class.java) ?: "",
                    driverName = driverDisplayName(f.child("driverName").getValue(String::class.java).orEmpty()),
                    team       = f.child("team").getValue(String::class.java) ?: "",
                    lapTime    = f.child("lapTime").getValue(String::class.java) ?: "",
                    lapNumber  = f.child("lapNumber").getValue(Long::class.java)?.toInt() ?: 0,
                    sector1    = f.child("sector1").getValue(String::class.java) ?: "",
                    sector2    = f.child("sector2").getValue(String::class.java) ?: "",
                    sector3    = f.child("sector3").getValue(String::class.java) ?: "",
                    speedTrap  = f.child("speedTrap").getValue(Long::class.java)?.toInt() ?: 0
                )
            } catch (e: Exception) { null }
        }

        val raceControl = telSnap.child("raceControl").children.mapNotNull { rc ->
            try {
                RaceControlIncident(
                    lap      = rc.child("lap").getValue(Long::class.java)?.toInt() ?: 0,
                    category = rc.child("category").getValue(String::class.java) ?: "",
                    flag     = rc.child("flag").getValue(String::class.java) ?: "",
                    message  = rc.child("message").getValue(String::class.java) ?: ""
                )
            } catch (e: Exception) { null }
        }

        val overtakesSnap = telSnap.child("overtakes")
        val overtakes = if (overtakesSnap.child("totalOvertakes").exists()) {
            try {
                val topOvertakers = overtakesSnap.child("topOvertakers").children.mapNotNull { t ->
                    try {
                        TopOvertaker(
                            driverCode = t.child("driverCode").getValue(String::class.java) ?: "",
                            driverName = driverDisplayName(t.child("driverName").getValue(String::class.java).orEmpty()),
                            team       = t.child("team").getValue(String::class.java) ?: "",
                            count      = t.child("count").getValue(Long::class.java)?.toInt() ?: 0
                        )
                    } catch (e: Exception) { null }
                }
                OvertakesSummary(
                    totalOvertakes = overtakesSnap.child("totalOvertakes").getValue(Long::class.java)?.toInt() ?: 0,
                    topOvertakers  = topOvertakers,
                    breakdown = parseOvertakeBreakdown(overtakesSnap.child("breakdown"))
                )
            } catch (e: Exception) { null }
        } else null

        val weatherSnap = telSnap.child("weather")
        val weather = if (weatherSnap.exists()) {
            try {
                WeatherSummary(
                    maxTrackTemp = weatherSnap.child("maxTrackTemp").getValue(Double::class.java) ?: 0.0,
                    avgAirTemp   = weatherSnap.child("avgAirTemp").getValue(Double::class.java) ?: 0.0,
                    avgWindSpeed = weatherSnap.child("avgWindSpeed").getValue(Double::class.java) ?: 0.0,
                    wasWetRace   = weatherSnap.child("wasWetRace").getValue(Boolean::class.java) ?: false,
                    hasWetRace   = weatherSnap.child("wasWetRace").getValue(Boolean::class.java) != null,
                    avgHumidity  = weatherSnap.child("avgHumidity").getValue(Double::class.java) ?: 0.0,
                    timeline     = weatherSnap.child("timeline").children.map { w ->
                        WeatherPoint(
                            t        = w.child("t").getValue(Long::class.java)?.toInt() ?: 0,
                            air      = w.child("air").getValue(Double::class.java) ?: 0.0,
                            track    = w.child("track").getValue(Double::class.java) ?: 0.0,
                            rain     = (w.child("rain").getValue(Long::class.java) ?: 0L) > 0L,
                            wind     = w.child("wind").getValue(Double::class.java) ?: 0.0,
                            humidity = w.child("humidity").getValue(Double::class.java) ?: 0.0
                        )
                    }
                )
            } catch (e: Exception) { null }
        } else null

        return TelemetryData(
            stints      = stints,
            pitStops    = pitStops,
            fastestLaps = fastestLaps,
            raceControl = raceControl,
            overtakes   = overtakes,
            weather     = weather,
            lapTimes    = telSnap.child("lapTimes").children.map { d ->
                DriverLapTimes(
                    driverCode = d.child("driverCode").getValue(String::class.java) ?: "",
                    team       = d.child("team").getValue(String::class.java) ?: "",
                    laps       = d.child("laps").children.map { (it.value as? Number)?.toDouble() ?: 0.0 }
                )
            },
            sectorBests = telSnap.child("sectorBests").children.map { d ->
                SectorBest(
                    driverCode = d.child("driverCode").getValue(String::class.java) ?: "",
                    team       = d.child("team").getValue(String::class.java) ?: "",
                    s1    = d.child("s1").getValue(Double::class.java) ?: 0.0,
                    s2    = d.child("s2").getValue(Double::class.java) ?: 0.0,
                    s3    = d.child("s3").getValue(Double::class.java) ?: 0.0,
                    ideal = d.child("ideal").getValue(Double::class.java) ?: 0.0
                )
            },
            topSpeeds   = telSnap.child("topSpeeds").children.map { d ->
                TopSpeed(
                    driverCode = d.child("driverCode").getValue(String::class.java) ?: "",
                    team       = d.child("team").getValue(String::class.java) ?: "",
                    speedTrap  = d.child("speedTrap").getValue(Long::class.java)?.toInt() ?: 0,
                    i1         = d.child("i1").getValue(Long::class.java)?.toInt() ?: 0,
                    i2         = d.child("i2").getValue(Long::class.java)?.toInt() ?: 0
                )
            },
            gapToLeader = parseRaceGaps(telSnap.child("gapToLeader")),
            lapsLed = parseLapsLed(telSnap.child("lapsLed")),
            penaltyDigest = parsePenaltyDigest(telSnap.child("penaltyDigest")),
            qualifying = parseQualifying(telSnap.child("qualifying")),
            practicePace = parsePracticePace(telSnap.child("practicePace")),
            positions   = telSnap.child("positions").children.map { d ->
                DriverPositions(
                    driverCode = d.child("driverCode").getValue(String::class.java) ?: "",
                    team       = d.child("team").getValue(String::class.java) ?: "",
                    positions  = d.child("positions").children.map { (it.value as? Number)?.toInt() ?: 0 }
                )
            }
        )
    }

    fun getLastUpdatedFlow(): Flow<Result<String>> = seasonFlow { database ->
        val ref = database.child("lastUpdated")
        trySend(Result.Loading)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    val ts = snapshot.getValue(String::class.java) ?: ""
                    trySend(Result.Success(ts))
                } catch (e: Exception) {
                    trySend(Result.Error(e.message ?: "Failed to load last updated timestamp"))
                }
            }
            override fun onCancelled(error: DatabaseError) {
                CrashReporting.logBreadcrumb(
                    "Firebase read cancelled: code=${error.code}"
                )
                trySend(Result.Error(error.message))
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    fun getConstructorStandingsFlow(): Flow<Result<List<ConstructorStanding>>> = seasonFlow { database ->
        val ref = database.child("constructorStandings")
        trySend(Result.Loading)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    val standings = snapshot.children.mapNotNull { parseConstructorStanding(it) }
                    trySend(Result.Success(standings))
                } catch (e: Exception) {
                    trySend(Result.Error(e.message ?: "Failed to load constructor standings"))
                }
            }
            override fun onCancelled(error: DatabaseError) {
                CrashReporting.logBreadcrumb(
                    "Firebase read cancelled: code=${error.code}"
                )
                trySend(Result.Error(error.message))
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    suspend fun getConstructorStandingsOnce(): List<ConstructorStanding> {
        val database = activeRoot()
        return suspendCancellableCoroutine { cont ->
            val ref = database.child("constructorStandings")
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val standings = snapshot.children.mapNotNull { parseConstructorStanding(it) }
                    if (cont.isActive) cont.resume(standings)
                }
                override fun onCancelled(error: DatabaseError) {
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
            ref.addListenerForSingleValueEvent(listener)
            cont.invokeOnCancellation { ref.removeEventListener(listener) }
        }
    }

    suspend fun getCalendarOnce(): List<Race> {
        val database = activeRoot()
        return suspendCancellableCoroutine { cont ->
            val ref = database.child("calendar")
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val races = snapshot.children.mapNotNull { parseRace(it) }
                    if (cont.isActive) cont.resume(races)
                }
                override fun onCancelled(error: DatabaseError) {
                    if (cont.isActive) cont.resume(emptyList())
                }
            }
            ref.addListenerForSingleValueEvent(listener)
            cont.invokeOnCancellation { ref.removeEventListener(listener) }
        }
    }

    /**
     * One race/sprint classification row. Rows written before the backend started
     * including DNF/DNS/DSQ drivers simply lack the extra flags and fall back to
     * "Finished" with no official points.
     */
    private fun parseRaceResult(r: DataSnapshot): RaceResult? = try {
        fun flag(name: String) = r.child(name).getValue(Boolean::class.java) == true
        val status = when {
            flag("dnf") -> "DNF"
            flag("dns") -> "DNS"
            flag("dsq") -> "DSQ"
            r.child("classified").getValue(Boolean::class.java) == false -> "NC"
            else -> "Finished"
        }
        RaceResult(
            position   = r.child("position").getValue(Long::class.java)?.toInt() ?: 0,
            driverCode = r.child("driverCode").getValue(String::class.java) ?: "",
            driverName = driverDisplayName(r.child("driverName").getValue(String::class.java).orEmpty()),
            team       = r.child("team").getValue(String::class.java) ?: "",
            time       = r.child("time").getValue(String::class.java) ?: "",
            points     = "0",
            grid       = r.child("grid").getValue(Long::class.java)?.toInt() ?: 0,
            status     = status,
            officialPoints = r.child("points").getValue(Double::class.java),
            laps = (r.child("laps").value as? Number)?.toInt()
        )
    } catch (e: Exception) { null }

    private fun parseConstructorStanding(child: DataSnapshot): ConstructorStanding? {
        return try {
            val rawPoints = child.child("points").getValue(Any::class.java)?.toString() ?: ""
            val cleanPoints = runCatching { java.math.BigDecimal(rawPoints).stripTrailingZeros().toPlainString() }.getOrDefault("")
            ConstructorStanding(
                position = child.child("position").getValue(Int::class.java)
                    ?: child.child("position").getValue(Long::class.java)?.toInt() ?: 0,
                teamName = child.child("name").getValue(String::class.java) ?: "",
                nationality = child.child("nationality").getValue(String::class.java) ?: "",
                points = cleanPoints,
                wins = child.child("wins").getValue(Int::class.java)?.toString() ?: "",
                positionStart = child.child("positionStart").getValue(Long::class.java)?.toInt() ?: 0
            )
        } catch (e: Exception) { null }
    }

    private fun parseRace(snapshot: DataSnapshot): Race? {
        return try {
            val raceName = snapshot.child("raceName").getValue(String::class.java) ?: ""
            val statusStr = snapshot.child("status").getValue(String::class.java) ?: "SCHEDULED"
            val status = try { SessionStatus.valueOf(statusStr) } catch (e: Exception) { SessionStatus.SCHEDULED }
            val flagEmoji = snapshot.child("flagEmoji").getValue(String::class.java) ?: "🏁"
            val isSprintWeekend = snapshot.child("isSprintWeekend").getValue(Boolean::class.java) ?: false
            val round = snapshot.child("round").getValue(Int::class.java)
                ?: snapshot.child("round").getValue(Long::class.java)?.toInt() ?: 0
            val meetingKey = snapshot.child("meetingKey").getValue(Int::class.java)
                ?: snapshot.child("meetingKey").getValue(Long::class.java)?.toInt() ?: 0

            val sessionsSnapshot = snapshot.child("sessions")
            val sessions = sessionsSnapshot.children.mapNotNull { child ->
                try {
                    val name = child.child("name").getValue(String::class.java) ?: ""
                    val dateTimeStr = child.child("dateTime").getValue(String::class.java) ?: ""
                    val sessionStatusStr = child.child("status").getValue(String::class.java) ?: "SCHEDULED"
                    val sessionStatus = try { SessionStatus.valueOf(sessionStatusStr) } catch (e: Exception) { SessionStatus.SCHEDULED }
                    if (dateTimeStr.isNotEmpty()) {
                        val start = parseUtcToLocalDateTime(dateTimeStr)
                        val dateEndStr = child.child("dateEnd").getValue(String::class.java) ?: ""
                        val minutes = if (dateEndStr.isNotEmpty()) {
                            runCatching {
                                java.time.Duration.between(start, parseUtcToLocalDateTime(dateEndStr)).toMinutes()
                            }.getOrNull()?.takeIf { it in 1..600 }
                        } else null
                        Session(
                            name = name,
                            dateTime = start,
                            durationMinutes = minutes ?: 60,
                            status = sessionStatus,
                            sessionKey = (child.child("sessionKey").value as? Number)?.toInt() ?: 0
                        )
                    } else null
                } catch (e: Exception) { null }
            }.sortedBy { it.dateTime }

            // Find race session datetime - look for session named "Race"
            val raceSession = sessions.firstOrNull { it.name.equals("Race", ignoreCase = true) }
            val rawDate = snapshot.child("date").getValue(String::class.java).orEmpty()
            val raceDateTime = raceSession?.dateTime
                ?: runCatching { parseUtcToLocalDateTime(rawDate) }.getOrElse { LocalDateTime.now() }
            val rawRaceStart = sessionsSnapshot.children.firstOrNull {
                it.child("name").getValue(String::class.java).equals("Race", ignoreCase = true)
            }?.child("dateTime")?.getValue(String::class.java)
            val raceDateUtc = runCatching { utcRaceDate(rawRaceStart ?: rawDate) }.getOrNull()

            Race(
                id = round,
                name = raceName,
                shortName = raceName.replace(" Grand Prix", "").replace(" GP", ""),
                country = snapshot.child("countryName").getValue(String::class.java) ?: "",
                city = snapshot.child("location").getValue(String::class.java) ?: "",
                circuitName = snapshot.child("circuitName").getValue(String::class.java) ?: "",
                // Circuit details not available from OpenF1 — kept as defaults,
                // will be overridden by hardcoded data in ViewModel merge
                laps = 0,
                circuitLengthKm = 0.0,
                firstRaceYear = 0,
                raceDateTime = raceDateTime,
                raceDateUtc = raceDateUtc,
                imageRes = 0,
                displayDate = snapshot.child("date").getValue(String::class.java)?.substringBefore("T") ?: "",
                isSprintWeekend = isSprintWeekend,
                previousWinner = snapshot.child("previousWinner").getValue(String::class.java) ?: "",
                previousWinnerYear = snapshot.child("previousWinnerYear").getValue(Long::class.java)?.toInt()
                    ?: snapshot.child("previousWinnerYear").getValue(Int::class.java) ?: 0,
                flagEmoji = flagEmoji,
                round = round,
                status = status,
                sessions = sessions,
                meetingKey = meetingKey,
                circuitKey = (snapshot.child("circuitKey").value as? Number)?.toInt() ?: 0,
                circuitType = snapshot.child("circuitType").getValue(String::class.java) ?: "",
                circuitImageUrl = snapshot.child("circuitImage").getValue(String::class.java) ?: "",
                officialName = snapshot.child("officialName").getValue(String::class.java) ?: "",
                gmtOffsetSeconds = parseGmtOffsetSeconds(snapshot.child("gmtOffset").getValue(String::class.java))
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun parseDriverStanding(snapshot: DataSnapshot): DriverStanding? {
        return try {
            val firstName = snapshot.child("firstName").getValue(String::class.java) ?: ""
            val lastName = snapshot.child("lastName").getValue(String::class.java) ?: ""
            val rawPoints = snapshot.child("points").getValue(Any::class.java)?.toString() ?: ""
            val cleanPoints = runCatching { java.math.BigDecimal(rawPoints).stripTrailingZeros().toPlainString() }.getOrDefault("")
            DriverStanding(
                position = snapshot.child("position").getValue(Int::class.java)
                    ?: snapshot.child("position").getValue(Long::class.java)?.toInt() ?: 0,
                driverCode = snapshot.child("code").getValue(String::class.java) ?: "",
                driverName = driverDisplayName("$firstName $lastName"),
                team = snapshot.child("constructorName").getValue(String::class.java) ?: "",
                points = cleanPoints,
                wins = snapshot.child("wins").getValue(Int::class.java)?.toString() ?: "",
                positionStart = snapshot.child("positionStart").getValue(Long::class.java)?.toInt() ?: 0
            )
        } catch (e: Exception) {
            null
        }
    }
}
