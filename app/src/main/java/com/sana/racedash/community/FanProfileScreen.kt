package com.sana.racedash.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.sana.racedash.ConstructorBrand
import com.sana.racedash.DashboardViewModel
import com.sana.racedash.Favorites
import com.sana.racedash.FavoritesPickerSheet
import com.sana.racedash.driverOptions
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.launch

@Composable
internal fun YouFanProfile(
    accountModel: AccountViewModel,
    dashboard: DashboardViewModel,
    onEdit: () -> Unit,
    onStats: () -> Unit,
    onLists: (String) -> Unit,
    onRecap: () -> Unit,
    onRace: (String) -> Unit,
    onDiscussion: (String, String) -> Unit
) {
    val account by accountModel.state.collectAsStateWithLifecycle()
    val favorites by dashboard.favorites.collectAsStateWithLifecycle()
    val drivers by dashboard.driverStandings.collectAsStateWithLifecycle()
    val teams by dashboard.constructorStandings.collectAsStateWithLifecycle()
    var editingDevice by rememberSaveable { mutableStateOf(false) }
    var accountSheet by rememberSaveable { mutableStateOf(false) }
    val uid = account.uid
    if (uid != null && account.username != null && !account.deleting) {
        FanProfileBody(uid, account, accountModel, owner = true, onRace, onDiscussion,
            onEdit = onEdit, onStats = onStats, onDevice = { editingDevice = true },
            onLists = { onLists(uid) }, onRecap = onRecap)
    } else TrackingList {
        item {
            CommunityHeading("Your fan profile", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(6.dp))
            Caption("Put your favourite Grands Prix, drivers and team on your profile.", maxLines = Int.MAX_VALUE)
        }
        item {
            when {
                account.loading -> CommunityLoading()
                account.deleting -> RDState("Account deletion in progress", "Your fan profile is unavailable.")
                else -> PillButton(if (uid == null) "Sign in" else "Choose username", { accountSheet = true },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp))
            }
        }
        if (uid != null && !account.deleting) {
            item { ProfileLink("Your race lists", "Organise Grands Prix in private lists", { onLists(uid) }) }
            item { ProfileLink("Season in review", "Preview a card from your viewing history", onRecap) }
            item { ProfileLink("Private viewing statistics", "Your race history", onStats) }
        }
        item { ProfileLink("Device favourites", "Saved on this device", { editingDevice = true }) }
    }
    if (editingDevice) FavoritesPickerSheet(drivers, teams, favorites, sharing = false,
        onFinish = { dashboard.setFavorites(it); editingDevice = false }, onSkip = { editingDevice = false })
    if (accountSheet) AccountSheet(accountModel) { accountSheet = false }
}

@Composable
internal fun VisitorFanProfile(
    uid: String,
    accountModel: AccountViewModel,
    onBack: () -> Unit,
    onRace: (String) -> Unit,
    onDiscussion: (String, String) -> Unit,
    onEditOwnProfile: () -> Unit,
    onLists: () -> Unit
) {
    val account by accountModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Fan profile", onBack)
        FanProfileBody(uid, account, accountModel, owner = account.uid == uid, onRace, onDiscussion,
            onEdit = if (account.uid == uid) onEditOwnProfile else null, onLists = onLists)
    }
}

