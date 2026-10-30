package com.sana.racedash.community

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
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
    var show by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = rememberHapticClick { show = true }, shape = RD.Shape,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Sort comments, ${sort.label}" },
            border = BorderStroke(1.dp, RD.hair), colors = ButtonDefaults.outlinedButtonColors(contentColor = RD.ink),
            contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(sort.label, style = MaterialTheme.typography.bodyMedium)
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
        DropdownMenu(show, { show = false }, modifier = Modifier.border(1.dp, RD.hair, RD.Shape)) {
            CommentSort.entries.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) },
                    modifier = Modifier.semantics { selected = sort == option; role = Role.RadioButton },
                    trailingIcon = { if (sort == option) Icon(Icons.Outlined.Check, null, tint = RD.ink) },
                    onClick = { show = false; onSelect(option) })
            }
        }
    }
}

/** Rails span the entire row, including actions; storage depth never changes available reading width after level three. */
@Composable
internal fun ThreadRail(depth: Int, content: @Composable () -> Unit) {
    val hair = RD.tertiary.copy(alpha = .35f)
    val visible = depth.coerceIn(0, 3)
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
    val hidden = blocked || comment.deleted || comment.hidden
    val username = when { blocked -> "Blocked user"; comment.deleted || comment.hidden -> "Community comment"; else -> "@${comment.username}" }
    val time = commentAge(comment.createdMillis, System.currentTimeMillis())
    ThreadRail(depth) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics { isTraversalGroup = true }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(authorLine(username, if (hidden) emptyList() else tags), color = RD.secondary, style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium, maxLines = 2, modifier = Modifier.weight(1f))
                if (!hidden) Text("$time${if (comment.updatedMillis > comment.createdMillis) " · edited" else ""}",
                    color = RD.secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp))
            }
            if (depth > 3) Caption("Reply in this thread · level ${depth + 1}", maxLines = Int.MAX_VALUE)
            if (collapsed) {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onToggle)
                    .semantics { stateDescription = "Collapsed" }, Alignment.CenterStart) {
                    Text("Expand comment · ${comment.childCount} replies", color = RD.secondary, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                if (!hidden && rating != null && rating > 0) RatingStars(rating)
                Text(when { blocked -> "Content from a blocked user is hidden."; comment.hidden -> "Comment removed by moderation";
                    comment.deleted -> "Comment deleted"; else -> comment.text }, color = if (hidden) RD.secondary else RD.ink,
                    style = MaterialTheme.typography.bodyMedium)
                if (blocked) Caption("Open the options menu to unblock this user.", maxLines = 2)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Top) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        options()
                        if (canInteract && !blocked && !comment.hidden) TextButton(onClick = rememberHapticClick(onClick = onReply),
                            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Reply to $username" },
                            contentPadding = PaddingValues(horizontal = 4.dp), colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) {
                            Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reply", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (showVotes) Row(verticalAlignment = Alignment.CenterVertically) {
                        val enabled = !hidden && canInteract && !voting.busy
                        val accent = MaterialTheme.colorScheme.primary
                        IconButton(onClick = rememberHapticClick { onVote(if (voting.vote == CommentVote.UP) CommentVote.NONE else CommentVote.UP) },
                            enabled = enabled, modifier = Modifier.size(48.dp).semantics {
                                contentDescription = if (voting.vote == CommentVote.UP) "Remove upvote" else "Upvote comment"
                                selected = voting.vote == CommentVote.UP
                            }) { Icon(Icons.Outlined.ArrowUpward, null, Modifier.size(18.dp), tint = if (!hidden && voting.vote == CommentVote.UP) accent else RD.secondary) }
                        Text(voting.upvoteCount.toString(), color = if (voting.vote == CommentVote.UP && !hidden) accent else RD.secondary,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { contentDescription = "${voting.upvoteCount} upvotes" })
                        IconButton(onClick = rememberHapticClick { onVote(if (voting.vote == CommentVote.DOWN) CommentVote.NONE else CommentVote.DOWN) },
                            enabled = enabled, modifier = Modifier.size(48.dp).semantics {
                                contentDescription = if (voting.vote == CommentVote.DOWN) "Remove downvote" else "Downvote comment"
                                selected = voting.vote == CommentVote.DOWN
                            }) { Icon(Icons.Outlined.ArrowDownward, null, Modifier.size(18.dp), tint = if (!hidden && voting.vote == CommentVote.DOWN) accent else RD.secondary) }
                    } else Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterEnd) {
                        Caption("${comment.childCount} ${if (comment.childCount == 1L) "reply" else "replies"}")
                    }
                }
                if (comment.childCount > 0) TextButton(onClick = rememberHapticClick(onClick = onToggle),
                    modifier = Modifier.heightIn(min = 48.dp).semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                    contentPadding = PaddingValues(horizontal = 4.dp), colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary)) {
                    Text("${if (expanded) "Hide" else "View"} ${replyCountLabel(comment.childCount)}", style = MaterialTheme.typography.bodySmall)
                }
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
            Icon(Icons.Outlined.MoreVert, contentDescription, tint = RD.secondary, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(show, { show = false }, modifier = Modifier.border(1.dp, RD.hair, RD.Shape)) {
            CommentMenuItems(comment, readable, own, busy, onEdit, onDelete, onCollapse) { show = false }
        }
    }
}
