package com.sana.racedash.community

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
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
fun RaceCommunityScreen(viewModel: RaceCommunityViewModel, accountViewModel: AccountViewModel, onBack: () -> Unit, onRaceDetails: (() -> Unit)? = null, onShare: (() -> Unit)? = null) {
    val observedState by viewModel.state.collectAsStateWithLifecycle()
    val observedAccount by accountViewModel.state.collectAsStateWithLifecycle()
    // Lazy content must use the same snapshot as its prepared thread controllers.
    val state = observedState
    val account = observedAccount
    var compose by rememberSaveable { mutableStateOf(false) }
    var delete by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable(viewModel.raceId) { mutableStateOf(CommentSort.BEST) }
    var collapsed by rememberSaveable(viewModel.raceId) { mutableStateOf(emptyList<String>()) }
    var savedVersion by remember { mutableIntStateOf(state.saved) }
    val listState = rememberLazyListState()
    val visibleKeys by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.toSet() } }
    val visibleRoots = visibleThreadIds(visibleKeys)
    CommunityLifecycle({ viewModel.start(account.uid) }, viewModel::stop)
    LaunchedEffect(account.uid) { viewModel.user(account.uid) }
    LaunchedEffect(state.saved) {
        if (state.saved != savedVersion) { compose = false; delete = false; savedVersion = state.saved }
    }
    val threads = state.reviews.associate { review ->
        review.id to key(review.id) {
            val model: DiscussionViewModel = viewModel(key = "inline/${viewModel.raceId}/${review.id}",
                factory = communityFactory { DiscussionViewModel(viewModel.raceId, review.id) })
            rememberDiscussionThread(model, accountViewModel, visibleKeys,
                active = review.id in visibleRoots && review.id !in collapsed, sort = sort, initialReview = review)
        }
    }
    fun edit() { viewModel.clearError(); compose = true }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Community", onBack, onShare = onShare, shareLabel = "Share Community")
        when (val result = state.race) {
            CommunityLoad.Loading -> CommunityLoading()
            is CommunityLoad.Failed -> CommunityError(result.message) { viewModel.start(account.uid) }
            is CommunityLoad.Ready -> {
                val race = result.value
                if (race == null || !race.completed) RDState("Grand Prix unavailable", "This race has no community page available.")
                else {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                            item("race-header", contentType = "race-header") { CommunityRaceHeader(race, onRaceDetails); CacheNotice(result.fromCache) }
                            item("own-rating", contentType = "own-rating") {
                                when (val ownResult = state.own) {
                                    CommunityLoad.Loading -> CommunityLoading()
                                    is CommunityLoad.Failed -> CommunityError(ownResult.message) { viewModel.user(account.uid) }
                                    is CommunityLoad.Ready -> {
                                        val own = ownResult.value?.takeUnless { it.deleted }
                                        if (own == null) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) { RDLabel("Your rating"); Caption("Not rated yet", Modifier.padding(top = 2.dp)) }
                                            TextButton(onClick = { edit() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Rate this race") }
                                        }
                                        else CompactOwnRating(own, state.busy, ::edit, { viewModel.clearError(); delete = true })
                                        CacheNotice(ownResult.fromCache)
                                    }
                                }
                            }
                            item("discussion-header", contentType = "discussion-header") {
                                HorizontalDivider(color = RD.hair, modifier = Modifier.padding(top = 12.dp))
                                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        RDLabel("Discussion", Modifier.semantics { heading() })
                                        Caption(communityCount(race.commentCount, "comment"), Modifier.padding(top = 2.dp), maxLines = 2)
                                    }
                                    IconButton(onClick = rememberHapticClick {
                                        threads.values.forEach { it.model.refreshComments() }; viewModel.refresh()
                                    }, enabled = !state.reviewsLoading, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Outlined.Refresh, "Refresh conversation", Modifier.size(18.dp), tint = RD.secondary)
                                    }
                                }
                                // Reviews page newest-first from the server and cannot be re-sorted; only each review's replies can.
                                Caption("Reviews · newest first", Modifier.padding(top = 2.dp), maxLines = 2)
                                FlowRow(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                                    Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) { Caption("Replies sorted by", maxLines = 2) }
                                    CommentSortControl(sort) { sort = it }
                                }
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
                                        initial.id in collapsed, state.busy, { thread.reply("") }, ::edit,
                                        { viewModel.clearError(); delete = true },
                                        { collapsed = (collapsed + initial.id).distinct() }, { collapsed = collapsed - initial.id })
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
                    HorizontalDivider(color = RD.hair)
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        OutlinedButton(onClick = rememberHapticClick { edit() },
                            enabled = !state.busy && (state.own as? CommunityLoad.Ready)?.value?.hidden != true,
                            shape = RD.Shape, border = BorderStroke(1.dp, RD.hair),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RD.ink),
                            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(min = 48.dp)) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Text("Join the conversation")
                        }
                    }
                    if (compose) ParticipationGate(accountViewModel, onDismiss = { compose = false }) {
                        if (state.ownUid == account.uid && state.own is CommunityLoad.Ready)
                            ReviewComposer((state.own as CommunityLoad.Ready).value?.takeUnless { it.deleted }, state.busy, state.error, viewModel::save) { compose = false }
                        else CommunityLoading()
                    }
                    if (delete) CommunityDeleteDialog("Delete your rating and review?", state.busy, state.error, viewModel::delete) { delete = false }
                }
            }
        }
    }
}

