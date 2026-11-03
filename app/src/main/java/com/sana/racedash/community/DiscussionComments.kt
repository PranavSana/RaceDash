package com.sana.racedash.community

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.components.*

internal fun commentAge(createdMillis: Long, nowMillis: Long): String {
    val minutes = ((nowMillis - createdMillis).coerceAtLeast(0) / 60_000)
    return when {
        createdMillis <= 0 || minutes == 0L -> "now"
        minutes < 60 -> "${minutes}m"
        minutes < 1_440 -> "${minutes / 60}h"
        minutes < 525_600 -> "${minutes / 1_440}d"
        else -> "${minutes / 525_600}y"
    }
}

@Composable
internal fun CommentSortControl(sort: CommentSort, onSelect: (CommentSort) -> Unit) {
    CommunityChoice("${sort.label} replies", CommentSort.entries.map { it.label }, sort.ordinal, "Sort comments") {
        onSelect(CommentSort.entries[it])
    }
}

@Composable
internal fun CommunityBranchControl(count: Long, expanded: Boolean, onToggle: () -> Unit) {
    val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "branch")
    TextButton(onClick = rememberHapticClick(onClick = onToggle),
        modifier = Modifier.heightIn(min = 48.dp).semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        contentPadding = PaddingValues(horizontal = 4.dp), colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) {
        Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp).rotate(angle))
        Spacer(Modifier.width(4.dp))
        Text(branchLabel(count, expanded), style = MaterialTheme.typography.labelLarge)
    }
}

/** Rails span the entire row, including actions; storage depth never changes available reading width after level three. */
@Composable
internal fun ThreadRail(depth: Int, content: @Composable () -> Unit) {
    val hair = RD.hair
    val visible = threadIndentLevels(depth)
    Box(Modifier.fillMaxWidth().drawBehind {
        repeat(visible) { level ->
            val x = (level * 12 + 3).dp.toPx()
            drawLine(hair, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
        }
    }.padding(start = (visible * 12).dp)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommunityCommentRow(
    comment: CommunityComment, depth: Int, blocked: Boolean, collapsed: Boolean, expanded: Boolean,
    voting: CommentVotingState, canInteract: Boolean, onReply: () -> Unit, onVote: (CommentVote) -> Unit,
    onToggle: () -> Unit, rating: Double? = null, showVotes: Boolean = true, tags: List<String> = emptyList(), options: @Composable () -> Unit,
) {
    val haptics = rememberRDHaptics()
    val hidden = blocked || comment.deleted || comment.hidden
    val username = when { blocked -> "Blocked user"; comment.deleted || comment.hidden -> "Community comment"; else -> "@${comment.username}" }
    val time = commentAge(comment.createdMillis, System.currentTimeMillis())
    ThreadRail(depth) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).semantics { isTraversalGroup = true },
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(authorLine(username, if (hidden) emptyList() else tags), color = if (hidden) RD.secondary else RD.ink,
                        style = MaterialTheme.typography.titleSmall)
                    if (!hidden) Caption("$time${if (comment.updatedMillis > comment.createdMillis) " · edited" else ""}", maxLines = Int.MAX_VALUE)
                }
                options()
            }
            if (depth > 3) Caption("Reply in this thread · level ${depth + 1}", maxLines = Int.MAX_VALUE)
            if (collapsed && comment.childCount == 0L) {
                TextButton(onClick = onToggle, modifier = Modifier.heightIn(min = 48.dp).semantics { stateDescription = "Collapsed" }) {
                    Text("Expand comment")
                }
            } else {
                if (!hidden && rating != null && rating > 0) CommunityScore(rating)
                Text(when { blocked -> "Content from a blocked user is hidden."; comment.hidden -> "Comment removed by moderation";
                    comment.deleted -> "Comment deleted"; else -> comment.text }, color = if (hidden) RD.secondary else RD.ink,
                    style = MaterialTheme.typography.bodyMedium)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center) {
                    if (canInteract && !blocked && !comment.hidden) TextButton(onClick = rememberHapticClick(onClick = onReply),
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Reply to $username" },
                        contentPadding = PaddingValues(horizontal = 4.dp), colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) {
                        Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp)); Text("Reply", style = MaterialTheme.typography.labelLarge)
                    }
                    if (showVotes && !hidden) Row(verticalAlignment = Alignment.CenterVertically) {
                        val enabled = canInteract && !voting.busy
                        val accent = MaterialTheme.colorScheme.primary
                        val upColor by animateColorAsState(if (voting.vote == CommentVote.UP) accent else RD.secondary, tween(150), label = "upvote")
                        val downColor by animateColorAsState(if (voting.vote == CommentVote.DOWN) accent else RD.secondary, tween(150), label = "downvote")
                        IconToggleButton(checked = voting.vote == CommentVote.UP,
                            onCheckedChange = { haptics.tick(); onVote(if (it) CommentVote.UP else CommentVote.NONE) }, enabled = enabled,
                            modifier = Modifier.size(48.dp).semantics {
                                contentDescription = if (voting.vote == CommentVote.UP) "Remove upvote" else "Upvote comment"
                                selected = voting.vote == CommentVote.UP
                            }) {
                            Icon(Icons.Outlined.ArrowUpward, null, Modifier.size(32.dp)
                                .background(if (voting.vote == CommentVote.UP) accent.copy(alpha = .15f) else androidx.compose.ui.graphics.Color.Transparent, RD.Shape).padding(7.dp), tint = upColor)
                        }
                        Text(voting.upvoteCount.toString(), color = upColor, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.semantics { contentDescription = "${voting.upvoteCount} upvotes" })
                        IconToggleButton(checked = voting.vote == CommentVote.DOWN,
                            onCheckedChange = { haptics.tick(); onVote(if (it) CommentVote.DOWN else CommentVote.NONE) }, enabled = enabled,
                            modifier = Modifier.size(48.dp).semantics {
                                contentDescription = if (voting.vote == CommentVote.DOWN) "Remove downvote" else "Downvote comment"
                                selected = voting.vote == CommentVote.DOWN
                            }) {
                            Icon(Icons.Outlined.ArrowDownward, null, Modifier.size(32.dp)
                                .background(if (voting.vote == CommentVote.DOWN) accent.copy(alpha = .15f) else androidx.compose.ui.graphics.Color.Transparent, RD.Shape).padding(7.dp), tint = downColor)
                        }
                    }
                }
                if (comment.childCount > 0) CommunityBranchControl(comment.childCount, expanded && !collapsed, onToggle)
            }
        }
    }
}

