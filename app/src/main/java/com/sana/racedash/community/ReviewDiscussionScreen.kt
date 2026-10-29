package com.sana.racedash.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*
import java.util.ArrayDeque

internal sealed interface DiscussionRow {
    val key: String
    val depth: Int
    val visualDepth get() = depth.coerceAtMost(3)
    data class Comment(val comment: CommunityComment, override val depth: Int) : DiscussionRow { override val key = "comment/${comment.id}" }
    data class Branch(val parent: String, override val depth: Int, val visitChildren: Boolean = true) : DiscussionRow { override val key = "branch/$parent" }
}

/** Iterative traversal keeps arbitrary storage depth off the UI call stack. */
internal fun discussionRows(state: DiscussionState): List<DiscussionRow> {
    val rows = mutableListOf<DiscussionRow>()
    val pending = ArrayDeque<DiscussionRow>()
    val visited = mutableSetOf<String>()
    pending.add(DiscussionRow.Branch("", 0))
    while (pending.isNotEmpty()) {
        val row = pending.removeLast()
        when (row) {
            is DiscussionRow.Branch -> {
                val branch = state.branches[row.parent]
                if (row.visitChildren) {
                    pending.add(row.copy(visitChildren = false))
                    if (row.parent !in state.collapsed) branch?.comments.orEmpty().asReversed().forEach {
                        pending.add(DiscussionRow.Comment(it, row.depth))
                    }
                } else rows.add(row)
            }
            is DiscussionRow.Comment -> {
                if (!visited.add(row.comment.id)) continue
                rows.add(row)
                if (row.comment.id !in state.collapsed && state.branches.containsKey(row.comment.id))
                    pending.add(DiscussionRow.Branch(row.comment.id, row.depth + 1))
            }
        }
    }
    // A branch's pagination affordance belongs after its loaded children.
    return rows
}

@Composable
fun ReviewDiscussionScreen(viewModel: DiscussionViewModel, accountViewModel: AccountViewModel, onBack: () -> Unit) {
    val listState = rememberLazyListState()
    val visibleKeys by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.toSet() } }
    val thread = rememberDiscussionThread(viewModel, accountViewModel, visibleKeys)
    val state = thread.state
    val account = thread.account
    val race = (state.race as? CommunityLoad.Ready)?.value
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Discussion", onBack)
        when {
            state.race is CommunityLoad.Loading -> CommunityLoading()
            state.race is CommunityLoad.Failed -> CommunityError((state.race as CommunityLoad.Failed).message, viewModel::start)
            race == null || !race.completed -> RDState("Discussion unavailable", "This Grand Prix has no community page available.")
            account.uid != null && account.safetyLoading -> CommunityLoading()
            account.uid != null && account.safetyError != null -> CommunityError(account.safetyError)
            else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), state = listState, contentPadding = PaddingValues(16.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RDLabel("${race.season} · ${race.name}", Modifier.weight(1f))
                            TextButton(onClick = viewModel::start, enabled = !state.busy) { Text("Refresh") }
                        }
                        RDDisplay("Discussion", Modifier.padding(vertical = 12.dp), size = 32)
                    }
                    when (val result = state.review) {
                        CommunityLoad.Loading -> item { CommunityLoading() }
                        is CommunityLoad.Failed -> item { CommunityError(result.message, viewModel::start) }
                        is CommunityLoad.Ready -> {
                            val review = result.value
                            if (review == null) item { RDState("Review unavailable", "This discussion could not be found.") }
                            else {
                                item {
                                    CommunityReviewCard(review, blocked = review.authorUid in account.blocked,
                                        actions = { CommunitySafetyMenu(accountViewModel, CommunityTarget(viewModel.raceId, review.id, review.authorUid)) })
                                    CacheNotice(result.fromCache)
                                    if (review.authorUid !in account.blocked && !review.hidden)
                                        PillButton("Add a comment", { thread.reply("") }, Modifier.fillMaxWidth(), primary = false)
                                    if (review.commentCount > 0 || state.branches[""]?.comments?.isNotEmpty() == true)
                                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Caption("${review.commentCount} comments", Modifier.weight(1f))
                                            CommentSortControl(state.sort, viewModel::sort)
                                        }
                                }
                                discussionThreadItems(thread, accountViewModel)
                                if (review.commentCount == 0L && state.branches[""]?.loading == false && state.branches[""]?.comments.isNullOrEmpty())
                                    item { Caption("No comments yet. Start the conversation.", maxLines = 2) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommentComposer(id: String, initial: String, editing: Boolean, busy: Boolean, error: String?, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable(id) { mutableStateOf(initial) }
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RDDisplay(if (editing) "Edit comment" else "Join the discussion", size = 28)
            CommunityField(text, { if (it.length <= COMMUNITY_TEXT_LIMIT) text = it }, "Comment", enabled = !busy, multiline = true)
            Caption("${text.length} / $COMMUNITY_TEXT_LIMIT characters")
            CommunityError(error)
            AccountAction(if (busy) "Saving…" else if (editing) "Save comment" else "Post comment", busy || text.isBlank()) { onSave(text) }
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        }
    }
}
