package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sana.racedash.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RaceCommunityScreen(
    viewModel: RaceCommunityViewModel,
    accountViewModel: AccountViewModel,
    onBack: () -> Unit,
    onRaceDetails: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onArchivedResultsFallback: (() -> Unit)? = null,
    initialRate: Boolean = false,
    ratingRequested: Boolean = false,
    onRatingRequestHandled: () -> Unit = {},
    onAuthor: ((String) -> Unit)? = null
) {
    val observedState by viewModel.state.collectAsStateWithLifecycle()
    val observedAccount by accountViewModel.state.collectAsStateWithLifecycle()
    // Lazy content must use the same snapshot as its prepared thread controllers.
    val state = observedState
    val account = observedAccount
    val tracking = LocalTracking.current
    val shielded = tracking?.obscured(viewModel.raceId, allowReveal = true) == true
    val queued = tracking?.snapshot?.shielded(viewModel.raceId) == true
    var compose by rememberSaveable { mutableStateOf(initialRate) }
    var delete by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable(viewModel.raceId) { mutableStateOf(CommentSort.BEST) }
    var collapsed by rememberSaveable(viewModel.raceId) { mutableStateOf(emptyList<String>()) }
    var savedVersion by remember { mutableIntStateOf(state.saved) }
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val visibleKeys by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.toSet() } }
    val visibleRoots = visibleThreadIds(visibleKeys)
    key(account.uid, shielded) {
        CommunityLifecycle({ viewModel.start(account.uid, showDiscussion = !shielded) }, viewModel::stop)
    }
    LaunchedEffect(state.saved) {
        if (state.saved != savedVersion) {
            val message = if (delete) "Contribution deleted" else "Rating saved"
            compose = false; delete = false; savedVersion = state.saved
            snackbar.showSnackbar(message)
        }
    }
    val threads = (if (shielded) emptyList() else state.reviews).associate { review ->
        review.id to key(review.id) {
            val model: DiscussionViewModel = viewModel(key = "inline/${viewModel.raceId}/${review.id}",
                factory = communityFactory { DiscussionViewModel(viewModel.raceId, review.id) })
            rememberDiscussionThread(model, accountViewModel, visibleKeys,
                active = review.id in visibleRoots && review.id !in collapsed, sort = sort, initialReview = review)
        }
    }
    fun edit() { viewModel.clearError(); compose = true }
    LaunchedEffect(ratingRequested) {
        if (ratingRequested) {
            edit()
            onRatingRequestHandled()
        }
    }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Community", onBack, onShare = onShare, shareLabel = "Share Community")
        when (val result = state.race) {
            CommunityLoad.Loading -> CommunityLoading()
            is CommunityLoad.Failed -> {
                CommunityError(result.message) { viewModel.start(account.uid) }
                onArchivedResultsFallback?.let { ArchivedResultsFallback(it) }
            }
            is CommunityLoad.Ready -> {
                val race = result.value
                if (race == null || !race.completed) {
                    val detail = if (result.fromCache) "Connect to load the Community page." else "This race has no Community page available."
                    RDState("Community unavailable", detail)
                    onArchivedResultsFallback?.let { ArchivedResultsFallback(it) }
                } else {
                    val raceMetadata = race.race.trackingRace()
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                            item("race-header", contentType = "race-header") {
                                CommunityRaceHeader(race, onRaceDetails, showScore = !shielded)
                                CacheNotice(result.fromCache)
                            }
                            if (tracking != null) item("race-actions", contentType = "race-actions") {
                                RaceTrackingActions(raceMetadata, ::edit, Modifier.padding(vertical = 12.dp))
                            }
                            if (shielded) item("spoiler-shield", contentType = "spoiler-shield") {
                                tracking?.let { ui ->
                                    val held = ui.heldRaceId == viewModel.raceId
                                    SpoilerNotice(if (queued || held) "Reveal ratings & discussion" else "Show anyway", {
                                        if (held) ui.clearHold(viewModel.raceId)
                                        if (queued) ui.model.reveal(viewModel.raceId)
                                        if (!queued && !held) ui.model.showUnconfirmed()
                                    }, waiting = !queued && !held, deviceHold = held)
                                }
                            } else {
                                item("own-rating", contentType = "own-rating") {
                                    when (val ownResult = state.own) {
                                        CommunityLoad.Loading -> CommunityLoading()
                                        is CommunityLoad.Failed -> CommunityError(ownResult.message) { viewModel.user(account.uid) }
                                        is CommunityLoad.Ready -> {
                                            val own = ownResult.value?.takeUnless { it.deleted }
                                            if (own == null) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) { RDLabel("Your rating"); Caption(if (account.uid == null) "Sign in to contribute" else "Not rated yet", Modifier.padding(top = 4.dp), maxLines = Int.MAX_VALUE) }
                                                TextButton(onClick = { edit() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Rate this race") }
                                            }
                                            else CompactOwnRating(own, state.busy, ::edit, { viewModel.clearError(); delete = true })
                                            CacheNotice(ownResult.fromCache)
                                        }
                                    }
                                }
                                item("discussion-header", contentType = "discussion-header") {
                                    HorizontalDivider(color = RD.hair, modifier = Modifier.padding(top = 12.dp))
                                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("Discussion", color = RD.ink, style = MaterialTheme.typography.headlineSmall,
                                                modifier = Modifier.semantics { heading() })
                                            Caption("Reviews · newest first", maxLines = Int.MAX_VALUE)
                                        }
                                        IconButton(onClick = rememberHapticClick {
                                            threads.values.forEach { it.model.refreshComments() }; viewModel.refresh()
                                        }, enabled = !state.reviewsLoading, modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Outlined.Refresh, "Refresh conversation", Modifier.size(18.dp), tint = RD.secondary)
                                        }
                                    }
                                    CommentSortControl(sort) { sort = it }
                                }

                                if (state.error != null && !compose && !delete) item { CommunityError(state.error, viewModel::refresh) }
                                if (state.reviewsLoading && state.reviews.isEmpty()) item { CommunityLoading() }
                                if (!state.reviewsLoading && state.reviews.isEmpty() && state.error == null) item(key = "discussion-empty", contentType = "discussion-empty") {
                                    DiscussionEmptyState(discussionEmpty(race), race.ratingCount) { edit() }
                                }
                                if (account.uid != null && (account.safetyLoading || account.safetyError != null)) item {
                                    if (account.safetyLoading) CommunityLoading() else CommunityError(account.safetyError)
                                } else state.reviews.forEach { initial ->
                                    val thread = threads.getValue(initial.id)
                                    val review = thread.review ?: initial
                                    item(threadKey(initial.id, "review"), contentType = "review") {
                                        CommunityReviewThreadRoot(viewModel.raceId, review, accountViewModel, account,
                                            initial.id in collapsed, state.busy, { collapsed = collapsed - initial.id; thread.reply("") }, ::edit,
                                            { viewModel.clearError(); delete = true },
                                            { collapsed = (collapsed + initial.id).distinct() }, { collapsed = collapsed - initial.id }, onAuthor)
                                    }
                                    if (initial.id !in collapsed) discussionThreadItems(thread, accountViewModel, depthOffset = 1)
                                }
                                if (state.more) item("more-reviews", contentType = "more-reviews") {
                                    TextButton(onClick = viewModel::more, enabled = !state.reviewsLoading, modifier = Modifier.heightIn(min = 48.dp),
                                        colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) {
                                        Text(if (state.reviewsLoading) "Loading…" else "Load more reviews")
                                    }
                                }
                            }
                        }
                        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                    }
                    if (compose && !shielded) ParticipationGate(accountViewModel, onDismiss = { compose = false }) {
                        if (state.ownUid == account.uid && state.own is CommunityLoad.Ready)
                            ReviewComposer((state.own as CommunityLoad.Ready).value?.takeUnless { it.deleted }, state.busy, state.error, viewModel::save, { compose = false }, context = "${race.season} · ${race.name}")
                        else CommunityLoading()
                    }
                    if (delete && !shielded) CommunityDeleteDialog("Delete your rating and review?", state.busy, state.error, viewModel::delete) { delete = false }
                }
            }
        }
    }
}

