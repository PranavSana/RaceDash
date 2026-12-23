package com.sana.racedash.community

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sana.racedash.DashboardViewModel
import com.sana.racedash.data.FanCommunityRepository
import com.sana.racedash.data.FanReview
import com.sana.racedash.data.FanList
import com.sana.racedash.data.FanSocialRepository
import com.sana.racedash.data.RaceCatalogRepository
import com.sana.racedash.data.Result
import com.sana.racedash.ui.components.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

internal enum class CommunityTab(val label: String) { DISCOVER("Discover"), RATINGS("Ratings"), DIARY("Diary"), YOU("You") }

@Composable
internal fun CommunityHome(
    tab: CommunityTab,
    onTab: (CommunityTab) -> Unit,
    tabState: SaveableStateHolder,
    discover: CommunityDiscoverViewModel,
    catalog: RaceCatalogRepository,
    onRetryArchive: () -> Unit,
    onArchiveRace: (String) -> Unit,
    onRaceCommunity: (String) -> Unit,
    onCollection: (String) -> Unit,
    onSeason: (Int) -> Unit,
    accountModel: AccountViewModel,
    dashboard: DashboardViewModel,
    onProfile: (String) -> Unit,
    onEditProfile: () -> Unit,
    onPrivateStats: () -> Unit,
    onLists: (String) -> Unit,
    onList: (String) -> Unit,
    onBrowseLists: () -> Unit,
    onFollowing: () -> Unit,
    onRecap: () -> Unit,
    onDiscussion: (String, String) -> Unit,
    onCircuits: (() -> Unit)? = null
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
                    val lifecycle = LocalLifecycleOwner.current.lifecycle
                    DisposableEffect(lifecycle, discover) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_START) discover.loadDiscover()
                        }
                        lifecycle.addObserver(observer)
                        onDispose { lifecycle.removeObserver(observer) }
                    }
                    val account by accountModel.state.collectAsStateWithLifecycle()
                    val reviewRepo = remember { FanCommunityRepository() }
                    val reviewPaging = rememberFanPagination(account, socialLoad(account) { reviewRepo.recent() })
                    val reviewScope = rememberCoroutineScope()
                    val moreReviews: (@Composable () -> Unit)? = if (reviewPaging != null && reviewPaging.page.cursor != null) {
                        {
                            FanLoadMore("Load more reviews", reviewPaging) {
                                reviewScope.launch {
                                    reviewPaging.loadMore { page ->
                                        page.cursor?.let { page.append(reviewRepo.recent(it)) } ?: page
                                    }
                                }
                            }
                        }
                    } else null
                    val social = remember { FanSocialRepository() }
                    val shelf = (socialLoad(account) { social.lists() } as? CommunityLoad.Ready)?.value
                    CommunityDiscover(
                        archive, rankings.races, discover.season, onRetryArchive,
                        onArchiveRace, onRaceCommunity, onCollection,
                        onRatings = { onTab(CommunityTab.RATINGS) },
                        onRandomClassic = {
                            (archive as? Result.Success)?.data?.let { snapshot ->
                                discover.randomClassic(snapshot, lastRandomId)?.let { id ->
                                    lastRandomId = id
                                    onArchiveRace(id)
                                }
                            }
                        },
                        rankingsStale = rankings.stale,
                        onSeason = onSeason,
                        onSignIn = LocalTracking.current?.signIn,
                        onQueueRace = onRaceCommunity,
                        recentReviews = reviewPaging?.page?.reviews.orEmpty().filterNot { it.authorUid in account.blocked },
                        moreReviews = moreReviews, onAuthor = onProfile, onDiscussion = onDiscussion,
                        fanLists = shelf?.lists.orEmpty().filterNot { it.authorUid in account.blocked }.take(3),
                        moreFanLists = shelf?.cursor != null,
                        onFanList = onList, onBrowseFanLists = onBrowseLists, onFollowing = onFollowing, onCircuits = onCircuits
                    )
                }
                CommunityTab.RATINGS -> {
                    val ratings: RatingsViewModel = viewModel(factory = communityFactory { RatingsViewModel(catalog) })
                    RaceRatingsScreen(ratings, onRaceCommunity)
                }
                CommunityTab.DIARY -> CommunityDiary(onRaceCommunity, onSeason) { onTab(CommunityTab.DISCOVER) }
                CommunityTab.YOU -> YouFanProfile(accountModel, dashboard, onEditProfile, onPrivateStats, onLists, onRecap, onArchiveRace, onDiscussion)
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
    onArchiveRace: (String) -> Unit,
    onRaceCommunity: (String) -> Unit,
    onCollection: (String) -> Unit,
    onRatings: () -> Unit,
    onRandomClassic: () -> Unit,
    rankingsStale: Boolean = false,
    onSeason: ((Int) -> Unit)? = null,
    onSignIn: (() -> Unit)? = null,
    onQueueRace: (String) -> Unit = onRaceCommunity,
    recentReviews: List<FanReview> = emptyList(),
    moreReviews: (@Composable () -> Unit)? = null,
    onAuthor: (String) -> Unit = {},
    onDiscussion: (String, String) -> Unit = { _, _ -> },
    fanLists: List<FanList> = emptyList(),
    moreFanLists: Boolean = false,
    onFanList: (String) -> Unit = {},
    onBrowseFanLists: (() -> Unit)? = null,
    onFollowing: (() -> Unit)? = null,
    onCircuits: (() -> Unit)? = null
) {
    val tracking = LocalTracking.current
    val snapshot = tracking?.snapshot
    val queued = snapshot?.queue?.firstOrNull()
    val seasons = tracking?.model?.seasons?.collectAsStateWithLifecycle()?.value.orEmpty()
    val seasonProgress = (seasons[season] as? CommunityLoad.Ready)?.takeUnless { it.fromCache }
        ?.let { loaded -> snapshot?.progress(loaded.value.map { it.id }) }
    val queueRace = tracking?.model?.let { trackingMetadata(it, listOfNotNull(queued?.raceId)) }?.get(queued?.raceId)
    if (snapshot != null) LaunchedEffect(season, tracking.model) { tracking.model.loadSeason(season) }
    var reviewsExpanded by rememberSaveable { mutableStateOf(false) }
    val ranks = rankingSlots(rankings) { tracking?.obscured(it) == true }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("community-discover-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 28.dp)
        ) {
            if (tracking?.unknownShield == true) item("discover-shield-notice") {
                CommunityUnknownSpoilers()
            }
            if (queued != null) item("continue-watching") {
                DiscoverHeading("Continue watching")
                RDCard(Modifier.fillMaxWidth()) {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        TrackingRaceRow(queued.raceId, queueRace, if (snapshot.shielded(queued.raceId)) "Spoiler shield on" else "Watched") {
                            onQueueRace(queued.raceId)
                        }
                    }
                }
            }
            if (seasonProgress != null && onSeason != null) item("your-season") {
                DiscoverHeading("Your season")
                RDCard(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open season checklist",
                    onClick = rememberHapticClick { onSeason(season) })) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(season.toString(), style = MaterialTheme.typography.titleLarge, color = RD.ink)
                        Column(Modifier.weight(1f)) { ProgressMeter(seasonProgress) }
                        CommunityArrow()
                    }
                }
            } else if (tracking != null && tracking.account.uid == null && !tracking.account.loading && onSignIn != null) {
                item("track-races") {
                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Track the Grands Prix you watch", Modifier.weight(1f), color = RD.ink,
                            style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onSignIn, modifier = Modifier.heightIn(min = 48.dp)) { Text("Sign in") }
                    }
                }
            }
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
                                CommunityHeading(heading, Modifier.padding(top = if (queued != null || seasonProgress != null) 20.dp else 0.dp),
                                    style = MaterialTheme.typography.displaySmall)
                                FeaturedRaceTicket(feature) { onArchiveRace(feature.id) }
                            }
                        }
                        if (data.anniversary && data.daily.size > 1) {
                            item("more-anniversaries") {
                                val date = feature.date.format(DateTimeFormatter.ofPattern("d MMMM"))
                                CommunityHeading("Also on $date", Modifier.padding(top = 16.dp, bottom = 6.dp), MaterialTheme.typography.titleLarge)
                            }
                            items(data.daily.drop(1), key = { "day-${it.id}" }, contentType = { "race-ticket" }) { race ->
                                RaceTicket(race, watched = snapshot?.byRace?.containsKey(race.id) == true) { onArchiveRace(race.id) }
                            }
                        }
                    } else if (data.collections.isEmpty()) {
                        item("archive-empty") { RDState("No archived races", "You can still browse Community ratings.", art = StateArtwork.ARCHIVE) }
                    }
                }
            }

            if (onCircuits != null) item("circuits") {
                Box(Modifier.padding(top = 12.dp)) { ProfileLink("Circuits", "Every Grand Prix track since 1950", onCircuits) }
            }
            val collections = (archive as? Result.Success)?.data?.collections.orEmpty()
            if (collections.isNotEmpty()) {
                item("collections-heading") { DiscoverHeading("Collections") }
                items(collections, key = { it.editorial.id }, contentType = { "collection-link" }) { collection ->
                    val entryIds = collection.races.map { it.id }
                    CollectionLink(collection, snapshot?.progress(entryIds)) { onCollection(collection.editorial.id) }
                }
                item("collections-end") { HorizontalDivider(color = RD.hair) }
                if (collections.any { it.editorial == CommunityEditorial.CLASSICS }) {
                    item("random-classic") { RandomClassic(onRandomClassic) }
                }
            }

            if (ranks.isNotEmpty()) {
                item("top-rated-heading") {
                    DiscoverHeading("Top rated in $season")
                    if (rankingsStale) {
                        Text("Showing earlier ratings", Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium, color = RD.secondary)
                    }
                }
                items(ranks, key = { "rated-${it.key}" }, contentType = { "ranking" }) { slot ->
                    RankingSlotRow(slot, compact = true, onRace = onRaceCommunity)
                }
                item("more-ratings") {
                    TextButton(onClick = rememberHapticClick(onClick = onRatings), modifier = Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Browse ratings") }
                }
            }
            if (fanLists.isNotEmpty() || moreFanLists) {
                item("fan-lists-heading") { DiscoverHeading("Fan lists") }
                items(fanLists, key = { "fan-list-${it.id}" }, contentType = { "fan-list" }) { list ->
                    Box(Modifier.padding(bottom = 8.dp)) { FanListTile(list, tracking) { onFanList(list.id) } }
                }
                if (onBrowseFanLists != null) item("browse-fan-lists") {
                    TextButton(onClick = onBrowseFanLists, modifier = Modifier.heightIn(min = 48.dp)) { Text("Browse fan lists") }
                }
            }
            if (onFollowing != null) item("following-entry") {
                Spacer(Modifier.height(18.dp))
                ProfileLink("Following", "Reviews and lists from fans you follow", onFollowing)
            }
            if (recentReviews.isNotEmpty() || moreReviews != null) {
                item("recent-reviews-heading") {
                    Spacer(Modifier.height(18.dp))
                    val status = if (reviewsExpanded) "Expanded" else "Collapsed"
                    RDCard(Modifier.fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = if (reviewsExpanded) "Hide reviews" else "Show reviews",
                            onClick = rememberHapticClick { reviewsExpanded = !reviewsExpanded })
                        .semantics { stateDescription = status }) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            CommunityHeading("Recent reviews", Modifier.weight(1f), MaterialTheme.typography.titleLarge)
                            Icon(if (reviewsExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                null, tint = RD.secondary)
                        }
                    }
                }
                if (reviewsExpanded) items(recentReviews, key = { "recent-${it.key}" }, contentType = { "fan-review" }) { review ->
                    Box(Modifier.padding(top = 10.dp)) {
                        FanReviewCard(review, tracking?.obscured(review.race.id) == true, compact = true,
                            onRace = { onRaceCommunity(review.race.id) },
                            onDiscussion = { onDiscussion(review.race.id, review.id) }, onAuthor = { onAuthor(review.authorUid) })
                    }
                }
                if (reviewsExpanded && moreReviews != null) item("recent-reviews-more") { moreReviews() }
            }
        }
    }
}

