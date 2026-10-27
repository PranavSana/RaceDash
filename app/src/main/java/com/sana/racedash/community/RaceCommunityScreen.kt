package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*

@Composable
fun RaceCommunityScreen(viewModel: RaceCommunityViewModel, accountViewModel: AccountViewModel, onDiscussion: (String) -> Unit, onBack: () -> Unit, onRaceDetails: (() -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val account by accountViewModel.state.collectAsStateWithLifecycle()
    var compose by rememberSaveable { mutableStateOf(false) }
    var delete by rememberSaveable { mutableStateOf(false) }
    var savedVersion by remember { mutableIntStateOf(state.saved) }
    CommunityLifecycle({ viewModel.start(account.uid) }, viewModel::stop)
    LaunchedEffect(account.uid) { viewModel.user(account.uid) }
    LaunchedEffect(state.saved) {
        if (state.saved != savedVersion) { compose = false; delete = false; savedVersion = state.saved }
    }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Community", onBack)
        when (val result = state.race) {
            CommunityLoad.Loading -> CommunityLoading()
            is CommunityLoad.Failed -> CommunityError(result.message) { viewModel.start(account.uid) }
            is CommunityLoad.Ready -> {
                val race = result.value
                if (race == null || !race.completed) RDState("Grand Prix unavailable", "This race has no community page available.")
                else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            RDLabel("${race.season} · ROUND ${race.round}")
                            RDDisplay(race.name, Modifier.padding(vertical = 12.dp), size = 32)
                            Caption(race.circuit, maxLines = 2)
                            if (onRaceDetails != null) TextButton(onClick = onRaceDetails) { Text("Race details") }
                            CacheNotice(result.fromCache)
                            RDCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    RDLabel("Community rating")
                                    if (race.ratingCount > 0) RatingStars(race.average) else Text("Be the first to rate", color = RD.ink)
                                    Caption("${race.ratingCount} ratings · ${race.reviewCount} written reviews", maxLines = 2)
                                }
                            }
                        }
                        item {
                            when (val ownResult = state.own) {
                                CommunityLoad.Loading -> CommunityLoading()
                                is CommunityLoad.Failed -> CommunityError(ownResult.message) { viewModel.user(account.uid) }
                                is CommunityLoad.Ready -> {
                                    val own = ownResult.value?.takeUnless { it.deleted }
                                    RDCard(Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (own != null) {
                                                if (own.hidden) Caption("This contribution was removed by moderation.", maxLines = 3)
                                                RDLabel("Your rating")
                                                if (!own.hidden) {
                                                    RatingStars(own.halfSteps / 2.0)
                                                    if (own.text.isNotBlank()) Text(own.text, color = RD.ink)
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    TextButton(onClick = { viewModel.clearError(); compose = true }, enabled = !state.busy && !own.hidden) { Text("Edit") }
                                                    TextButton(onClick = { viewModel.clearError(); delete = true }, enabled = !state.busy) { Text("Delete") }
                                                }
                                                CacheNotice(ownResult.fromCache)
                                            } else PillButton("Rate this race", { viewModel.clearError(); compose = true }, Modifier.fillMaxWidth(), accent = true)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                RDLabel("Reviews & discussions", Modifier.weight(1f))
                                TextButton(onClick = viewModel::refresh, enabled = !state.reviewsLoading) { Text("Refresh") }
                            }
                        }
                        if (state.error != null && !compose && !delete) item { CommunityError(state.error, viewModel::refresh) }
                        if (state.reviewsLoading && state.reviews.isEmpty()) item { CommunityLoading() }
                        if (!state.reviewsLoading && state.reviews.isEmpty() && state.error == null) item {
                            Caption("No written reviews yet. A rating can be posted without a review.", maxLines = 3)
                        }
                        if (account.uid != null && (account.safetyLoading || account.safetyError != null)) item {
                            if (account.safetyLoading) CommunityLoading() else CommunityError(account.safetyError)
                        } else items(state.reviews, key = { it.id }) { review ->
                            CommunityReviewCard(review, blocked = review.authorUid in account.blocked,
                                actions = { CommunitySafetyMenu(accountViewModel, CommunityTarget(viewModel.raceId, review.id, review.authorUid)) },
                                onDiscussion = { onDiscussion(review.id) })
                        }
                        if (state.more) item { AccountAction(if (state.reviewsLoading) "Loading…" else "Load more reviews", state.reviewsLoading, viewModel::more) }
                    }
                }
                if (race != null && race.completed && compose) {
                    ParticipationGate(accountViewModel, onDismiss = { compose = false }) {
                        if (state.ownUid == account.uid && state.own is CommunityLoad.Ready)
                            ReviewComposer((state.own as CommunityLoad.Ready).value?.takeUnless { it.deleted }, state.busy, state.error, viewModel::save) { compose = false }
                        else CommunityLoading()
                    }
                }
                if (race != null && race.completed && delete) CommunityDeleteDialog("Delete your rating and review?", state.busy, state.error, viewModel::delete) { delete = false }
            }
        }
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
            if (halfSteps == 0) Caption("Choose your star rating to continue.", maxLines = 2)
            CommunityField(text, { if (it.length <= COMMUNITY_TEXT_LIMIT) text = it }, "Review (optional)", enabled = !busy, multiline = true)
            Caption("${text.length} / $COMMUNITY_TEXT_LIMIT characters")
            CommunityError(error)
            AccountAction(if (busy) "Saving…" else "Save rating", busy || halfSteps == 0) { onSave(halfSteps, text) }
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        }
    }
}
