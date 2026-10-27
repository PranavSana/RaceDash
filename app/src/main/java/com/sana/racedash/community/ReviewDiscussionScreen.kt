package com.sana.racedash.community

import androidx.compose.foundation.background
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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*
import java.util.ArrayDeque
import java.util.UUID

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
    val state by viewModel.state.collectAsStateWithLifecycle()
    val account by accountViewModel.state.collectAsStateWithLifecycle()
    var composerId by rememberSaveable { mutableStateOf<String?>(null) }
    var parentId by rememberSaveable { mutableStateOf("") }
    var initialText by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var savedVersion by remember { mutableIntStateOf(state.saved) }
    CommunityLifecycle(viewModel::start, viewModel::stop)
    LaunchedEffect(state.saved) {
        if (state.saved != savedVersion) { composerId = null; deleteId = null; savedVersion = state.saved }
    }
    val rows = remember(state.branches, state.collapsed) { discussionRows(state) }
    fun reply(parent: String) {
        viewModel.clearError()
        parentId = parent; initialText = ""; editing = false; composerId = UUID.randomUUID().toString()
        viewModel.expand(parent)
    }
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
                LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                }
                                if (review.text.isNotBlank() || review.commentCount > 0) item {
                                    if (review.authorUid !in account.blocked && !review.hidden)
                                        PillButton("Add a comment", { reply("") }, Modifier.fillMaxWidth(), primary = false)
                                }
                                if (state.error != null && composerId == null && deleteId == null) item { CommunityError(state.error) }
                                items(rows, key = { it.key }) { row ->
                                    when (row) {
                                        is DiscussionRow.Branch -> {
                                            val branch = state.branches[row.parent]
                                            Column(Modifier.padding(start = (row.visualDepth * 12).dp)) {
                                                if (branch?.loading == true) CommunityLoading()
                                                if (branch?.error != null) CommunityError(branch.error) { viewModel.expand(row.parent) }
                                                CacheNotice(branch?.fromCache == true)
                                                if (branch?.more == true) TextButton(onClick = { viewModel.more(row.parent) }, enabled = !branch.loading) { Text("Load more comments") }
                                            }
                                        }
                                        is DiscussionRow.Comment -> {
                                            val comment = row.comment
                                            val collapsed = comment.id in state.collapsed
                                            val blocked = comment.authorUid in account.blocked
                                            Row(Modifier.fillMaxWidth().padding(start = (row.visualDepth * 12).dp)) {
                                                if (row.depth > 0) Box(Modifier.width(2.dp).height(48.dp).background(RD.hair))
                                                Column(Modifier.weight(1f).padding(start = if (row.depth > 0) 8.dp else 0.dp)) {
                                                    RDCard(Modifier.fillMaxWidth()) {
                                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                                RDLabel(if (blocked) "Blocked user" else if (comment.deleted || comment.hidden) "Community comment" else "@${comment.username}", Modifier.weight(1f))
                                                                if (!comment.deleted && !comment.hidden) CommunitySafetyMenu(accountViewModel, CommunityTarget(viewModel.raceId, review.id, comment.authorUid, comment.id))
                                                            }
                                                            Caption(communityDate(comment.createdMillis) + if (comment.updatedMillis > comment.createdMillis && !comment.deleted) " · edited" else "", maxLines = 2)
                                                            if (row.depth > 3) Caption("Reply in this thread · level ${row.depth + 1}", maxLines = 2)
                                                            if (!collapsed) Text(when { blocked -> "Content from a blocked user is hidden."; comment.hidden -> "Comment removed by moderation"; comment.deleted -> "Comment deleted"; else -> comment.text }, color = if (blocked || comment.hidden || comment.deleted) RD.secondary else RD.ink)
                                                            // Actions wrap into two rows rather than squeezing deeply nested text.
                                                            if (!collapsed && !blocked && !comment.hidden && !review.hidden && review.authorUid !in account.blocked) TextButton(onClick = { reply(comment.id) }) { Text("Reply") }
                                                            if (!collapsed && account.uid == comment.authorUid && !comment.deleted) Row {
                                                                TextButton(onClick = {
                                                                    viewModel.clearError(); parentId = comment.parentId; initialText = comment.text
                                                                    editing = true; composerId = comment.id
                                                                }, enabled = !state.busy && !comment.hidden) { Text("Edit") }
                                                                TextButton(onClick = { viewModel.clearError(); deleteId = comment.id }, enabled = !state.busy) { Text("Delete") }
                                                            }
                                                            if (comment.childCount > 0) {
                                                                val expanded = comment.id in state.branches && comment.id !in state.collapsed
                                                                TextButton(onClick = {
                                                                    if (expanded) viewModel.collapse(comment.id) else viewModel.expand(comment.id)
                                                                }, modifier = Modifier.semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }) {
                                                                    Text(if (collapsed) "Expand comment · ${comment.childCount} replies" else if (expanded) "Collapse thread" else "View ${comment.childCount} replies")
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (review.commentCount == 0L) item { Caption("No comments yet. Start the conversation.", maxLines = 2) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (race?.completed == true && composerId != null) {
        ParticipationGate(accountViewModel, onDismiss = { composerId = null }) {
            CommentComposer(composerId.orEmpty(), initialText, editing, state.busy, state.error,
                onSave = { viewModel.save(composerId.orEmpty(), parentId, it, editing) }, onDismiss = { composerId = null })
        }
    }
    if (deleteId != null) CommunityDeleteDialog("Delete this comment?", state.busy, state.error, { viewModel.delete(deleteId.orEmpty()) }) { deleteId = null }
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