@Composable
private fun DiscoverHeading(title: String) {
    CommunityHeading(title, Modifier.padding(top = 26.dp, bottom = 12.dp), MaterialTheme.typography.headlineMedium.copy(fontSize = 32.sp))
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
internal fun CommunityHeading(title: String, modifier: Modifier = Modifier, style: TextStyle) {
    Text(title, modifier.semantics { heading() }, style = style, color = RD.ink)
}

@Composable
private fun CollectionLink(collection: CommunityCollection, progress: TrackingProgress?, onClick: () -> Unit) {
    HorizontalDivider(color = RD.hair)
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(
        role = Role.Button, onClickLabel = "Open collection", onClick = rememberHapticClick(onClick = onClick)
    ).padding(vertical = 14.dp)) {
        val showTimeline = maxWidth >= 320.dp && LocalDensity.current.fontScale < 1.4f
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(collection.editorial.title, style = MaterialTheme.typography.titleLarge, color = RD.ink)
                Text(collection.summary, style = MaterialTheme.typography.bodyMedium, color = RD.secondary)
                progress?.let { ProgressMeter(it) }
                if (collection.editorial.revealsOutcome) {
                    Text("Reveals race outcomes", style = MaterialTheme.typography.bodySmall, color = RD.secondary)
                }
            }
            if (showTimeline) CollectionTimeline(collection)
            CommunityArrow()
        }
    }
}

/** Each mark represents one season in the collection. The spoken summary carries the range. */
@Composable
private fun CollectionTimeline(collection: CommunityCollection) {
    val rail = RD.hair
    val mark = MaterialTheme.colorScheme.primary.copy(alpha = .75f)
    Canvas(Modifier.width(64.dp).height(25.dp)) {
        val middle = size.height / 2f
        val first = collection.firstSeason
        val span = (collection.lastSeason - first).coerceAtLeast(1)
        drawLine(rail, Offset(0f, middle), Offset(size.width, middle), strokeWidth = 1.dp.toPx())
        collection.races.distinctBy { it.identity.season }.forEach { race ->
            val x = 2.dp.toPx() + (size.width - 4.dp.toPx()) * (race.identity.season - first) / span
            drawLine(mark, Offset(x, middle - 5.dp.toPx()), Offset(x, middle + 5.dp.toPx()),
                strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
internal fun CommunityArrow() {
    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), tint = RD.secondary)
}
