package com.sana.racedash.community

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.legal.LegalDocuments
import com.sana.racedash.legal.LocalRDLegal
import com.sana.racedash.ui.components.*

/** This gate controls composition only; the callable independently enforces consent and posting restrictions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ParticipationGate(accountViewModel: AccountViewModel, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val account by accountViewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val config = remember(context) { LegalDocuments.config(context) }
    val onLegal = LocalRDLegal.current
    val terms = config.getString("termsVersion")
    val guidelines = config.getString("guidelinesVersion")
    if (!account.canParticipate) AccountSheet(accountViewModel, dismissWhenReady = false, onDismiss = onDismiss)
    else if (account.hasCurrentConsent(terms, guidelines)) content()
    else ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)) {
        var agreed by remember(terms, guidelines, account.uid) { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RDDisplay("Community participation", size = 28)
                if (!account.safetyLoading && account.safetyError == null && !account.deleting && !account.suspended)
                    Caption("Before posting, please read and accept the current Terms of Use and Community Guidelines.", maxLines = Int.MAX_VALUE)
            }
            when {
                account.safetyLoading -> CommunityLoading()
                account.safetyError != null -> CommunityError(account.safetyError)
                account.deleting || account.suspended -> Caption("Community posting is unavailable for this account. You can still browse, report content, and manage your account.", maxLines = Int.MAX_VALUE)
                else -> {
                    AccountActionPair("Terms of Use", "Community Guidelines", { onLegal("terms") }, { onLegal("community") })
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RD.Shape).border(1.dp, RD.hair, RD.Shape)
                        .toggleable(value = agreed, enabled = !account.busy, role = Role.Checkbox, onValueChange = { agreed = it })
                        .semantics { contentDescription = "Accept the Terms of Use and Community Guidelines" }
                        .padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Checkbox(checked = agreed, onCheckedChange = null, enabled = !account.busy, modifier = Modifier.size(24.dp))
                        Text("I accept the Terms of Use and Community Guidelines.", color = RD.ink, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 2.dp).weight(1f))
                    }
                    CommunityError(account.error)
                    AccountSubmit(if (account.busy) "Saving…" else "Accept and continue", !agreed || account.busy) { accountViewModel.acceptTerms(terms, guidelines) }
                }
            }
            AccountSecondaryAction("Continue browsing", true, Modifier.fillMaxWidth(), onDismiss)
        }
    }
}

data class CommunityTarget(val raceId: String, val reviewId: String, val authorUid: String, val commentId: String? = null, val listId: String? = null) {
    fun fields(type: String): Map<String, Any> = when (type) {
        "user" -> mapOf("targetType" to type, "targetUid" to authorUid)
        "list" -> mapOf("targetType" to type, "targetUid" to authorUid, "listId" to requireNotNull(listId))
        else -> mapOf("targetType" to type, "raceId" to raceId, "reviewId" to reviewId, "targetUid" to authorUid) +
            (commentId?.let { mapOf("commentId" to it) } ?: emptyMap())
    }
}

private val reportReasons = listOf(
    "harassment" to "Harassment or bullying", "hate" to "Hate or discriminatory abuse",
    "violence" to "Threats or violence", "sexual" to "Sexual or inappropriate content",
    "privacy" to "Personal/private information", "spam" to "Spam or manipulation",
    "impersonation" to "Impersonation", "ip" to "Intellectual-property concern",
    "illegal" to "Illegal content", "other" to "Other"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunitySafetyMenu(
    viewModel: AccountViewModel, target: CommunityTarget,
    extraItems: (@Composable (() -> Unit) -> Unit)? = null,
    contentDescription: String = "Community safety actions",
) {
    val account by viewModel.state.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var reportType by remember { mutableStateOf<String?>(null) }
    var block by remember { mutableStateOf(false) }
    var reported by remember { mutableStateOf(false) }
    val safetyActions = target.authorUid.isNotBlank() && account.uid != target.authorUid
    if (!safetyActions && extraItems == null) return
    Box {
        IconButton(onClick = rememberHapticClick { menu = true }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.MoreHoriz, contentDescription, tint = RD.secondary, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
            modifier = if (target.commentId != null) Modifier.border(1.dp, RD.hair, RD.Shape) else Modifier) {
            extraItems?.invoke { menu = false }
            if (safetyActions) {
            if (extraItems != null) HorizontalDivider(color = RD.hair) // content actions above, safety actions below
            if (target.reviewId.isNotEmpty()) DropdownMenuItem(text = { Text(if (target.commentId == null) "Report review" else "Report comment") }, onClick = {
                menu = false; viewModel.clearMessage(); reportType = if (target.commentId == null) "review" else "comment"
            })
            if (target.listId != null) DropdownMenuItem(text = { Text("Report list") }, onClick = {
                menu = false; viewModel.clearMessage(); reportType = "list"
            })
            DropdownMenuItem(text = { Text("Report user") }, onClick = { menu = false; viewModel.clearMessage(); reportType = "user" })
            DropdownMenuItem(text = { Text(if (target.authorUid in account.blocked) "Unblock user" else "Block user") }, onClick = { menu = false; viewModel.clearMessage(); block = true })
            }
        }
    }
    if ((reportType != null || block) && account.uid == null) AccountSheet(viewModel, dismissWhenReady = false) { reportType = null; block = false }
    else if (reportType != null) {
        var reason by remember(reportType) { mutableIntStateOf(0) }
        var choices by remember { mutableStateOf(false) }
        var details by remember(reportType) { mutableStateOf("") }
        LaunchedEffect(account.message) { if (account.message?.startsWith("Report submitted") == true) { reportType = null; reported = true } }
        CommunityComposerSheet("Report ${reportType.orEmpty()}", null, "Submit report", account.busy, true, account.error,
            onSubmit = {
                viewModel.safetyAction(target.fields(reportType.orEmpty()) + mapOf("action" to "report", "reason" to reportReasons[reason].first, "details" to details))
            }, onDismiss = { reportType = null }) {
            Caption("Reports are private. The reported user does not see who submitted them.", maxLines = Int.MAX_VALUE)
            RDLabel("Reason")
            Box {
                OutlinedButton(onClick = { choices = true }, enabled = !account.busy, shape = RD.Shape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RD.ink)) {
                    Text(reportReasons[reason].second, Modifier.weight(1f))
                    Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp))
                }
                DropdownMenu(choices, { choices = false }, modifier = Modifier.heightIn(max = 360.dp)) {
                    reportReasons.forEachIndexed { index, pair ->
                        DropdownMenuItem(text = { Text(pair.second) },
                            modifier = Modifier.semantics { this.selected = reason == index; role = Role.RadioButton },
                            trailingIcon = { if (reason == index) Icon(Icons.Outlined.Check, null) },
                            onClick = { reason = index; choices = false })
                    }
                }
            }
            CommunityField(details, { if (it.length <= COMMUNITY_TEXT_LIMIT) details = it }, "Details (optional)", enabled = !account.busy, multiline = true)
            Caption("${details.length} / $COMMUNITY_TEXT_LIMIT characters")
        }

    } else if (block) {
        LaunchedEffect(account.message) { if (account.message == "Account preference saved.") block = false }
        AlertDialog(onDismissRequest = { if (!account.busy) block = false }, shape = RD.Shape,
            title = { Text(if (target.authorUid in account.blocked) "Unblock user?" else "Block user?") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (target.authorUid in account.blocked) "Their content will be visible to you again. Your block will no longer restrict replies."
                    else "Their content is hidden from you and replies are restricted. You can unblock them here or in Account & data.")
                CommunityError(account.error)
            } },
            confirmButton = { TextButton(onClick = { viewModel.safetyAction(mapOf("action" to if (target.authorUid in account.blocked) "unblock" else "block", "targetUid" to target.authorUid)) }, enabled = !account.busy) { Text(if (account.busy) "Saving…" else if (target.authorUid in account.blocked) "Unblock user" else "Block user") } },
            dismissButton = { TextButton(onClick = { block = false }, enabled = !account.busy) { Text("Cancel") } })
    }
    if (reported) AlertDialog(onDismissRequest = { reported = false }, shape = RD.Shape,
        title = { Text("Report submitted") },
        text = { Text("Your report was submitted privately. Thank you.") },
        confirmButton = { TextButton(onClick = { reported = false }) { Text("Done") } })
}

@Composable
fun DeleteAccountAction(viewModel: AccountViewModel, modifier: Modifier = Modifier, outlined: Boolean = false) {
    val account by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(account.uid) { if (account.uid == null) confirm = false }
    if (account.uid != null) {
        val onClick = rememberHapticClick { viewModel.clearMessage(); confirm = true }
        if (outlined) AccountSecondaryAction("Delete account", !account.busy, modifier, onClick, contentColor = MaterialTheme.colorScheme.error)
        else TextButton(onClick = onClick, enabled = !account.busy,
            modifier = modifier.heightIn(min = 48.dp)) { Text("Delete account", color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) AlertDialog(onDismissRequest = { if (!account.busy) confirm = false }, shape = RD.Shape,
        title = { Text("Delete your RaceDash account?") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("This requests permanent deletion of your account, username, ratings, reviews, comments and private account data. Ratings are removed from averages. Others’ replies remain under anonymous thread markers. Background cleanup may take time.")
            Text("A recent sign-in is required. This action cannot be undone.")
            CommunityError(account.error)
        } },
        confirmButton = { TextButton(onClick = { viewModel.deleteAccount(context) }, enabled = !account.busy) { Text(if (account.busy) "Requesting…" else "Delete account", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirm = false }, enabled = !account.busy) { Text("Cancel") } })
}

@Composable
fun AccountDataControls(viewModel: AccountViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var signIn by remember { mutableStateOf(false) }
    SectionHeader("Account controls", inset = 0.dp)
    if (state.uid == null) {
        Caption("Sign in to manage your blocked users or delete your RaceDash account.", maxLines = 3)
        PillButton("Sign in", { signIn = true }, primary = false)
    } else {
        DeleteAccountAction(viewModel)
        SectionHeader("Blocked users", inset = 0.dp)
        if (state.safetyLoading) CommunityLoading()
        CommunityError(state.safetyError)
        if (!state.safetyLoading && state.safetyError == null && state.blocked.isEmpty()) Caption("You haven’t blocked anyone.")
        state.blocked.forEach { (uid, username) ->
            RDCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp)) {
                    Text(if (username.isBlank()) "Blocked user" else "@$username", Modifier.weight(1f), color = RD.ink)
                    TextButton(onClick = rememberHapticClick { viewModel.safetyAction(mapOf("action" to "unblock", "targetUid" to uid)) }, enabled = !state.busy) { Text("Unblock") }
                }
            }
        }
    }
    CommunityError(state.error)
    state.message?.let { Caption(it, maxLines = 5) }
    if (signIn) AccountSheet(viewModel) { signIn = false }
}
