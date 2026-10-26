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
    val calendar: Result<List<Race>> = Result.Loading
)

@OptIn(ExperimentalCoroutinesApi::class)
class RaceCatalogViewModel(
    val repository: RaceCatalogRepository,
    currentRaces: StateFlow<List<Race>>, currentResults: StateFlow<Map<Int, RoundResults>>,
    currentCalendar: StateFlow<Result<List<Race>>>
) : ViewModel() {
    private val selected = MutableStateFlow(repository.activeSeason)
    val selectedSeason = selected.asStateFlow()
    private val available = MutableStateFlow(listOf(repository.activeSeason))
    val seasons = available.asStateFlow()
    private val indexFailure = MutableStateFlow<String?>(null)
    val seasonError = indexFailure.asStateFlow()
    private val retryVersion = MutableStateFlow(0)

    val calendar: StateFlow<Result<CatalogSeason>> = combine(selected, currentRaces, currentResults, currentCalendar) { year, races, results, calendar ->
        if (year == repository.activeSeason) CatalogRequest(year, races, results, calendar) else CatalogRequest(year)
    }.distinctUntilChanged().combine(retryVersion) { request, _ -> request }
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
                    emit(Result.Success(repository.season(request.season)))
                }
            }.catch { emit(Result.Error("Couldn’t load this season. Check your connection and try again.")) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.Loading)

    init { loadSeasons() }
    fun loadSeasons() {
        viewModelScope.launch {
            try {
                available.value = repository.availableSeasons()
                indexFailure.value = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { indexFailure.value = "Couldn’t load the season list." }
        }
    }
    fun select(year: Int) { if (year in available.value) selected.value = year }
    fun retry() { retryVersion.update { it + 1 } }
}