/** "@name · You · Review author": tags are words, never colour alone. */
internal fun authorLine(name: String, tags: List<String>) = androidx.compose.ui.text.buildAnnotatedString {
    append(name)
    tags.forEach { append(" · "); append(it) }
}

@Composable
internal fun CommentMenuItems(
    comment: CommunityComment, readable: Boolean, own: Boolean, busy: Boolean,
    onEdit: () -> Unit, onDelete: () -> Unit, onCollapse: (() -> Unit)?, close: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    if (own && !comment.deleted) {
        if (!comment.hidden) DropdownMenuItem(text = { Text("Edit") }, enabled = !busy, onClick = { close(); onEdit() })
        DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, enabled = !busy, onClick = { close(); onDelete() })
    }
    if (readable) DropdownMenuItem(text = { Text("Copy text") }, onClick = { clipboard.setText(AnnotatedString(comment.text)); close() })
    if (onCollapse != null) DropdownMenuItem(text = { Text("Collapse thread") }, onClick = { close(); onCollapse() })
}

@Composable
internal fun CommentOptionsMenu(
    comment: CommunityComment, readable: Boolean, own: Boolean, busy: Boolean,
    onEdit: () -> Unit, onDelete: () -> Unit, onCollapse: (() -> Unit)?, contentDescription: String = "Comment options",
) {
    var show by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = rememberHapticClick { show = true }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.MoreHoriz, contentDescription, tint = RD.secondary, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(show, { show = false }, modifier = Modifier.border(1.dp, RD.hair, RD.Shape)) {
            CommentMenuItems(comment, readable, own, busy, onEdit, onDelete, onCollapse) { show = false }
        }
    }
}
