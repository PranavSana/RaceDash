package com.sana.racedash.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sana.racedash.data.ArchiveRace
import com.sana.racedash.data.CLASSIC_RACES
import com.sana.racedash.data.FEATURED_FIRST_WINS
import com.sana.racedash.data.CommunityRepository
import com.sana.racedash.data.DiscoveryCategory
import com.sana.racedash.data.Result
import com.sana.racedash.data.communityResult
import com.sana.racedash.data.discoveryCollection
import com.sana.racedash.data.discoveryForDay
import com.sana.racedash.data.randomRace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.sana.racedash.ui.components.CollectionCover
import java.time.LocalDate
import kotlin.random.Random

internal enum class CommunityEditorial(
    val id: String,
    val title: String,
    val description: String,
    val category: DiscoveryCategory,
    val revealsOutcome: Boolean = false,
    val cover: CollectionCover? = null
) {
    CLASSICS("classics", "Classic races", "Landmark Grands Prix from the archives.", DiscoveryCategory.CLASSIC, cover = CollectionCover.CLASSICS),
    TITLE_DECIDERS("title-deciders", "Title deciders", "The races that settled a drivers’ championship.", DiscoveryCategory.TITLE, revealsOutcome = true, cover = CollectionCover.TITLE_DECIDERS),
    FIRST_WINS("first-wins", "First wins", "Breakthrough victories across the decades.", DiscoveryCategory.MAIDEN, revealsOutcome = true, cover = CollectionCover.FIRST_WINS),
    WET("wet-races", "Wet races 2023+", "Grands Prix with rainfall recorded by OpenF1.", DiscoveryCategory.ARCHIVE,
        revealsOutcome = true)
}

internal data class CommunityCollection(val editorial: CommunityEditorial, val races: List<ArchiveRace>) {
    val firstSeason get() = races.minOf { it.identity.season }
    val lastSeason get() = races.maxOf { it.identity.season }
    val summary: String get() {
        val seasons = if (firstSeason == lastSeason) firstSeason.toString() else "$firstSeason–$lastSeason"
        val count = if (races.size == 1) "1 Grand Prix" else "${races.size} Grands Prix"
        return "$count · $seasons"
    }

    fun note(race: ArchiveRace): String? = if (editorial.revealsOutcome) null
    else CLASSIC_RACES.firstOrNull { it.raceId == race.id }?.spoilerSafeNote

    fun randomClassic(today: LocalDate, previous: String?, random: Random = Random): String? {
        val alternatives = races.filterNot { it.id == previous }.ifEmpty { races }
        return randomRace(alternatives, today, random)
    }
}

internal data class CommunityArchive(
    val anniversary: Boolean,
    val daily: List<ArchiveRace>,
    val collections: List<CommunityCollection>
)

internal fun communityArchive(archive: List<ArchiveRace>, today: LocalDate): CommunityArchive {
    val eligible = archive.filter { it.completed && !it.date.isAfter(today) }.distinctBy { it.id }
    val byId = eligible.associateBy { it.id }
    val day = discoveryForDay(eligible, today)
    // On quiet dates lead with a resolved circuit from the archive when possible.
    val illustrated = if (!day.exact) eligible.filter { it.outlineKey != null } else emptyList()
    val daily = if (illustrated.isEmpty()) day.items else discoveryForDay(illustrated, today).items.take(1)
    val collections = CommunityEditorial.entries.filterNot { it == CommunityEditorial.WET }.mapNotNull { editorial ->
        val items = discoveryCollection(eligible, editorial.category)
        val selection = if (editorial == CommunityEditorial.FIRST_WINS) {
            items.filter { it.raceId in FEATURED_FIRST_WINS }.sortedBy { it.date }
        } else items
        val races = selection.mapNotNull { byId[it.raceId] }.distinctBy { it.id }
        races.takeIf { it.isNotEmpty() }?.let { CommunityCollection(editorial, it) }
    }
    return CommunityArchive(day.exact, daily.mapNotNull { byId[it.raceId] }, collections)
}

internal data class DiscoverRankings(val races: List<CommunityRace> = emptyList(), val stale: Boolean = false)

internal class CommunityDiscoverViewModel(
    archiveSource: StateFlow<Result<List<ArchiveRace>>>,
    val season: Int,
    private val clock: () -> LocalDate = LocalDate::now,
    private val fetchWetRaces: suspend () -> List<ArchiveRace> = { emptyList() },
    private val fetchRankings: suspend (Int) -> List<CommunityRace> = { year ->
        CommunityRepository().rankings(RatingPeriod(season = year), RatingSort.HIGHEST, cursor = null, pageSize = 5).items
    }
) : ViewModel() {
    private val wetRaces = MutableStateFlow<List<ArchiveRace>>(emptyList())
    private val date = MutableStateFlow(clock())
    val archive = combine(archiveSource, date, wetRaces) { result, today, wet ->
        when (result) {
            Result.Loading -> Result.Loading
            is Result.Error -> result
            is Result.Success -> {
                val archive = communityArchive(result.data, today)
                Result.Success(if (wet.isEmpty()) archive else archive.copy(collections = archive.collections +
                    CommunityCollection(CommunityEditorial.WET, wet.sortedByDescending { it.date })))
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Result.Loading)

    private val mutableRankings = MutableStateFlow(DiscoverRankings())
    val rankings = mutableRankings.asStateFlow()
    private var rankingsJob: Job? = null
    private var wetRacesJob: Job? = null

    fun loadDiscover() {
        date.value = clock()
        if (wetRacesJob?.isActive != true) wetRacesJob = viewModelScope.launch {
            communityResult { fetchWetRaces() }.onSuccess { wetRaces.value = it }
        }
        if (rankingsJob?.isActive == true) return
        rankingsJob = viewModelScope.launch {
            communityResult { fetchRankings(season) }
                .onSuccess { races -> mutableRankings.value = DiscoverRankings(races.filter { it.ratingCount > 0 }) }
                .onFailure { mutableRankings.value = mutableRankings.value.copy(stale = mutableRankings.value.races.isNotEmpty()) }
        }
    }

    fun randomClassic(archive: CommunityArchive, previous: String?): String? =
        archive.collections.firstOrNull { it.editorial == CommunityEditorial.CLASSICS }?.randomClassic(clock(), previous)
}
