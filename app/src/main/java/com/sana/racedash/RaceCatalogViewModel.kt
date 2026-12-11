package com.sana.racedash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sana.racedash.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

private data class CatalogRequest(
    val season: Int, val races: List<Race> = emptyList(), val results: Map<Int, RoundResults> = emptyMap(),
    val calendar: Result<List<Race>> = Result.Loading, val refresh: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class RaceCatalogViewModel(
    val repository: RaceCatalogRepository,
    currentRaces: StateFlow<List<Race>>, currentResults: StateFlow<Map<Int, RoundResults>>,
    currentCalendar: StateFlow<Result<List<Race>>>,
    private val profiles: ProfileRepository,
    currentDriverStandings: StateFlow<List<DashboardStanding>>
) : ViewModel() {
    private val activeFlow = repository.seasonUpdates?.filterNotNull() ?: flowOf(repository.activeSeason)
    private val selected = MutableStateFlow(repository.activeSeason)
    val selectedSeason = selected.asStateFlow()
    private val available = MutableStateFlow(listOf(repository.activeSeason))
    val seasons = available.asStateFlow()
    private val indexFailure = MutableStateFlow<String?>(null)
    val seasonError = indexFailure.asStateFlow()
    private val retryVersion = MutableStateFlow(0)
    private val championshipRetry = MutableStateFlow(0)
    private var handledCalendarRetry = 0
    private val progressionRetry = MutableStateFlow(0)
    private val progressionCategoryState = MutableStateFlow(ProgressionCategory.DRIVERS)
    val progressionCategory = progressionCategoryState.asStateFlow()

    val calendar: StateFlow<Result<CatalogSeason>> = combine(selected, currentRaces, currentResults, currentCalendar, activeFlow) { year, races, results, calendar, active ->
        if (year == active) CatalogRequest(year, races, results, calendar) else CatalogRequest(year)
    }.distinctUntilChanged().combine(retryVersion) { request, version ->
        request.copy(refresh = version != handledCalendarRetry).also { handledCalendarRetry = version }
    }
        .flatMapLatest { request ->
            flow<Result<CatalogSeason>> {
                if (request.season == repository.activeSeason) {
                    when {
                        request.races.isNotEmpty() || request.calendar is Result.Success -> emit(Result.Success(repository.current(request.races, request.results)))
                        request.calendar is Result.Error -> emit(Result.Error("Couldn’t load the current calendar. Check your connection."))
                        else -> emit(Result.Loading)
                    }
                } else {
                    emit(Result.Loading)
                    emit(Result.Success(repository.season(request.season, request.refresh)))
                }
            }.catch { emit(Result.Error("Couldn’t load this season. Check your connection and try again.")) }
        }.combine(repository.historical.loadedWinners) { state, winners ->
            if (state is Result.Success && winners.isNotEmpty()) {
                Result.Success(state.data.copy(races = state.data.races.map { race ->
                    val winner = winners[race.raceSessionKey]
                    if (race.source == RaceCatalogSource.OPENF1 && winner != null) race.copy(winnerCode = winner) else race
                }))
            } else state
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    val championship: StateFlow<Result<SeasonChampionship>> = championshipStates(calendar, selected, championshipRetry, repository::championship)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    /** Drivers owns the championship, so progression always follows the active season, whatever season Races has selected. */
    private val activeCalendar: Flow<Result<CatalogSeason>> = combine(currentRaces, currentResults, currentCalendar) { races, results, calendar ->
        when {
            races.isNotEmpty() || calendar is Result.Success -> Result.Success(repository.current(races, results))
            calendar is Result.Error -> Result.Error("Couldn’t load the current calendar. Check your connection.")
            else -> Result.Loading
        }
    }

    val progression = progressionStates(activeCalendar, activeFlow, progressionCategoryState, progressionRetry,
        combine(currentResults, currentDriverStandings, currentRaces) { results, standings, races ->
            results to Result.Success(bffProgressionOrder(repository.activeSeason, standings,
                races.isNotEmpty() && races.all { it.status == SessionStatus.COMPLETED }))
        }, repository.activeSeason, activeYear = { repository.activeSeason }
    ) { season, category, results, standings, refresh ->
        if (season.season == repository.activeSeason && category == ProgressionCategory.DRIVERS) {
            currentDriverProgression(season, results, standings, profiles.identityResolver())
        } else repository.progression(season, category,
            if (season.season >= OPENF1_FIRST_SEASON) profiles.identityResolver() else null, refresh)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    fun selectProgressionCategory(category: ProgressionCategory) { progressionCategoryState.value = category }
    fun retryProgression() { progressionRetry.update { it + 1 } }

    // A season requested (e.g. by a deep link) before the season list has loaded is applied once it does.
    private var requested: Int? = null
    init {
        viewModelScope.launch {
            var previous = selected.value
            activeFlow.collect { year ->
                val following = selected.value == previous
                previous = year
                if (following) selected.value = year
                loadSeasons()
            }
        }
    }
    fun loadSeasons() {
        viewModelScope.launch {
            try {
                available.value = repository.availableSeasons()
                indexFailure.value = null
                requested?.takeIf { it in available.value }?.let { selected.value = it }
                requested = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { indexFailure.value = "Couldn’t load the season list." }
        }
    }
    fun select(year: Int) { if (year in available.value) { selected.value = year; requested = null } else requested = year }
    fun retry() { retryVersion.update { it + 1 } }
    fun retryChampionship() { championshipRetry.update { it + 1 } }
}

/** Ignore calendar metadata updates; only season, completion/session identity and explicit retry reload standings. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun championshipStates(
    calendar: Flow<Result<CatalogSeason>>, selected: Flow<Int>, retry: Flow<Int>,
    load: suspend (CatalogSeason, Boolean) -> SeasonChampionship
): Flow<Result<SeasonChampionship>> = flow {
    var handledRetry = 0
    emitAll(combine(calendar, selected, retry) { state, year, version ->
        Triple((state as? Result.Success)?.data?.takeIf { it.season == year }, year, version)
    }.distinctUntilChangedBy { (season, year, version) ->
        Triple(year, season?.races?.map { Triple(it.id, it.completed, it.raceSessionKey ?: it.meetingKey) }, version)
    }.flatMapLatest { (season, _, version) ->
        val refresh = version != handledRetry
        handledRetry = version
        flow<Result<SeasonChampionship>> {
            emit(Result.Loading)
            if (season != null) emit(Result.Success(load(season, refresh)))
        }.catch { emit(Result.Error("Couldn’t load championship standings. The race calendar is still available.")) }
    })
}

private data class ProgressionRequest(
    val season: CatalogSeason?, val year: Int, val category: ProgressionCategory, val version: Int,
    val results: Map<Int, RoundResults>, val standings: SeasonChampionship?
)

/** Only selected-season completion identity and relevant current snapshots reload this independent section. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun progressionStates(
    calendar: Flow<Result<CatalogSeason>>, selected: Flow<Int>, category: Flow<ProgressionCategory>, retry: Flow<Int>,
    current: Flow<Pair<Map<Int, RoundResults>, Result<SeasonChampionship>>>, activeSeason: Int,
    activeYear: () -> Int = { activeSeason },
    load: suspend (CatalogSeason, ProgressionCategory, Map<Int, RoundResults>, SeasonChampionship?, Boolean) -> ChampionshipProgression
): Flow<Result<ChampionshipProgression>> = flow {
    var handledRetry = 0
    emitAll(combine(calendar, selected, category, retry, current) { state, year, kind, version, live ->
        val driverCurrent = year == activeYear() && kind == ProgressionCategory.DRIVERS
        ProgressionRequest((state as? Result.Success)?.data?.takeIf { it.season == year }, year, kind, version,
            if (driverCurrent) live.first.mapValues { RoundResults(championshipSwing = it.value.championshipSwing) } else emptyMap(),
            if (driverCurrent) (live.second as? Result.Success)?.data else null)
    }.distinctUntilChangedBy { request ->
        listOf(request.year, request.category, request.version,
            request.season?.races?.map { Triple(it.id, it.completed, it.raceSessionKey ?: it.meetingKey) }, request.results, request.standings)
    }.flatMapLatest { request ->
        val refresh = request.version != handledRetry
        handledRetry = request.version
        flow<Result<ChampionshipProgression>> {
            emit(Result.Loading)
            request.season?.let { emit(Result.Success(load(it, request.category, request.results, request.standings, refresh))) }
        }.catch { error ->
            if (error is CancellationException) throw error
            emit(Result.Error("Official progression is unavailable. Standings and the calendar remain available."))
        }
    })
}
