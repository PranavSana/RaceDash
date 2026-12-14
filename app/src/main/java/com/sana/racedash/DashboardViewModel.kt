package com.sana.racedash

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sana.racedash.data.CircuitRepository
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.DriverProfile
import com.sana.racedash.data.DriverStanding
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.data.RoundResults
import com.sana.racedash.data.Result
import com.sana.racedash.data.computeWinsByDriver
import com.sana.racedash.data.computeWinsByTeam
import com.sana.racedash.ui.theme.getTeamColorById
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import com.sana.racedash.data.parseSeasonPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardStanding(
    val position: Int,
    val points: Float,
    val firstName: String,
    val lastName: String,
    val constructorId: String,
    val constructorName: String,
    val driverCode: String,
    val wins: Int = 0,
    val positionStart: Int = 0
) {
    val movement: Int get() = if (positionStart > 0) positionStart - position else 0
}

class DashboardViewModel(
    private val repository: FirebaseRepository,
    context: Context
) : ViewModel() {
    private val appContext = context.applicationContext
    val raceCatalog = com.sana.racedash.data.RaceCatalogRepository(context.applicationContext)
    val careerProfiles = com.sana.racedash.data.ProfileRepository(context.applicationContext, raceCatalog)
    private val notificationPreferences = NotificationPreferences(context.applicationContext)
    private val settingsPreferences = SettingsPreferences(context.applicationContext)

    private val initialSettings = UserSettings()
    val userSettings: StateFlow<UserSettings?> = settingsPreferences.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun offerSpoilerHold(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setOfferSpoilerHold(enabled) }
    }

    fun holdResults(race: Race) {
        val id = com.sana.racedash.data.RaceIdentity(raceCatalog.activeSeason, race.round).id
        val session = race.sessions.firstOrNull { it.name.equals("Race", true) }
        val end = session?.dateTime?.plusMinutes(session.durationMinutes) ?: race.raceDateTime.plusHours(2)
        val until = end.plusDays(7).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        viewModelScope.launch { settingsPreferences.holdResults(id, until) }
    }

    fun revealResults(raceId: String) {
        viewModelScope.launch { settingsPreferences.revealResults(raceId) }
    }

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    fun refresh() {
        com.sana.racedash.widget.WidgetRefresh.request(appContext)

    }

    val testing = repository.getTestingFlow().map { (it as? Result.Success)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    // Scoped to off-season Home. Keep the offline schedule while RTDB reconnects.
    internal val seasonPreview = flow {
        val bundled = runCatching {
            appContext.assets.open("season_preview.json").bufferedReader().use {
                parseSeasonPreview(org.json.JSONObject(it.readText()))
            }
        }.onFailure { android.util.Log.w("RaceDash", "Bundled season preview unavailable", it) }.getOrNull()
        emit(bundled)
        repository.seasonPreview().collect { state ->
            (state as? Result.Success)?.data?.let { emit(it) }
        }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val nextSeasonCalendarYear = repository.getNextSeasonCalendarFlow().map { (it as? Result.Success)?.data }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val calendarResult: StateFlow<Result<List<Race>>> = repository.getCalendarFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    // Expose enriched races for detail screens
    val enrichedRaces: StateFlow<List<Race>> = combine(calendarResult, repository.season) { result, year ->
            if (result is Result.Success) {
                result.data.filter { it.sourceSeason == null || it.sourceSeason == year }.map { CircuitRepository.enrich(it) }
            } else {
                emptyList()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val resultsByRoundResult: StateFlow<Result<Map<Int, RoundResults>>> = repository.getResultsByRoundFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    val resultsByRound: StateFlow<Map<Int, RoundResults>> = combine(resultsByRoundResult, repository.season) { result, year ->
        if (result is Result.Success) result.data.filterValues { it.sourceSeason == null || it.sourceSeason == year }
        else emptyMap()
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val standingsResult: StateFlow<Result<List<DriverStanding>>> = repository.getStandingsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    // Wins are taken from the backend but never shown lower than what the race
    // results prove, so the number is right even before the backend catches up.
    val driverStandings: StateFlow<List<DashboardStanding>> = combine(standingsResult, resultsByRound) { result, rounds ->
        if (result is Result.Success) {
            val provenWins = computeWinsByDriver(rounds)
            result.data.map { s ->
                val names = com.sana.racedash.data.driverDisplayName(s.driverName).split(" ")
                DashboardStanding(
                    position = s.position,
                    points = s.points.replace(",", "").toFloatOrNull() ?: 0f,
                    firstName = names.getOrNull(0) ?: "",
                    lastName = names.drop(1).joinToString(" "),
                    constructorId = mapConstructorId(s.team),
                    constructorName = s.team,
                    driverCode = s.driverCode,
                    wins = maxOf(s.wins.toIntOrNull() ?: 0, provenWins[s.driverCode] ?: 0),
                    positionStart = s.positionStart
                )
            }
        } else {
            emptyList()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val constructorStandingsResult: StateFlow<Result<List<ConstructorStanding>>> = repository.getConstructorStandingsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    val constructorStandings: StateFlow<List<ConstructorStanding>> = combine(constructorStandingsResult, resultsByRound) { result, rounds ->
        if (result is Result.Success) {
            val provenWins = computeWinsByTeam(rounds)
            result.data.map { s ->
                s.copy(wins = maxOf(s.wins.toIntOrNull() ?: 0, provenWins[s.teamName] ?: 0).toString())
            }
        } else {
            emptyList()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ── SETTINGS STATE ─────────────────────────────────────────────────────
    val useLocalTime: StateFlow<Boolean> = settingsPreferences.settings
        .map { it.useLocalTime }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialSettings.useLocalTime)

    val themeMode: StateFlow<ThemeMode> = settingsPreferences.settings
        .map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialSettings.themeMode)

    val hapticsEnabled: StateFlow<Boolean> = settingsPreferences.settings
        .map { it.haptics }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialSettings.haptics)

    val favorites: StateFlow<Favorites> = settingsPreferences.settings
        .map { it.favorites }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialSettings.favorites)

    fun setFavorites(value: Favorites) {
        viewModelScope.launch { settingsPreferences.setFavorites(value) }
    }

    val notificationPrefs: StateFlow<NotificationPrefs> = notificationPreferences.prefs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NotificationPrefs())

    private val _notificationsAvailable = MutableStateFlow(NotificationAvailability.available(appContext))
    val notificationsAvailable = _notificationsAvailable.asStateFlow()

    fun refreshNotificationAvailability() {
        _notificationsAvailable.value = NotificationAvailability.available(appContext)
    }

    init {
        viewModelScope.launch {
            combine(calendarResult, notificationPreferences.prefs, notificationsAvailable) { calendar, prefs, available ->
                when {
                    !available -> emptyList()
                    calendar is Result.Success -> NotificationReminderPlanner.plan(calendar.data, raceCatalog.activeSeason, prefs, java.time.Instant.now())
                    else -> null
                }
            }.distinctUntilChanged().collect { plans ->
                if (plans != null) {
                    try {
                        NotificationScheduler.schedule(appContext, plans)
                        val calendar = (calendarResult.value as? Result.Success)?.data.orEmpty()
                        ResultsReadyTopics.update(appContext, calendar, notificationPreferences.prefs.first())
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        android.util.Log.e("RaceDash", "Could not reschedule session reminders (${error.javaClass.simpleName})")
                    }
                }
            }
        }
    }

    fun setResultsReady(enabled: Boolean) {
        viewModelScope.launch { notificationPreferences.setResultsReady(enabled) }
    }

    fun setNotificationLeadTime(value: NotificationLeadTime) {
        viewModelScope.launch { notificationPreferences.setLeadTime(value) }
    }

    suspend fun markNotificationPermissionRequested() = notificationPreferences.markPermissionRequested()

    fun toggleLocalTime() {
        viewModelScope.launch { settingsPreferences.setUseLocalTime(!useLocalTime.value) }
    }
    fun toggleHaptics() {
        viewModelScope.launch { settingsPreferences.setHaptics(!hapticsEnabled.value) }
    }
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsPreferences.setThemeMode(mode) }
    }
    fun setNotifyRace(v: Boolean) {
        viewModelScope.launch { notificationPreferences.setNotifyRace(v) }
    }
    fun setNotifyQualifying(v: Boolean) {
        viewModelScope.launch { notificationPreferences.setNotifyQualifying(v) }
    }
    fun setNotifySprint(v: Boolean) {
        viewModelScope.launch { notificationPreferences.setNotifySprint(v) }
    }
    fun setNotifySprintQualifying(v: Boolean) {
        viewModelScope.launch { notificationPreferences.setNotifySprintQualifying(v) }
    }

    val driverProfiles: StateFlow<Map<String, DriverProfile>> = repository.getDriverProfilesFlow()
        .map { (it as? Result.Success)?.data ?: emptyMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val lastUpdatedResult: StateFlow<Result<String>> = repository.getLastUpdatedFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    val lastUpdated: StateFlow<String> = lastUpdatedResult
        .map { result ->
            if (result is Result.Success) result.data else ""
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    init {
        com.sana.racedash.widget.WidgetRefresh.ensureScheduled(appContext)
        viewModelScope.launch {
            com.sana.racedash.widget.WidgetRefresh.installed.collectLatest { installed ->
                if (!installed) return@collectLatest
                combine(calendarResult, standingsResult, constructorStandingsResult, resultsByRoundResult, lastUpdatedResult) { calendar, drivers, teams, results, timestamp ->
                    val racesValue = (calendar as? Result.Success)?.data
                    val driversValue = (drivers as? Result.Success)?.data
                    val teamsValue = (teams as? Result.Success)?.data
                    val resultsValue = (results as? Result.Success)?.data
                    val active = repository.activeYear
                    if (racesValue == null || racesValue.any { it.sourceSeason != null && it.sourceSeason != active } ||
                        resultsValue?.values?.any { it.sourceSeason != null && it.sourceSeason != active } == true) false
                    else {
                        com.sana.racedash.widget.WidgetData.publish(appContext, racesValue, driversValue, teamsValue, resultsValue,
                            com.sana.racedash.widget.widgetSourceTimestamp((timestamp as? Result.Success)?.data))
                        true
                    }
                }.collectLatest { changed ->
                    if (changed) {
                        kotlinx.coroutines.delay(350)
                        com.sana.racedash.widget.WidgetRefresh.updateAll(appContext)
                    }
                }
            }
        }
    }

}

internal fun mapConstructorId(team: String): String = ConstructorBrand.resolve(team).id