@Composable
internal fun CommunityRaceHeader(race: CommunityRace, onRaceDetails: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        RDLabel("${race.season} · ROUND ${race.round}")
        RDDisplay(race.name, size = 32)
        Caption(race.race.circuit.location.ifBlank { race.circuit }, maxLines = 2)
        if (onRaceDetails != null) TextButton(onClick = rememberHapticClick(onClick = onRaceDetails), contentPadding = PaddingValues(horizontal = 4.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text("Race details") }
        if (race.ratingCount > 0) { RDLabel("Community rating"); RatingStars(race.average) } else Text("No ratings yet", color = RD.ink)
        Caption("${communityCount(race.ratingCount, "rating")} · ${communityCount(race.reviewCount, "written review")} · ${communityCount(race.commentCount, "comment")}", maxLines = Int.MAX_VALUE)
    }
}

/** The review feed is empty: say whether nobody has rated, or people rated without writing, and offer the explicit next step. */
@Composable
internal fun DiscussionEmptyState(kind: DiscussionEmpty, ratingCount: Long, onAction: () -> Unit) {
    val (title, detail, action) = when (kind) {
        DiscussionEmpty.NO_RATINGS -> Triple("Nobody has rated this race yet", "Be the first to rate it and start the conversation.", "Rate this race")
        DiscussionEmpty.NO_WRITTEN_REVIEWS -> Triple("${communityCount(ratingCount, "rating")} so far, no written reviews", "Share what made this race worth watching.", "Write the first review")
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
                TextButton(onClick = rememberHapticClick(onClick = onEdit), enabled = !busy && !own.hidden, modifier = Modifier.heightIn(min = 48.dp)) { Text("Edit") }
                TextButton(onClick = rememberHapticClick(onClick = onDelete), enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete") }
            }
        }
        if (own.hidden) Caption("This contribution was removed by moderation.", maxLines = 3)
        else if (own.text.isNotBlank()) Text(own.text, color = RD.secondary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
    }
}

@Composable
internal fun CommunityReviewCard(review: CommunityReview, blocked: Boolean = false, actions: @Composable () -> Unit = {}, onDiscussion: (() -> Unit)? = null) {
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RDLabel(if (blocked) "Blocked user" else if (review.deleted || review.hidden) "Community contribution" else "@${review.username}", Modifier.weight(1f))
                if (!review.deleted && !review.hidden) actions()
            }
            Caption(communityDate(review.createdMillis) + if (review.updatedMillis > review.createdMillis) " · edited" else "", maxLines = 2)
            if (!blocked && !review.hidden && !review.deleted && review.halfSteps > 0) RatingStars(review.halfSteps / 2.0)
            Text(when { blocked -> "Content from a blocked user is hidden."; review.hidden -> "Review removed by moderation"; review.deleted || review.text.isBlank() -> "Review deleted"; else -> review.text }, color = if (blocked || review.hidden || review.deleted || review.text.isBlank()) RD.secondary else RD.ink)
            if (onDiscussion != null) TextButton(onClick = onDiscussion) { Text("Discussion · ${review.commentCount} comments") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReviewComposer(existing: CommunityReview?, busy: Boolean, error: String?, onSave: (Int, String) -> Unit, onDismiss: () -> Unit) {
    var halfSteps by rememberSaveable { mutableIntStateOf(existing?.halfSteps ?: 0) }
    var text by rememberSaveable { mutableStateOf(existing?.text.orEmpty()) }
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RDDisplay(if (existing == null) "Rate this race" else "Your race rating", size = 28)
            RatingStars(halfSteps / 2.0, onSelect = { value -> halfSteps = value }, enabled = !busy)
            CommunityField(text, { if (it.length <= COMMUNITY_TEXT_LIMIT) text = it }, "Review (optional)", enabled = !busy, multiline = true)
            Caption("${text.length} / $COMMUNITY_TEXT_LIMIT characters")
            CommunityError(error)
            AccountAction(if (busy) "Saving…" else "Save rating", busy || halfSteps == 0) { onSave(halfSteps, text) }
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        }
    }
}