@Composable
private fun ArchivedResultsFallback(onOpen: () -> Unit) {
    TextButton(onClick = rememberHapticClick(onClick = onOpen),
        modifier = Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp)) {
        Text("View race results")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommunityRaceHeader(race: CommunityRace, onRaceDetails: (() -> Unit)?, showScore: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center) {
            Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) { RDLabel("${race.season} · ROUND ${race.round}") }
            if (onRaceDetails != null) TextButton(onClick = rememberHapticClick(onClick = onRaceDetails),
                modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Race details") }
        }
        RDDisplay(race.name, size = 32)
        Caption(race.race.circuit.location.ifBlank { race.circuit }, maxLines = Int.MAX_VALUE)
        if (!showScore) Caption(race.race.date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)), maxLines = Int.MAX_VALUE)
        if (showScore) Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (race.ratingCount > 0) CommunityScore(race.average, prominent = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RDLabel("Community rating")
                if (race.ratingCount == 0L) Text("No ratings yet", color = RD.ink, style = MaterialTheme.typography.titleLarge)
                Caption("${communityCount(race.ratingCount, "rating")} · ${communityCount(race.reviewCount, "written review")} · ${communityCount(race.commentCount, "comment")}", maxLines = Int.MAX_VALUE)
            }
        }
        HorizontalDivider(color = RD.hair)
    }
}

