package com.sana.racedash.community

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.*
import com.sana.racedash.legal.LegalDocuments
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
internal fun FanListEditor(id: String?, activeSeason: Int, model: AccountViewModel, onBack: () -> Unit) {
    val account by model.state.collectAsStateWithLifecycle()
    val repo = remember { FanSocialRepository() }
    var signIn by rememberSaveable { mutableStateOf(false) }
    val uid = account.uid
    if (uid == null || account.deleting) {
        Column {
            RDTopBar("Race list", onBack)
            TrackingList {
                item {
                    if (account.loading) CommunityLoading()
                    else if (account.deleting) RDState("Account deletion in progress", "Your lists are unavailable.")
                    else {
                        Caption("Sign in to save a private race list.", maxLines = Int.MAX_VALUE)
                        TextButton(onClick = { signIn = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Sign in") }
                    }
                }
            }
        }
        if (signIn) AccountSheet(model, signInOnly = true) { signIn = false }
        return
    }
    key(uid, id) {
        if (id == null) FanListForm(null, activeSeason, account, model, repo, onBack)
        else {
            var retry by remember { mutableIntStateOf(0) }
            when (val loaded = socialLoad(account, id, retry) { repo.detail(id) }) {
                is CommunityLoad.Ready -> {
                    val detail = loaded.value?.takeIf { it.list.authorUid == uid && !it.list.hidden }
                    if (detail == null) Column {
                        RDTopBar("Edit list", onBack)
                        RDState("List unavailable", "This list cannot be edited.", art = StateArtwork.LISTS)
                    } else key(detail.list.revision) { FanListForm(detail, activeSeason, account, model, repo, onBack) }
                }
                else -> Column {
                    RDTopBar("Edit list", onBack)
                    if (loaded is CommunityLoad.Failed) CommunityError(loaded.message) { retry++ } else CommunityLoading()
                }
            }
        }
    }
}

@Composable
private fun FanListForm(
    original: FanListDetail?, activeSeason: Int, account: AccountState, model: AccountViewModel,
    repo: FanSocialRepository, onClose: () -> Unit
) {
    val base = original?.list
    val id = rememberSaveable { base?.id ?: UUID.randomUUID().toString().replace("-", "") }
    var title by rememberSaveable { mutableStateOf(base?.title.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(original?.description.orEmpty()) }
    var published by rememberSaveable { mutableStateOf(base?.published == true) }
    var races by rememberSaveable { mutableStateOf(ArrayList(base?.raceIds.orEmpty())) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var consent by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val changed = title != base?.title.orEmpty() || description != original?.description.orEmpty() ||
        races != base?.raceIds.orEmpty() || published != (base?.published == true)
    val context = LocalContext.current
    val legal = remember(context) { LegalDocuments.config(context) }
    val scope = rememberCoroutineScope()
    val tracking = LocalTracking.current
    val metadata = tracking?.let { trackingMetadata(it.model, races) }.orEmpty()
    val close = { if (!busy) { if (changed) discard = true else onClose() } }
    fun move(from: Int, to: Int) {
        races = ArrayList(races).apply { add(to, removeAt(from)) }
    }
    fun save() {
        if (busy) return
        if (published && !account.hasCurrentConsent(legal.getString("termsVersion"), legal.getString("guidelinesVersion"))) {
            consent = true
            return
        }
        busy = true
        error = null
        scope.launch {
            val result = communityResult { repo.save(id, title, description, races, published, base?.revision ?: 0) }
            withContext(Dispatchers.Main.immediate) {
                busy = false
                result.onSuccess { onClose() }.onFailure { error = socialError(it) }
            }
        }
    }
    BackHandler(enabled = !adding && !confirming && !discard && !consent, onBack = close)
    Column(Modifier.fillMaxSize()) {
        RDTopBar(if (original == null) "Create list" else "Edit list", close)
        TrackingList {
            item("list-name") {
                CommunityHeading(if (original == null) "New race list" else "Your race list", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(12.dp))
                CommunityField(title, { if (it.length <= 80) title = it }, "List title", enabled = !busy)
                Spacer(Modifier.height(8.dp))
                CommunityField(description, { if (it.length <= COMMUNITY_TEXT_LIMIT) description = it },
                    "Description (optional)", enabled = !busy, multiline = true)
            }
            item("list-races") {
                FanSection("Grands Prix")
                Caption("${races.size} of 50 selected", maxLines = Int.MAX_VALUE)
            }
            itemsIndexed(races, key = { _, race -> race }, contentType = { _, _ -> "editable-ticket" }) { index, race ->
                val name = metadata[race]?.name ?: original?.races?.firstOrNull { it.id == race }?.name ?: raceFallback(race)
                RDCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text("${index + 1}. $name · ${race.take(4)}", color = RD.ink, style = MaterialTheme.typography.titleMedium)
                        Row {
                            IconButton(onClick = { move(index, index - 1) }, modifier = Modifier.size(48.dp), enabled = !busy && index > 0) {
                                Icon(Icons.Outlined.KeyboardArrowUp, "Move $name up")
                            }
                            IconButton(onClick = { move(index, index + 1) }, modifier = Modifier.size(48.dp), enabled = !busy && index < races.lastIndex) {
                                Icon(Icons.Outlined.KeyboardArrowDown, "Move $name down")
                            }
                            IconButton(onClick = { races = ArrayList(races - race) }, modifier = Modifier.size(48.dp), enabled = !busy) {
                                Icon(Icons.Outlined.Close, "Remove $name")
                            }
                        }
                    }
                }
            }
            if (races.size < 50) item("list-add") {
                TextButton(onClick = { adding = true }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Add a Grand Prix")
                }
            }
            item("list-visibility") {
                FanSection("Visibility")
                RDCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .toggleable(published, enabled = !busy, role = Role.Switch) { published = it }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Publish this list", color = RD.ink, style = MaterialTheme.typography.titleMedium)
                            Caption("Anyone can see the title, description and race order. You can make it private again.", maxLines = Int.MAX_VALUE)
                        }
                        Switch(published, onCheckedChange = null, enabled = !busy)
                    }
                }
                if (published && races.isEmpty()) Caption("Add a Grand Prix before publishing.", maxLines = Int.MAX_VALUE)
            }
            item("list-save") {
                CommunityError(error)
                Button(onClick = { if (published && base?.published != true) confirming = true else save() },
                    enabled = changed && !busy && title.isNotBlank() && (!published || races.isNotEmpty()),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RD.Shape) {
                    Text(when { busy -> "Saving…"; published && base?.published != true -> "Publish list"; else -> "Save list" })
                }
            }
        }
    }
    if (adding) FanRacePicker(activeSeason, races, { adding = false }) {
        races = ArrayList(races + it)
        adding = false
    }
    if (consent) ParticipationGate(model, { consent = false }) { LaunchedEffect(Unit) { consent = false } }
    if (confirming) AlertDialog(onDismissRequest = { confirming = false }, title = { Text("Publish this race list?") },
        text = { Text("It can appear on your profile, in Discover and in followers’ activity.") },
        confirmButton = { TextButton(onClick = { confirming = false; save() }) { Text("Publish") } },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Keep editing") } })
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Discard list changes?") },
        confirmButton = { TextButton(onClick = onClose) { Text("Discard changes") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } })
}