@Composable
private fun FanProfileBody(
    uid: String, account: AccountState, accountModel: AccountViewModel, owner: Boolean,
    onRace: (String) -> Unit, onDiscussion: (String, String) -> Unit,
    onEdit: (() -> Unit)? = null, onStats: (() -> Unit)? = null, onDevice: (() -> Unit)? = null,
    onLists: (() -> Unit)? = null, onRecap: (() -> Unit)? = null
) {
    if (account.loading || account.uid != null && account.safetyLoading) {
        CommunityLoading()
        return
    }
    if (uid in account.blocked || owner && account.deleting) {
        TrackingList { item { RDState("Profile unavailable", "This fan profile cannot be displayed.") } }
        return
    }
    if (account.uid != null && account.safetyError != null) {
        TrackingList { item { CommunityError(account.safetyError) } }
        return
    }
    key(uid, account.uid) {
        val repository = remember { FanCommunityRepository() }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var result by remember { mutableStateOf<CommunityLoad<FanProfile?>>(CommunityLoad.Loading) }
        var page by remember { mutableStateOf(FanReviewPage(emptyList(), null)) }
        var error by remember { mutableStateOf<String?>(null) }
        var loadingMore by remember { mutableStateOf(false) }
        var retry by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(lifecycle, retry, account.blocked) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                result = CommunityLoad.Loading
                error = null
                page = FanReviewPage(emptyList(), null)
                communityResult { repository.profile(uid) }
                    .onSuccess { result = CommunityLoad.Ready(it.profile); page = it.page }
                    .onFailure { result = CommunityLoad.Failed(communityError(it)) }
            }
        }
        val profile = (result as? CommunityLoad.Ready)?.value
        val tracking = LocalTracking.current
        val raceMeta = tracking?.let { trackingMetadata(it.model, profile?.races?.map(FanRace::id).orEmpty()) }.orEmpty()
        val initial = profile?.username ?: account.username.takeIf { owner }
        TrackingList {
            if (initial != null) item("fan-identity") {
                FanIdentity(initial, owner, onEdit, profile?.let {
                    {
                        if (!owner) CommunitySafetyMenu(accountModel, CommunityTarget("", "", uid),
                            contentDescription = "Fan profile safety actions")
                    }
                })
            }
            when (val loaded = result) {
                CommunityLoad.Loading -> item("fan-loading") { CommunityLoading() }
                is CommunityLoad.Failed -> item("fan-error") { CommunityError(loaded.message) { retry++ } }
                is CommunityLoad.Ready -> if (profile == null) {
                    item("fan-unavailable") { RDState("Profile unavailable", "This fan profile cannot be displayed.") }
                }
            }
            if (onLists != null && owner) item("your-race-lists") {
                ProfileLink("Your race lists", "Private drafts and published collections", onLists)
            }
            if (profile != null) {
                if (onLists != null && !owner) item("fan-connection") {
                    FanConnectionActions(uid, account, accountModel, onLists)
                }
                val favoriteRaces = profile.races
                if (!profile.favorites.isEmpty || favoriteRaces.isNotEmpty()) {
                    item("fan-favourites") { FanSection("Favourites") }
                    if (!profile.favorites.isEmpty) item("fan-grid") { FavoriteGrid(profile.favorites) }
                    if (favoriteRaces.isNotEmpty()) item("fan-race-tickets") {
                        RDCard(Modifier.fillMaxWidth()) {
                            favoriteRaces.forEachIndexed { index, race ->
                                if (index > 0) Spacer(Modifier.height(1.dp).fillMaxWidth().background(RD.hair))
                                Box(Modifier.padding(horizontal = 10.dp)) {
                                    TrackingRaceRow(race.id, raceMeta[race.id] ?: race.tracking(), null) { onRace(race.id) }
                                }
                            }
                        }
                    }
                }
                profile.stats?.let { stats ->
                    item("fan-stats") {
                        FanSection("Viewing statistics")
                        Spacer(Modifier.height(8.dp))
                        RDCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                FanStat(stats.races, if (stats.races == 1) "Grand Prix watched" else "Grands Prix watched", Modifier.weight(1f))
                                FanStat(stats.viewings, if (stats.viewings == 1) "Viewing" else "Viewings", Modifier.weight(1f))
                            }
                        }
                    }
                }
                val reviews = page.reviews.filterNot { it.authorUid in account.blocked }
                if (onStats != null) item("fan-private") {
                    ProfileLink("Private viewing statistics", "Your race history", onStats)
                }
                if (onRecap != null) item("fan-season-recap") {
                    ProfileLink("Season in review", "Preview a card from your viewing history", onRecap)
                }
                item("fan-reviews") { FanSection("Reviews") }
                if (reviews.isEmpty() && page.cursor == null) item("fan-no-reviews") {
                    Caption(if (owner) "Your written race reviews will appear here." else "No public reviews yet.", maxLines = Int.MAX_VALUE)
                }
                items(reviews, key = { it.key }, contentType = { "fan-review" }) { review ->
                    FanReviewCard(review, tracking?.obscured(review.race.id) == true, compact = false,
                        onRace = { onRace(review.race.id) }, onDiscussion = { onDiscussion(review.race.id, review.id) })
                }
                page.cursor?.let { cursor ->
                    item("fan-load-more") {
                        TextButton(onClick = {
                            if (!loadingMore) {
                                loadingMore = true
                                error = null
                                scope.launch {
                                    communityResult { repository.reviews(uid, cursor) }.onSuccess {
                                        if (page.cursor == cursor) page = FanReviewPage((page.reviews + it.reviews).distinctBy(FanReview::key), it.cursor)
                                    }.onFailure { error = communityError(it) }
                                    loadingMore = false
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !loadingMore) {
                            Text(if (loadingMore) "Loading…" else "Load more reviews")
                        }
                        CommunityError(error)
                    }
                }
            }
            if (onStats != null && profile == null) item("fan-private") {
                ProfileLink("Private viewing statistics", "Your race history", onStats)
            }
            if (onDevice != null) item("fan-device") { ProfileLink("Device favourites", "Saved on this device", onDevice) }
        }
    }
}

