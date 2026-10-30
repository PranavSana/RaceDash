package com.sana.racedash.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*
import java.util.UUID

internal fun threadKey(reviewId: String, key: String) = "thread/$reviewId/$key"
internal fun visibleThreadIds(keys: Set<String>) = keys.filter { it.startsWith("thread/") }
    .map { it.removePrefix("thread/").substringBefore('/') }.toSet()

internal data class DiscussionThreadUi(
    val model: DiscussionViewModel, val state: DiscussionState, val account: AccountState,
    val review: CommunityReview?, val rows: List<DiscussionRow>,
    val reply: (String) -> Unit, val edit: (CommunityComment) -> Unit,
    val delete: (CommunityComment) -> Unit, val vote: (CommunityComment, CommentVote) -> Unit,
)

/** One controller/composer/safety path for inline race threads and the compatibility route. */
@Composable
internal fun rememberDiscussionThread(
    model: DiscussionViewModel, accountViewModel: AccountViewModel, visibleKeys: Set<String>,
    active: Boolean = true, sort: CommentSort? = null, initialReview: CommunityReview? = null,
): DiscussionThreadUi {
    val state by model.state.collectAsStateWithLifecycle()
    val account by accountViewModel.state.collectAsStateWithLifecycle()
    var composerId by rememberSaveable { mutableStateOf<String?>(null) }
    var parentId by rememberSaveable { mutableStateOf("") }
    var initialText by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var voteRequest by remember { mutableStateOf<Pair<CommunityComment, CommentVote>?>(null) }
    var started by remember { mutableStateOf(false) }
    var savedVersion by remember { mutableIntStateOf(state.saved) }
    val prefix = threadKey(model.reviewId, "comment/")
    val visibleIds = visibleKeys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.toSet()
    val watchedIds = visibleIds + listOfNotNull(voteRequest?.first?.id)
    val overlay = composerId != null || deleteId != null || voteRequest != null
    CommunityLifecycle({ started = true }, { started = false; model.stop() })
    LaunchedEffect(started, active, overlay, sort, account.uid, watchedIds) {
        if (sort != null) model.sort(sort)
        model.observeViewer(account.uid, watchedIds)
        if (started && (active || overlay)) model.resume() else model.stop()
    }
    LaunchedEffect(state.saved) {
        if (state.saved != savedVersion) { composerId = null; deleteId = null; savedVersion = state.saved }
    }
    fun reply(parent: String) {
        model.clearError(); parentId = parent; initialText = ""; editing = false
        composerId = UUID.randomUUID().toString(); model.expand(parent)
    }
    val review = when (val result = state.review) {
        is CommunityLoad.Ready -> result.value ?: initialReview?.copy(authorUid = "", username = "", text = "", halfSteps = 0, deleted = true)
        else -> initialReview
    }
    if (voteRequest != null) {
        val (comment, desired) = voteRequest!!
        ParticipationGate(accountViewModel, onDismiss = { voteRequest = null }) {
            LaunchedEffect(comment.id, desired, account.uid, comment.id in state.viewerVotes) {
                if (comment.id in state.viewerVotes) { model.vote(comment, desired); voteRequest = null }
            }
        }
    }
    if (composerId != null) ParticipationGate(accountViewModel, onDismiss = { composerId = null }) {
        CommentComposer(composerId.orEmpty(), initialText, editing, state.busy, state.error,
            onSave = { model.save(composerId.orEmpty(), parentId, it, editing) }, onDismiss = { composerId = null })
    }
    if (deleteId != null) CommunityDeleteDialog("Delete this comment?", state.busy, state.error,
        { model.delete(deleteId.orEmpty()) }) { deleteId = null }
    return DiscussionThreadUi(model, state, account, review,
        remember(state.branches, state.collapsed) { discussionRows(state) }, ::reply,
        { comment -> model.clearError(); parentId = comment.parentId; initialText = comment.text; editing = true; composerId = comment.id },
        { comment -> model.clearError(); deleteId = comment.id },
        { comment, desired -> voteRequest = comment to desired })
}

