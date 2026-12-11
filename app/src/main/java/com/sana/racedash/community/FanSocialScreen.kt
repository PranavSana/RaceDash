package com.sana.racedash.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.sana.racedash.DeepLink
import com.sana.racedash.DeepLinkTarget
import com.sana.racedash.ui.share.shareText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.functions.FirebaseFunctionsException
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun <T> socialLoad(account: AccountState, vararg keys: Any?, read: suspend () -> T): CommunityLoad<T> =
    key(account.uid, account.blocked) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val ready = account.socialReady()
        val result by produceState<CommunityLoad<T>>(CommunityLoad.Loading, lifecycle, ready, keys.toList()) {
            if (!ready) return@produceState
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                value = CommunityLoad.Loading
                value = communityResult { read() }.fold({ CommunityLoad.Ready(it) }, { CommunityLoad.Failed(socialError(it)) })
            }
        }
        if (ready) result else CommunityLoad.Loading
    }

internal fun AccountState.socialReady() = !loading && !deleting && (uid == null || !safetyLoading && safetyError == null)

internal fun socialError(error: Throwable): String = (error as? FirebaseFunctionsException)?.let {
    when (it.code) {
        FirebaseFunctionsException.Code.INVALID_ARGUMENT,
        FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED,
        FirebaseFunctionsException.Code.ABORTED,
        FirebaseFunctionsException.Code.NOT_FOUND -> it.message
        FirebaseFunctionsException.Code.UNAUTHENTICATED -> "RaceDash couldn’t verify this request. Use a verified installation and sign in again if needed."
        else -> communityError(it)
    }
} ?: communityError(error)

