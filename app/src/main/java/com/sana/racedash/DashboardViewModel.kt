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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

data class RaceEvent(
    val id: Int,
    val round: Int,
    val raceName: String,
    val circuitName: String,
    val date: String,
    val status: String
)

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
    private val notificationPreferences = NotificationPreferences(context.applicationContext)
    private val settingsPreferences = SettingsPreferences(context.applicationContext)

    // Read once, synchronously, so a user with Spoiler-Free Mode on never sees a
    // flash of spoilers while the stored preference loads. The file is tiny.
    private val initialSettings: UserSettings = runBlocking { settingsPreferences.settings.first() }

    private val _activeThemeColor = MutableStateFlow(Color(0xFFE10600))
    val activeThemeColor: StateFlow<Color> = _activeThemeColor.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _isRefreshing.update { true }
            // Firebase listeners auto-update — we just trigger a brief
            // visual refresh delay to confirm to the user it's working
            kotlinx.coroutines.delay(1200)
            _isRefreshing.update { false }
        }
    }

    fun updateThemeColor(constructorId: String) {
        _activeThemeColor.update { getTeamColorById(constructorId) }
    }

    val calendarResult: StateFlow<Result<List<Race>>> = repository.getCalendarFlow().stickySuccess()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    val raceEvents: StateFlow<List<RaceEvent>> = calendarResult
        .map { result ->
            if (result is Result.Success) {
                result.data.map { race ->
                    RaceEvent(
                        id = race.id,
                        round = race.round,
                        raceName = race.name,
                        circuitName = race.circuitName,
                        date = race.raceDateTime.toString(),
                        status = if (race.status == SessionStatus.COMPLETED) "COMPLETED" else "SCHEDULED"
                    )
                }
            } else {
                emptyList()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Expose enriched races for detail screens
    val enrichedRaces: StateFlow<List<Race>> = calendarResult
        .map { result ->
            if (result is Result.Success) {
                result.data.map { CircuitRepository.enrich(it) }
            } else {
                emptyList()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val resultsByRoundResult: StateFlow<Result<Map<Int, RoundResults>>> = repository.getResultsByRoundFlow().stickySuccess()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    val resultsByRound: StateFlow<Map<Int, RoundResults>> = resultsByRoundResult
        .map { result ->
            if (result is Result.Success) result.data else emptyMap()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val standingsResult: StateFlow<Result<List<DriverStanding>>> = repository.getStandingsFlow().stickySuccess()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    // Wins are taken from the backend but never shown lower than what the race
    // results prove, so the number is right even before the backend catches up.
    val driverStandings: StateFlow<List<DashboardStanding>> = combine(standingsResult, resultsByRound) { result, rounds ->
        if (result is Result.Success) {
            val provenWins = computeWinsByDriver(rounds)
            result.data.map { s ->
                val names = s.driverName.split(" ")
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

    val constructorStandingsResult: StateFlow<Result<List<ConstructorStanding>>> = repository.getConstructorStandingsFlow().stickySuccess()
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
    val spoilerFreeMode: StateFlow<Boolean> = settingsPreferences.settings
        .map { it.spoilerFree }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialSettings.spoilerFree)

    val useLocalTime: StateFlow<Boolean> = settingsPreferences.settings
        .map { it.useLocalTime }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialSettings.useLocalTime)

    val accentLocked: StateFlow<Boolean> = settingsPreferences.settings
        .map { it.accentLocked }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialSettings.accentLocked)

    val notificationPrefs: StateFlow<NotificationPrefs> = notificationPreferences.prefs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NotificationPrefs())

    fun toggleSpoilerFree() {
        viewModelScope.launch { settingsPreferences.setSpoilerFree(!spoilerFreeMode.value) }
    }
    fun toggleLocalTime() {
        viewModelScope.launch { settingsPreferences.setUseLocalTime(!useLocalTime.value) }
    }
    fun toggleAccentLock() {
        viewModelScope.launch { settingsPreferences.setAccentLocked(!accentLocked.value) }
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
    fun resetThemeColor() {
        viewModelScope.launch { settingsPreferences.setAccentLocked(false) }
        _activeThemeColor.update { Color(0xFFE10600) }
    }

    // Override updateThemeColor to respect accent lock
    fun updateThemeColorIfUnlocked(constructorId: String) {
        if (!accentLocked.value) {
            _activeThemeColor.update { getTeamColorById(constructorId) }
        }
    }

    val driverProfiles: StateFlow<Map<String, DriverProfile>> = repository.getDriverProfilesFlow().stickySuccess()
        .map { (it as? Result.Success)?.data ?: emptyMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val lastUpdatedResult: StateFlow<Result<String>> = repository.getLastUpdatedFlow().stickySuccess()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    val lastUpdated: StateFlow<String> = lastUpdatedResult
        .map { result ->
            if (result is Result.Success) result.data else ""
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
}

/** Once data has loaded, a later Loading/Error (reconnect, offline blip) keeps showing it instead of blanking the UI. */
private fun <T> Flow<Result<T>>.stickySuccess(): Flow<Result<T>> = flow {
    var last: Result.Success<T>? = null
    collect { r ->
        if (r is Result.Success) last = r
        emit(last ?: r)
    }
}

internal fun mapConstructorId(team: String): String {
    return when {
        team.contains("McLaren", ignoreCase = true) -> "mclaren"
        team.contains("Red Bull", ignoreCase = true) -> "red_bull_racing"
        team.contains("Ferrari", ignoreCase = true) -> "ferrari"
        team.contains("Mercedes", ignoreCase = true) -> "mercedes"
        team.contains("Audi", ignoreCase = true)     -> "audi"
        team.contains("Cadillac", ignoreCase = true) -> "cadillac"
        team.contains("Racing Bulls", ignoreCase = true) -> "rb"
        team.contains("Alpine", ignoreCase = true)   -> "alpine"
        team.contains("Haas", ignoreCase = true)     -> "haas"
        team.contains("Williams", ignoreCase = true) -> "williams"
        team.contains("Aston Martin", ignoreCase = true) -> "aston_martin"
        else -> team.lowercase().replace(" ", "_")
    }
}