internal fun LazyListScope.discussionThreadItems(ui: DiscussionThreadUi, accountViewModel: AccountViewModel, depthOffset: Int = 0) {
    val model = ui.model
    val state = ui.state
    val account = ui.account
    val review = ui.review
    if (state.error != null) item(threadKey(model.reviewId, "error"), contentType = "thread-error") { CommunityError(state.error, model::start) }
    items(ui.rows, key = { threadKey(model.reviewId, it.key) }, contentType = {
        if (it is DiscussionRow.Comment) "comment" else "branch"
    }) { row ->
        when (row) {
            is DiscussionRow.Branch -> {
                val branch = state.branches[row.parent]
                ThreadRail(row.depth + depthOffset) { Column {
                    if (branch?.loading == true) CommunityLoading()
                    if (branch?.error != null) CommunityError(branch.error) { model.expand(row.parent) }
                    CacheNotice(branch?.fromCache == true)
                    if (branch?.more == true) TextButton(onClick = { model.more(row.parent) }, enabled = !branch.loading, modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) {
                        Text("Load more comments", style = MaterialTheme.typography.bodySmall)
                    }
                } }
            }
            is DiscussionRow.Comment -> {
                val comment = row.comment
                val collapsed = comment.id in state.collapsed
                val blocked = comment.authorUid in account.blocked
                val own = account.uid == comment.authorUid
                val readable = !blocked && !comment.hidden && !comment.deleted
                val canInteract = review != null && !review.hidden && review.authorUid !in account.blocked
                val toggle = { if (comment.id in state.branches && !collapsed) model.collapse(comment.id) else model.expand(comment.id) }
                val collapse: (() -> Unit)? = if (comment.childCount > 0 || readable) ({ model.collapse(comment.id) }) else null
                CommunityCommentRow(comment, row.depth + depthOffset, blocked, collapsed,
                    comment.id in state.branches && !collapsed, state.votingState(comment).let { vote ->
                        vote.copy(busy = vote.busy || (account.uid != null && comment.id !in state.viewerVotes))
                    }, canInteract, { ui.reply(comment.id) }, { ui.vote(comment, it) }, toggle,
                    tags = if (readable) authorTags(comment.authorUid, account.uid, review?.authorUid) else emptyList()) {
                    if (own || comment.authorUid.isBlank()) {
                        if (readable || own || collapse != null) CommentOptionsMenu(comment, readable, own, state.busy,
                            { ui.edit(comment) }, { ui.delete(comment) }, collapse)
                    } else CommunitySafetyMenu(accountViewModel,
                        CommunityTarget(model.raceId, model.reviewId, comment.authorUid, comment.id),
                        extraItems = { close -> CommentMenuItems(comment, readable, false, state.busy,
                            { ui.edit(comment) }, { ui.delete(comment) }, collapse, close) }, contentDescription = "Comment options")
                }
            }
        }
    }
}

@Composable
internal fun CommunityReviewThreadRoot(
    raceId: String, review: CommunityReview, accountViewModel: AccountViewModel, account: AccountState,
    collapsed: Boolean, busy: Boolean, onReply: () -> Unit, onEdit: () -> Unit,
    onDelete: () -> Unit, onCollapse: () -> Unit, onExpand: () -> Unit,
) {
    val comment = CommunityComment(review.id, review.authorUid, review.username, "", review.text,
        review.createdMillis, review.updatedMillis, review.deleted, review.commentCount, review.hidden)
    val blocked = review.authorUid in account.blocked
    val own = account.uid == review.authorUid
    val readable = !blocked && !review.hidden && !review.deleted
    CommunityReviewRoot(review, blocked, collapsed, authorTags(review.authorUid, account.uid, null), onReply, onCollapse, onExpand) {
        if (own || review.authorUid.isBlank()) CommentOptionsMenu(comment, readable, own, busy, onEdit, onDelete, onCollapse, "Review options")
        else CommunitySafetyMenu(accountViewModel, CommunityTarget(raceId, review.id, review.authorUid),
            extraItems = { close -> CommentMenuItems(comment, readable, false, busy, onEdit, onDelete, onCollapse, close) },
            contentDescription = "Review options")
    }
}

/**
 * A review root reads as the start of the discussion: hairline above, author and date, rating, the text, then reply actions.
 * Replies below it are indented with thread rails, so a root never needs a card around it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommunityReviewRoot(
    review: CommunityReview, blocked: Boolean, collapsed: Boolean, tags: List<String>,
    onReply: () -> Unit, onCollapse: () -> Unit, onExpand: () -> Unit, options: @Composable () -> Unit,
) {
    val hidden = blocked || review.deleted || review.hidden
    val name = when { blocked -> "Blocked user"; hidden -> "Community review"; else -> "@${review.username}" }
    val replies = review.commentCount
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).semantics { isTraversalGroup = true }) {
        HorizontalDivider(color = RD.hair)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(authorLine(name, if (hidden) emptyList() else tags), color = if (hidden) RD.secondary else RD.ink,
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2)
                if (!hidden) Caption(communityDate(review.createdMillis) + if (review.updatedMillis > review.createdMillis) " · edited" else "", maxLines = 2)
            }
            options()
        }
        if (collapsed) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onExpand)
                .semantics { stateDescription = "Collapsed" }, Alignment.CenterStart) {
                Text("Expand review · ${replyCountLabel(replies)}", color = RD.secondary, style = MaterialTheme.typography.bodySmall)
            }
        } else {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!hidden && review.halfSteps > 0) RatingStars(review.halfSteps / 2.0)
                Text(when { blocked -> "Content from a blocked user is hidden."; review.hidden -> "Review removed by moderation"
                    review.deleted || review.text.isBlank() -> "Review deleted"; else -> review.text },
                    color = if (hidden || review.text.isBlank()) RD.secondary else RD.ink, style = MaterialTheme.typography.bodyLarge)
                if (blocked) Caption("Open the options menu to unblock this user.", maxLines = 2)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!blocked && !review.hidden) TextButton(onClick = rememberHapticClick(onClick = onReply),
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Reply to $name" },
                        contentPadding = PaddingValues(horizontal = 4.dp), colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) {
                        Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (replies == 0L) "Start the discussion" else "Reply", style = MaterialTheme.typography.bodySmall)
                    }
                    if (replies > 0) TextButton(onClick = rememberHapticClick(onClick = onCollapse),
                        modifier = Modifier.heightIn(min = 48.dp).semantics { stateDescription = "Expanded" },
                        contentPadding = PaddingValues(horizontal = 4.dp), colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) {
                        Text("Hide replies", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterEnd) {
                    Caption(if (replies == 0L) "No replies yet" else replyCountLabel(replies))
                }
            }
        }
    }
}