@Composable
internal fun FanListsScreen(
    author: String?, model: AccountViewModel, onBack: () -> Unit, onList: (String) -> Unit,
    onCreate: () -> Unit
) {
    val account by model.state.collectAsStateWithLifecycle()
    val owner = author != null && author == account.uid
    val repo = remember { FanSocialRepository() }
    var version by remember { mutableIntStateOf(0) }
    val loaded = socialLoad(account, author, version) { repo.lists(author) }
    val paging = rememberFanPagination(account, loaded)
    val scope = rememberCoroutineScope()
    val tracking = LocalTracking.current
    Column(Modifier.fillMaxSize()) {
        RDTopBar(if (owner) "Your lists" else "Race lists", onBack)
        TrackingList {
            if (owner) item("new-list") {
                CommunityHeading("Your race lists", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(8.dp))
                ProfileLink("Create a list", "Start with a private draft", onCreate)
            }
            if (tracking?.unknownShield == true) item("fan-lists-spoilers") { CommunityUnknownSpoilers() }
            when (loaded) {
                CommunityLoad.Loading -> item { SocialLoading(account) }
                is CommunityLoad.Failed -> item { CommunityError(loaded.message) { version++ } }
                is CommunityLoad.Ready -> {
                    val page = paging?.page ?: loaded.value
                    val rows = page.lists.filterNot { it.authorUid in account.blocked }
                    if (rows.isEmpty() && page.cursor == null) item {
                        RDState(if (owner) "No lists yet" else "No public lists yet",
                            if (owner) "Collect Grands Prix you want to revisit or organise a season project." else "Check Discover for editorial collections.",
                            art = StateArtwork.LISTS)
                    }
                    items(rows, key = FanList::id, contentType = { "fan-list" }) { row ->
                        FanListTile(row, tracking, owner) { onList(row.id) }
                    }
                    if (paging != null && page.cursor != null) item("fan-lists-more") {
                        FanLoadMore("Load more lists", paging) {
                            scope.launch {
                                paging.loadMore { current ->
                                    current.cursor?.let { current.append(repo.lists(cursor = it)) } ?: current
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FanListTile(list: FanList, tracking: TrackingUi?, owner: Boolean = false, onClick: () -> Unit) {
    val shielded = list.raceIds.any { tracking?.obscured(it) == true }
    val coverId = list.raceIds.firstOrNull()
    val cachedSeasons = tracking?.model?.seasons?.collectAsStateWithLifecycle()?.value.orEmpty()
    val coverSeason = coverId?.let(RaceIdentity::parse)?.season
    if (tracking != null && coverSeason != null && coverSeason < OPENF1_FIRST_SEASON) {
        // Legacy seasons are bundled. Cover previews never trigger extra Firestore reads.
        LaunchedEffect(coverSeason, tracking.model) { tracking.model.loadSeason(coverSeason) }
    }
    val cachedRaces = coverSeason?.let { (cachedSeasons[it] as? CommunityLoad.Ready)?.value }
    val outline = cachedRaces?.firstOrNull { it.id == coverId }?.artworkKey
    RDCard(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open race list",
        onClick = rememberHapticClick(onClick = onClick))) {
        Column(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (LocalDensity.current.fontScale <= 1.4f) {
                    CommunityCircuitPanel(outline, coverSeason, Modifier.size(76.dp, 56.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CommunityHeading(if (shielded) "Race list" else list.title, style = MaterialTheme.typography.titleMedium)
                    if (shielded) Caption("Spoiler shield on", maxLines = Int.MAX_VALUE)
                    else {
                        val amount = if (list.raceIds.size == 1) "1 Grand Prix" else "${list.raceIds.size} Grands Prix"
                        val identity = when {
                            list.hidden -> "Hidden by moderation"
                            owner -> if (list.published) "Public" else "Private"
                            list.username.isNotBlank() -> "@${list.username}"
                            else -> null
                        }
                        Caption(listOfNotNull(identity, amount).joinToString(" · "), maxLines = Int.MAX_VALUE)
                    }
                }
                CommunityArrow()
            }
            if (!shielded) tracking?.snapshot?.progress(list.raceIds)?.takeIf { it.completed > 0 }?.let {
                ProgressMeter(it)
            }
        }
    }
}

@Composable
private fun SocialLoading(account: AccountState) {
    if (account.deleting) RDState("Account deletion in progress", "Community account actions are unavailable.")
    else if (account.safetyError != null) CommunityError(account.safetyError)
    else CommunityLoading()
}

@Composable
internal fun FanListScreen(
    id: String, model: AccountViewModel, onBack: () -> Unit, onEdit: () -> Unit,
    onRace: (String) -> Unit, onAuthor: (String) -> Unit
) {
    val account by model.state.collectAsStateWithLifecycle()
    val repo = remember { FanSocialRepository() }
    key(account.uid, id) {
        val tracking = LocalTracking.current
        val scope = rememberCoroutineScope()
        var version by remember { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var signIn by rememberSaveable { mutableStateOf(false) }
        var consent by rememberSaveable { mutableStateOf(false) }
        var confirmDelete by rememberSaveable { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val loaded = socialLoad(account, id, version) { repo.detail(id) }
        val detail = (loaded as? CommunityLoad.Ready)?.value?.takeUnless { it.list.authorUid in account.blocked }
        fun mutate(delete: Boolean, liked: Boolean = false) {
            if (busy) return
            busy = true
            error = null
            scope.launch {
                val result = communityResult { if (delete) repo.remove(id) else repo.like(id, liked) }
                withContext(Dispatchers.Main.immediate) {
                    busy = false
                    result.onSuccess { if (delete) onBack() else version++ }.onFailure {
                        val reason = ((it as? FirebaseFunctionsException)?.details as? Map<*, *>)?.get("reason")
                        if (!delete && reason in setOf("terms-required", "username-required")) consent = true
                        else error = socialError(it)
                    }
                }
            }
        }
        val context = LocalContext.current
        val shareable = detail?.list?.takeIf { it.published && it.raceIds.none { race -> tracking?.obscured(race) == true } }
        Column(Modifier.fillMaxSize()) {
            RDTopBar("Race list", onBack, onShare = shareable?.let { list ->
                { shareText(context, DeepLink.shareText(DeepLinkTarget.FanList(list.id), "")) }
            }, shareLabel = "Share race list")
            TrackingList {
                if (tracking?.unknownShield == true) item("fan-list-spoilers") { CommunityUnknownSpoilers() }
                when (loaded) {
                    CommunityLoad.Loading -> item { SocialLoading(account) }
                    is CommunityLoad.Failed -> item { CommunityError(loaded.message) { version++ } }
                    is CommunityLoad.Ready -> if (detail == null) item {
                        RDState("List unavailable", "This race list cannot be displayed.")
                    }
                }
                if (detail != null) {
                    val list = detail.list
                    val owner = account.uid == list.authorUid
                    val shielded = list.raceIds.any { tracking?.obscured(it) == true }
                    item("fan-list-header") {
                        CommunityHeading(if (shielded) "Race list" else list.title, style = MaterialTheme.typography.displaySmall)
                        if (shielded) Caption("Spoiler shield on · List title and description are hidden.", maxLines = Int.MAX_VALUE)
                        else {
                            Spacer(Modifier.height(5.dp))
                            if (owner) {
                                Caption(if (list.hidden) "Hidden by moderation" else if (list.published) "Public list" else "Private list")
                                if (list.published) Caption(communityCount(list.likes.toLong(), "like"))
                            } else FanAuthorLink(list.username) { onAuthor(list.authorUid) }
                            if (detail.description.isNotBlank()) Text(detail.description, color = RD.ink, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (!shielded && !list.hidden && list.raceIds.isNotEmpty()) item("fan-list-progress") {
                        val progress = tracking?.snapshot?.progress(list.raceIds)
                        if (progress != null) ProgressMeter(progress)
                        else Caption(if (list.raceIds.size == 1) "1 Grand Prix" else "${list.raceIds.size} Grands Prix")
                    }
                    if (owner || !shielded) item("fan-list-actions") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (owner) {
                                if (!list.hidden) TextButton(onClick = onEdit, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Edit list") }
                                TextButton(onClick = { confirmDelete = true }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete list") }
                            } else {
                                TextButton(onClick = {
                                    if (account.uid == null) signIn = true else mutate(false, !detail.liked)
                                }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(if (detail.liked) "Unlike list" else "Like list")
                                }
                                Caption(communityCount(list.likes.toLong(), "like"), Modifier.weight(1f), maxLines = Int.MAX_VALUE)
                                CommunitySafetyMenu(model, CommunityTarget("", "", list.authorUid, listId = list.id),
                                    contentDescription = "Race list safety actions")
                            }
                        }
                        CommunityError(if (confirmDelete) null else error)
                    }
                    if (detail.races.isEmpty() && !list.hidden) item {
                        Caption("No Grands Prix in this list yet.", maxLines = Int.MAX_VALUE)
                    }
                    if (detail.races.isNotEmpty()) item("fan-list-races") { FanSection("Grands Prix") }
                    items(detail.races, key = FanRace::id, contentType = { "race-ticket" }) { race ->
                        val watched = tracking?.snapshot?.byRace?.containsKey(race.id) == true
                        RDCard(Modifier.fillMaxWidth()) {
                            Box(Modifier.padding(horizontal = 12.dp)) {
                                TrackingRaceRow(race.id, race.trackingRace(), if (watched) "Watched" else null,
                                    illustrated = true) { onRace(race.id) }
                            }
                        }
                    }
                }
            }
        }
        if (signIn) AccountSheet(model, signInOnly = true) { signIn = false }
        if (consent) ParticipationGate(model, { consent = false }) { LaunchedEffect(Unit) { consent = false } }
        if (confirmDelete) AlertDialog(onDismissRequest = { if (!busy) confirmDelete = false },
            title = { Text("Delete race list?") },
            text = { Column { Text("The list and its likes will be removed."); CommunityError(error) } },
            confirmButton = { TextButton(onClick = { mutate(true) }, enabled = !busy) { Text(if (busy) "Deleting…" else "Delete list") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }, enabled = !busy) { Text("Cancel") } })
    }
}

@Composable
internal fun FanConnectionActions(target: String, account: AccountState, model: AccountViewModel) {
    val repo = remember { FanSocialRepository() }
    key(account.uid, target) {
        var update by remember { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        var signIn by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val state = socialLoad(account, target, update) { repo.lists(target).connection }
        val connection = (state as? CommunityLoad.Ready)?.value
        fun change(mute: Boolean) {
            if (account.uid == null) { signIn = true; return }
            if (connection == null || busy) return
            busy = true
            error = null
            scope.launch {
                communityResult {
                    if (mute) repo.mute(target, !connection.muted)
                    else repo.follow(target, !connection.following)
                }.onSuccess { update++ }.onFailure { error = socialError(it) }
                busy = false
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { change(false) }, enabled = !busy && connection != null,
                    modifier = Modifier.heightIn(min = 48.dp), shape = RD.Shape,
                    colors = ButtonDefaults.buttonColors(containerColor = RD.Red, contentColor = androidx.compose.ui.graphics.Color.White)) {
                    Text(when {
                        connection == null -> "Loading connection…"
                        connection.following -> "Unfollow"
                        else -> "Follow"
                    })
                }
                if (connection?.following == true) TextButton(onClick = { change(true) }, enabled = !busy,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text(if (connection.muted) "Unmute activity" else "Mute activity") }
            }
            if (state is CommunityLoad.Failed) CommunityError(state.message) { update++ }
            CommunityError(error)
        }
        if (signIn) AccountSheet(model, signInOnly = true) { signIn = false }
    }
}

private data class ActivityEntry(val key: String, val millis: Long, val list: FanList? = null, val review: FanReview? = null)

@Composable
internal fun FollowingScreen(
    model: AccountViewModel, onBack: () -> Unit, onDiscover: () -> Unit,
    onList: (String) -> Unit, onProfile: (String) -> Unit, onRace: (String) -> Unit,
    onDiscussion: (String, String) -> Unit
) {
    val account by model.state.collectAsStateWithLifecycle()
    val tracking = LocalTracking.current
    val repo = remember { FanSocialRepository() }
    var retry by remember { mutableIntStateOf(0) }
    var signIn by rememberSaveable { mutableStateOf(false) }
    var showFans by rememberSaveable { mutableStateOf(false) }
    val loaded = if (account.uid == null) CommunityLoad.Loading else socialLoad(account, retry) { repo.activity() }
    val paging = rememberFanPagination(account, loaded)
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Following", onBack)
        TrackingList {
            if (tracking?.unknownShield == true) item("following-spoilers") { CommunityUnknownSpoilers() }
            if (account.uid == null && !account.loading) item {
                RDState("Your following feed", "Follow fans from their profiles to see new public reviews and race lists.")
                TextButton(onClick = { signIn = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Sign in") }
            } else when (loaded) {
                CommunityLoad.Loading -> item { SocialLoading(account) }
                is CommunityLoad.Failed -> item { CommunityError(loaded.message) { retry++ } }
                is CommunityLoad.Ready -> {
                    val page = paging?.page ?: loaded.value
                    val hasMore = page.listCursor != null || page.reviewCursor != null
                    val fans = page.following.filterNot { it.uid in account.blocked }
                    val entries = (
                        page.lists.filterNot { it.authorUid in account.blocked }.map { ActivityEntry("list-${it.id}", it.createdAt, list = it) } +
                        page.reviews.filterNot { it.authorUid in account.blocked }.map { ActivityEntry("review-${it.key}", it.createdAt, review = it) }
                    ).sortedWith(compareByDescending<ActivityEntry> { it.millis }.thenBy { it.key })
                    if (fans.isNotEmpty()) item("fans") {
                        ProfileLink("Fans you follow", if (showFans) "Hide fans" else "Manage follows and mutes") { showFans = !showFans }
                    }
                    if (showFans) items(fans, key = { "fan-${it.uid}" }) { fan ->
                        ProfileLink("@${fan.username}", if (fan.muted) "Activity muted" else "Following") { onProfile(fan.uid) }
                    }
                    if (entries.isEmpty() && !hasMore) item("empty-activity") {
                        RDState(if (fans.isEmpty()) "Find fans to follow" else "No recent activity",
                            if (fans.isEmpty()) "Start with the race reviews and lists on Discover." else "New public reviews and lists from unmuted fans appear here.", art = StateArtwork.FOLLOWING)
                        TextButton(onClick = onDiscover, modifier = Modifier.heightIn(min = 48.dp)) { Text("Explore Discover") }
                    } else item("activity-heading") {
                        FanSection("Latest activity")
                    }
                    items(entries, key = ActivityEntry::key, contentType = { if (it.list != null) "fan-list" else "fan-review" }) { entry ->
                        entry.list?.let { list -> FanListTile(list, tracking) { onList(list.id) } }
                        entry.review?.let { review ->
                            FanReviewCard(review, tracking?.obscured(review.race.id) == true, compact = true,
                                onRace = { onRace(review.race.id) }, onDiscussion = { onDiscussion(review.race.id, review.id) },
                                onAuthor = { onProfile(review.authorUid) })
                        }
                    }
                    if (paging != null && hasMore) item("activity-more") {
                        FanLoadMore("Load more activity", paging) {
                            scope.launch {
                                paging.loadMore { current ->
                                    val lists = current.listCursor
                                    val reviews = current.reviewCursor
                                    if (lists == null && reviews == null) current
                                    else current.append(repo.activity(lists, reviews), lists != null, reviews != null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (signIn) AccountSheet(model, signInOnly = true) { signIn = false }
}
