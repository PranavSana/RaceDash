package com.sana.racedash.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sana.racedash.HistoricalDiscoveryViewModel
import com.sana.racedash.data.ArchiveRace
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.random.Random

internal enum class CommunityEditorial(
    val id: String,
    val title: String,
    val description: String,
    val category: DiscoveryCategory
) {
    CLASSICS("classics", "Classic races", "Close finishes, unlikely comebacks and races that changed the sport.", DiscoveryCategory.CLASSIC),
    TITLE_DECIDERS("title-deciders", "Title deciders", "The Grands Prix that settled a drivers’ championship.", DiscoveryCategory.TITLE),
    FIRST_WINS("first-wins", "First wins", "Breakthrough victories from across the decades.", DiscoveryCategory.MAIDEN)
}

private val featuredFirstWins = setOf(
    "1950-01-gp", "1971-09-gp", "1982-13-gp", "1992-12-gp", "2003-02-gp",
    "2006-13-gp", "2008-14-gp", "2020-16-gp", "2022-10-gp"
)

private val classicNotes = mapOf(
    "1950-01-gp" to "The first World Championship round at Silverstone.",
    "1971-09-gp" to "A Monza slipstream battle decided by a hundredth of a second.",
    "1982-13-gp" to "A finish separated by five hundredths of a second.",
    "1984-06-gp" to "Heavy rain shortened the race to 31 laps.",
    "1988-12-gp" to "Ferrari’s home round in a season dominated by McLaren.",
    "1992-06-gp" to "A late chase through the streets of Monte Carlo.",
    "1996-07-gp" to "A Spanish Grand Prix run in heavy rain.",
    "2002-16-gp" to "Just eleven thousandths separated the first two at Indianapolis.",
    "2005-18-gp" to "An unusually mixed grid set up a charge through the field at Suzuka.",
    "2011-07-gp" to "A rain interruption stretched the race past four hours."
)

internal data class CommunityCollection(val editorial: CommunityEditorial, val races: List<ArchiveRace>) {
    fun note(race: ArchiveRace): String? = if (editorial == CommunityEditorial.CLASSICS) classicNotes[race.id] else null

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
    val collections = CommunityEditorial.entries.mapNotNull { editorial ->
        val items = discoveryCollection(eligible, editorial.category)
        val selection = if (editorial == CommunityEditorial.FIRST_WINS) {
            items.filter { it.raceId in featuredFirstWins }.sortedBy { it.date }
        } else items
        val races = selection.mapNotNull { byId[it.raceId] }.distinctBy { it.id }
        races.takeIf { it.isNotEmpty() }?.let { CommunityCollection(editorial, it) }
    }
    return CommunityArchive(day.exact, daily.mapNotNull { byId[it.raceId] }, collections)
}

internal class CommunityDiscoverViewModel(
    private val discovery: HistoricalDiscoveryViewModel,
    val season: Int,
    private val clock: () -> LocalDate = LocalDate::now
) : ViewModel() {
    private val date = MutableStateFlow(clock())
    val archive = combine(discovery.archive, date) { result, today ->
        when (result) {
            Result.Loading -> Result.Loading
            is Result.Error -> result
            is Result.Success -> Result.Success(communityArchive(result.data, today))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Result.Loading)

    private val mutableRankings = MutableStateFlow<List<CommunityRace>>(emptyList())
    val rankings = mutableRankings.asStateFlow()
    private var rankingsJob: Job? = null

    fun loadDiscover() {
        date.value = clock()
        if (rankingsJob?.isActive == true) return
        rankingsJob = viewModelScope.launch {
            communityResult {
                CommunityRepository().rankings(RatingPeriod(season = season), RatingSort.HIGHEST, cursor = null, pageSize = 5)
            }.onSuccess { page -> mutableRankings.value = page.items.filter { it.ratingCount > 0 } }
        }
    }

    fun retryArchive() = discovery.load()

    fun randomClassic(previous: String?): String? = (archive.value as? Result.Success)?.data
        ?.collections?.firstOrNull { it.editorial == CommunityEditorial.CLASSICS }?.randomClassic(clock(), previous)
}