/** The review feed is empty: say whether nobody has rated, or people rated without writing, and offer the explicit next step. */
@Composable
internal fun DiscussionEmptyState(kind: DiscussionEmpty, ratingCount: Long, onAction: () -> Unit) {
    val (title, detail, action) = when (kind) {
        DiscussionEmpty.NO_RATINGS -> Triple("No ratings yet", "Be the first to rate this race.", "Rate this race")
        DiscussionEmpty.NO_WRITTEN_REVIEWS -> Triple("No reviews yet", "${communityCount(ratingCount, "rating")} so far. Share what made this race worth watching.", "Write the first review")
        DiscussionEmpty.NOTHING_TO_SHOW -> Triple("No reviews to show right now", "Use refresh above, or check back soon.", null)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp).testTag("discussion-empty")) {
        Text(title, color = RD.ink, style = MaterialTheme.typography.titleSmall)
        Caption(detail, Modifier.padding(top = 4.dp), maxLines = 3)
        if (action != null) TextButton(onClick = rememberHapticClick(onClick = onAction), contentPadding = PaddingValues(horizontal = 4.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text(action) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompactOwnRating(own: CommunityReview, busy: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RDLabel("Your rating")
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center) {
            if (!own.hidden) RatingStars(own.halfSteps / 2.0)
            Row {
                TextButton(onClick = rememberHapticClick(onClick = onEdit), enabled = !busy && !own.hidden, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (own.text.isBlank()) "Add review" else "Edit") }
                TextButton(onClick = rememberHapticClick(onClick = onDelete), enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete") }
            }
        }
        if (own.hidden) Caption("This contribution was removed by moderation.", maxLines = 3)
        else if (own.text.isNotBlank()) Text(own.text, color = RD.secondary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
    }
}

@Composable
internal fun CommunityReviewCard(review: CommunityReview, blocked: Boolean = false, actions: @Composable () -> Unit = {}, onDiscussion: (() -> Unit)? = null,
    onAuthor: ((String) -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = RD.hair)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (!blocked && !review.deleted && !review.hidden && onAuthor != null && review.authorUid.isNotBlank())
                    FanAuthorLink(review.username) { onAuthor(review.authorUid) }
                else Text(if (blocked) "Blocked user" else if (review.deleted || review.hidden) "Community contribution" else "@${review.username}",
                    color = RD.ink, style = MaterialTheme.typography.titleMedium)
            }
            if (!review.deleted && !review.hidden) actions()
        }
        if (!blocked && !review.hidden && !review.deleted) {
            Caption(communityDate(review.createdMillis) + if (review.updatedMillis > review.createdMillis) " · edited" else "", maxLines = Int.MAX_VALUE)
            if (review.halfSteps > 0) CommunityScore(review.halfSteps / 2.0)
        }
        Text(when { blocked -> "Content from a blocked user is hidden."; review.hidden -> "Review removed by moderation"; review.deleted || review.text.isBlank() -> "Review deleted"; else -> review.text },
            color = if (blocked || review.hidden || review.deleted || review.text.isBlank()) RD.secondary else RD.ink, style = MaterialTheme.typography.bodyLarge)
        if (onDiscussion != null) TextButton(onClick = onDiscussion) { Text("Discussion · ${review.commentCount} comments") }
    }
}

@Composable
internal fun ReviewComposer(existing: CommunityReview?, busy: Boolean, error: String?, onSave: (Int, String) -> Unit, onDismiss: () -> Unit, context: String? = null) {
    var halfSteps by rememberSaveable { mutableIntStateOf(existing?.halfSteps ?: 0) }
    var text by rememberSaveable { mutableStateOf(existing?.text.orEmpty()) }
    CommunityComposerSheet(if (existing == null) "Rate this race" else "Your race rating", context,
        "Save rating", busy, halfSteps in 1..10, error, { onSave(halfSteps, text) }, onDismiss) {
        RatingStars(halfSteps / 2.0, onSelect = { value -> halfSteps = value }, enabled = !busy)
        CommunityField(text, { if (it.length <= COMMUNITY_TEXT_LIMIT) text = it }, "Review (optional)", enabled = !busy, multiline = true)
        Caption("${text.length} / $COMMUNITY_TEXT_LIMIT characters", Modifier.align(Alignment.End))
    }
}