@Composable
private fun FanIdentity(username: String, owner: Boolean, onEdit: (() -> Unit)?, safety: (@Composable () -> Unit)?) {
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RD.Shape).background(MaterialTheme.colorScheme.surfaceVariant)
                    .clearAndSetSemantics {}, Alignment.Center) {
                    RDDisplay(username.firstOrNull()?.uppercase().orEmpty(), size = 27)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CommunityHeading("@$username", style = MaterialTheme.typography.headlineMedium)
                    if (owner) Caption("Your public fan profile", maxLines = Int.MAX_VALUE)
                }
                safety?.invoke()
            }
            onEdit?.let { action ->
                PillButton("Edit profile", action, Modifier.fillMaxWidth().heightIn(min = 48.dp), primary = false)
            }
        }
    }
}

@Composable
internal fun FanSection(title: String) {
    CommunityHeading(title, Modifier.padding(top = 8.dp), MaterialTheme.typography.titleLarge)
}

@Composable
private fun FanStat(value: Int, label: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        RDDisplay(java.text.NumberFormat.getIntegerInstance().format(value), size = 32)
        Caption(label, maxLines = Int.MAX_VALUE)
    }
}

@Composable
internal fun FavoriteGrid(favorites: Favorites) {
    val drivers = remember { driverOptions(emptyList()).associateBy { it.key } }
    val choices = listOfNotNull(
        favorites.driver1?.let { "Driver" to (drivers[it]?.title ?: it) },
        favorites.driver2?.let { "Second driver" to (drivers[it]?.title ?: it) },
        favorites.team?.let { "Team" to ConstructorBrand.resolve(it).displayName }
    )
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
            choices.forEachIndexed { index, (label, value) ->
                if (index > 0) Spacer(Modifier.height(1.dp).fillMaxWidth().background(RD.hair))
                Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Caption(label)
                    Text(value, color = RD.ink, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
internal fun ProfileLink(title: String, subtitle: String, onClick: () -> Unit) {
    RDCard(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = rememberHapticClick(onClick = onClick))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = RD.ink, style = MaterialTheme.typography.titleMedium)
                Caption(subtitle, maxLines = Int.MAX_VALUE)
            }
            CommunityArrow()
        }
    }
}

@Composable
internal fun FanReviewCard(
    review: FanReview, shielded: Boolean, compact: Boolean,
    onRace: () -> Unit, onDiscussion: () -> Unit, onAuthor: (() -> Unit)? = null
) {
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = "Open Grand Prix", onClick = rememberHapticClick(onClick = onRace)),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(review.race.name, color = RD.ink, style = MaterialTheme.typography.titleMedium)
                    Caption("${review.race.season} · Round ${review.race.round}", maxLines = Int.MAX_VALUE)
                }
                CommunityArrow()
            }
            if (shielded) {
                Caption("Spoiler shield on", maxLines = Int.MAX_VALUE)
            } else {
                if (onAuthor != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { FanAuthorLink(review.username, onClick = onAuthor) }
                        CommunityScore(review.halfSteps / 2.0)
                    }
                } else CommunityScore(review.halfSteps / 2.0)
                Text(review.text, color = RD.ink, style = MaterialTheme.typography.bodyLarge,
                    maxLines = if (compact) 3 else 6, overflow = TextOverflow.Ellipsis)
                Caption(communityDate(review.createdAt), maxLines = Int.MAX_VALUE)
                TextButton(onClick = onDiscussion, modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(0.dp)) { Text("Read review") }
            }
        }
    }
}

private fun FanRace.tracking(): TrackingRace? {
    val watchedDate = runCatching { java.time.LocalDate.parse(date) }.getOrNull() ?: return null
    return TrackingRace(RaceIdentity(season, round), name, watchedDate, circuit, "", null)
}

@Composable
internal fun FanAuthorLink(username: String, label: AnnotatedString = AnnotatedString("@$username"), onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) {
        Text(label, color = RD.ink, style = MaterialTheme.typography.titleMedium)
    }
}
