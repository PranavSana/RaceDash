package com.sana.racedash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sana.racedash.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Season selection, driver pair and loading for Head to Head; calculations live in the pure data layer. */
@OptIn(ExperimentalCoroutinesApi::class)
class HeadToHeadViewModel(private val dashboard: DashboardViewModel) : ViewModel() {
    private val catalog = dashboard.raceCatalog
    val activeSeason = catalog.activeSeason

    private val selected = MutableStateFlow(activeSeason)
    val selectedSeason = selected.asStateFlow()
    private val available = MutableStateFlow(listOf(activeSeason))
    val seasons = available.asStateFlow()
    private val retries = MutableStateFlow(0)
    private val pair = MutableStateFlow<Pair<String?, String?>>(null to null)
    /** Raw picks; reconcile against the loaded season before use (invalid or duplicate picks fall back to defaults). */
    val selection = pair.asStateFlow()

    init {
        viewModelScope.launch {
            try { available.value = catalog.availableSeasons() } catch (e: CancellationException) { throw e } catch (_: Exception) { /* active season stays selectable */ }
        }
    }

    val state: StateFlow<Result<H2HSeason>> = combine(selected, retries) { year, attempt -> year to attempt }
        .flatMapLatest { (year, attempt) -> if (year == activeSeason) current() else historical(year, refresh = attempt > 0) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Result.Loading)

    fun selectSeason(year: Int) { if (year in available.value) selected.value = year }
    fun retry() { retries.update { it + 1 } }

    fun pick(season: H2HSeason, side: H2HSide, id: String) {
        val (l, r) = reconcilePair(season, pair.value.first, pair.value.second)
        pair.value = selectDriver(season, side, id, l, r)
    }

    private fun current(): Flow<Result<H2HSeason>> = flow {
        val resolver = dashboard.careerProfiles.identityResolver()
        emitAll(combine(dashboard.driverStandings, dashboard.resultsByRound, dashboard.enrichedRaces) { standings, results, races ->
            Result.Success(h2hFromCurrent(activeSeason, standings, results, races) { resolver.driver(it).id }) as Result<H2HSeason>
        })
    }.flowOn(Dispatchers.Default).catch { emit(Result.Error("Head to head is unavailable. Try again.")) }

    private fun historical(year: Int, refresh: Boolean): Flow<Result<H2HSeason>> = flow {
        emit(Result.Loading)
        try {
            val resolver = dashboard.careerProfiles.identityResolver()
            emit(Result.Success(catalog.headToHead(year, resolver, refresh)))
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { emit(Result.Error("Couldn’t load the $year season. Check your connection and try again.")) }
    }
}
