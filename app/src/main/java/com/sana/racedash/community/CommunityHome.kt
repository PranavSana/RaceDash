package com.sana.racedash.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sana.racedash.data.RaceCatalogRepository
import com.sana.racedash.data.Result
import com.sana.racedash.ui.components.*
import java.time.format.DateTimeFormatter

internal enum class CommunityTab(val label: String) { DISCOVER("Discover"), RATINGS("Ratings") }

@Composable
internal fun CommunityHome(
    tab: CommunityTab,
    onTab: (CommunityTab) -> Unit,
    tabState: SaveableStateHolder,
    discover: CommunityDiscoverViewModel,
    catalog: RaceCatalogRepository,
    onRaceResults: (String) -> Unit,
    onRaceCommunity: (String) -> Unit,
    onCollection: (String) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Community")
        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
            RDTabs(CommunityTab.entries.map { it.label }, tab.ordinal,
                { onTab(CommunityTab.entries[it]) }, Modifier.widthIn(max = 720.dp).selectableGroup())
        }
        HorizontalDivider(color = RD.hair)
        tabState.SaveableStateProvider(tab.name) {
            when (tab) {
                CommunityTab.DISCOVER -> {
                    val archive by discover.archive.collectAsStateWithLifecycle()
                    val rankings by discover.rankings.collectAsStateWithLifecycle()
                    var lastRandomId by rememberSaveable { mutableStateOf<String?>(null) }
                    CommunityLifecycle(discover::loadDiscover, stop = {})
                    CommunityDiscover(
                        archive, rankings, discover.season, discover::retryArchive,
                        onRaceResults, onRaceCommunity, onCollection,
                        onRatings = { onTab(CommunityTab.RATINGS) },
                        onRandomClassic = {
                            discover.randomClassic(lastRandomId)?.let { id ->
                                lastRandomId = id
                                onRaceResults(id)
                            }
                        }
                    )
                }
                CommunityTab.RATINGS -> {
                    val ratings: RatingsViewModel = viewModel(factory = communityFactory { RatingsViewModel(catalog) })
                    RaceRatingsScreen(ratings, onRaceCommunity)
                }
            }
        }
    }
}

@Composable
internal fun CommunityDiscover(
    archive: Result<CommunityArchive>,
    rankings: List<CommunityRace>,
    season: Int,
    onRetry: () -> Unit,
    onRaceResults: (String) -> Unit,
    onRaceCommunity: (String) -> Unit,
    onCollection: (String) -> Unit,
    onRatings: () -> Unit,
    onRandomClassic: () -> Unit
) {
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("community-discover-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 28.dp)
        ) {
            when (archive) {
                Result.Loading -> item("archive-loading") { CommunityArchiveLoading() }
                is Result.Error -> item("archive-error") { CommunityError(archive.message, onRetry) }
                is Result.Success -> {
                    val data = archive.data
                    val feature = data.daily.firstOrNull()
                    if (feature != null) {
                        item("daily-feature", contentType = "feature") {
                            val heading = if (data.anniversary) "On this day" else "From the archive"
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                RDDisplay(heading, size = 38)
                                FeaturedRaceTicket(feature) { onRaceResults(feature.id) }
                            }
                        }
                        if (data.anniversary && data.daily.size > 1) {
                            item("more-anniversaries") {
                                val date = feature.date.format(DateTimeFormatter.ofPattern("d MMMM"))
                                RDDisplay("Also on $date", Modifier.padding(top = 16.dp, bottom = 6.dp), size = 22)
                            }
                            items(data.daily.drop(1), key = { "day-${it.id}" }, contentType = { "race-ticket" }) { race ->
                                RaceTicket(race) { onRaceResults(race.id) }
                            }
                        }
                    } else if (data.collections.isEmpty()) {
                        item("archive-empty") { RDState("No archived races", "You can still browse Community ratings.") }
                    }
                    if (data.collections.any { it.editorial == CommunityEditorial.CLASSICS }) {
                        item("random-classic") { RandomClassic(onRandomClassic) }
                    }
                }
            }

            if (rankings.isNotEmpty()) {
                item("top-rated-heading") { DiscoverHeading("Top rated in $season") }
                itemsIndexed(rankings, key = { _, race -> "rated-${race.id}" }, contentType = { _, _ -> "ranking" }) { index, race ->
                    RankingRow(index + 1, race, compact = true) { onRaceCommunity(race.id) }
                }
                item("more-ratings") {
                    TextButton(onClick = rememberHapticClick(onClick = onRatings), modifier = Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Browse ratings") }
                }
            }

            val collections = (archive as? Result.Success)?.data?.collections.orEmpty()
            if (collections.isNotEmpty()) {
                item("collections-heading") { DiscoverHeading("Collections") }
                items(collections, key = { it.editorial.id }, contentType = { "collection-link" }) { collection ->
                    CollectionLink(collection) { onCollection(collection.editorial.id) }
                }
                item("collections-end") { HorizontalDivider(color = RD.hair) }
            }
        }
    }
}

@Composable
private fun DiscoverHeading(title: String) {
    RDDisplay(title, Modifier.padding(top = 26.dp, bottom = 12.dp), size = 30)
}

@Composable
private fun RandomClassic(onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = rememberHapticClick(onClick = onClick)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Outlined.Shuffle, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Pick a random classic", Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.titleSmall, color = RD.ink)
            CommunityArrow()
        }
        HorizontalDivider(color = RD.hair)
    }
}

@Composable
private fun CollectionLink(collection: CommunityCollection, onClick: () -> Unit) {
    HorizontalDivider(color = RD.hair)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button, onClick = rememberHapticClick(onClick = onClick))
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(collection.editorial.title, style = MaterialTheme.typography.titleLarge, color = RD.ink)
            Text(collection.editorial.description, style = MaterialTheme.typography.bodyMedium, color = RD.secondary)
        }
        CommunityArrow()
    }
}

@Composable
internal fun CommunityArrow() {
    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), tint = RD.secondary)
}
