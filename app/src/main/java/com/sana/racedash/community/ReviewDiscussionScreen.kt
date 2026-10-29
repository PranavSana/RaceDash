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
    var voteRequest by remember { mutableStateOf<Pair<CommunityComment, CommentVote>?>(null) }
    val listState = rememberLazyListState()
    val visibleIds by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.mapNotNull { item ->
        (item.key as? String)?.takeIf { it.startsWith("comment/") }?.removePrefix("comment/")
    }.toSet() } }
    LaunchedEffect(account.uid, visibleIds, voteRequest?.first?.id) {
        viewModel.observeViewer(account.uid, visibleIds + listOfNotNull(voteRequest?.first?.id))
    }
    val watchedIds = visibleIds + listOfNotNull(voteRequest?.first?.id)
    var savedVersion by remember { mutableIntStateOf(state.saved) }
    CommunityLifecycle({ viewModel.start(); viewModel.observeViewer(account.uid, watchedIds) }, viewModel::stop)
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
                                }
                                if (review.text.isNotBlank() || review.commentCount > 0) item {
                                    if (review.authorUid !in account.blocked && !review.hidden)
                                        PillButton("Add a comment", { reply("") }, Modifier.fillMaxWidth(), primary = false)
                                }
                                if (state.error != null && composerId == null && deleteId == null) item { CommunityError(state.error) }
                                if (review.commentCount > 0 || state.branches[""]?.comments?.isNotEmpty() == true) item {
                                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${review.commentCount} comments", color = RD.secondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                        CommentSortControl(state.sort, viewModel::sort)
                                    }
                                }
                                items(rows, key = { it.key }) { row ->
                                    when (row) {
                                        is DiscussionRow.Branch -> {
                                            val branch = state.branches[row.parent]
                                            ThreadRail(row.depth) { Column {
                                                if (branch?.loading == true) CommunityLoading()
                                                if (branch?.error != null) CommunityError(branch.error) { viewModel.expand(row.parent) }
                                                CacheNotice(branch?.fromCache == true)
                                                if (branch?.more == true) TextButton(onClick = { viewModel.more(row.parent) }, enabled = !branch.loading,
                                                    colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) { Text("Load more comments", style = MaterialTheme.typography.bodySmall) }
                                            } }
                                        }
                                        is DiscussionRow.Comment -> {
                                            val comment = row.comment
                                            val collapsed = comment.id in state.collapsed
                                            val blocked = comment.authorUid in account.blocked
                                            val own = account.uid == comment.authorUid
                                            val readable = !blocked && !comment.hidden && !comment.deleted
                                            val canInteract = !review.hidden && review.authorUid !in account.blocked
                                            val toggle = { if (comment.id in state.branches && !collapsed) viewModel.collapse(comment.id) else viewModel.expand(comment.id) }
                                            val edit = {
                                                viewModel.clearError(); parentId = comment.parentId; initialText = comment.text
                                                editing = true; composerId = comment.id
                                            }
                                            val delete = { viewModel.clearError(); deleteId = comment.id }
                                            val collapse: (() -> Unit)? = if (comment.childCount > 0 || readable) ({ viewModel.collapse(comment.id) }) else null
                                            CommunityCommentRow(comment, row.depth, blocked, collapsed,
                                                comment.id in state.branches && !collapsed, state.votingState(comment).let { vote ->
                                                    vote.copy(busy = vote.busy || (account.uid != null && comment.id !in state.viewerVotes))
                                                }, canInteract,
                                                { reply(comment.id) }, { desired -> voteRequest = comment to desired }, toggle) {
                                                if (own || comment.authorUid.isBlank()) {
                                                    if (readable || own || collapse != null) CommentOptionsMenu(comment, readable, own, state.busy, edit, delete, collapse)
                                                } else CommunitySafetyMenu(accountViewModel,
                                                    CommunityTarget(viewModel.raceId, review.id, comment.authorUid, comment.id),
                                                    extraItems = { close -> CommentMenuItems(comment, readable, false, state.busy, edit, delete, collapse, close) },
                                                    contentDescription = "Comment options")
                                            }
                                        }
                                    }
                                }
                                if (review.commentCount == 0L && state.branches[""]?.loading == false && state.branches[""]?.comments.isNullOrEmpty()) item { Caption("No comments yet. Start the conversation.", maxLines = 2) }
                            }
                        }
                    }
                }
            }
        }
    }
    voteRequest?.let { (comment, desired) ->
        ParticipationGate(accountViewModel, onDismiss = { voteRequest = null }) {
            LaunchedEffect(comment.id, desired, account.uid, comment.id in state.viewerVotes) {
                if (comment.id in state.viewerVotes) {
                    viewModel.vote(comment, desired)
                    voteRequest = null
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
