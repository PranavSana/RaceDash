package com.sana.racedash.community

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.functions.FirebaseFunctionsException
import com.sana.racedash.DashboardViewModel
import com.sana.racedash.FavoritesPickerSheet
import com.sana.racedash.FavoritesSaver
import com.sana.racedash.data.*
import com.sana.racedash.legal.LegalDocuments
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FanProfileEditor(accountModel: AccountViewModel, dashboard: DashboardViewModel, onBack: () -> Unit) {
    val account by accountModel.state.collectAsStateWithLifecycle()
    val uid = account.uid
    if (account.loading || uid == null || account.username == null || account.deleting) {
        Column {
            RDTopBar("Edit fan profile", onBack)
            if (account.loading) CommunityLoading() else RDState("Profile unavailable", "Sign in with a RaceDash username to edit your profile.")
        }
        return
    }
    key(uid) {
        val repository = remember { FanCommunityRepository() }
        var retry by remember { mutableIntStateOf(0) }
        val settings by produceState<CommunityLoad<FanProfile?>>(CommunityLoad.Loading, retry) {
            value = CommunityLoad.Loading
            value = communityResult { repository.profile(uid, includeReviews = false).profile }
                .fold({ CommunityLoad.Ready(it) }, { CommunityLoad.Failed(communityError(it)) })
        }
        when (val result = settings) {
            is CommunityLoad.Ready -> result.value?.let { profile ->
                key(profile.revision) {
                    FanProfileForm(profile, accountModel, dashboard, repository, onBack) { retry++ }
                }
            } ?: Column {
                RDTopBar("Edit fan profile", onBack)
                RDState("Profile unavailable", "Your profile could not be opened.")
            }
            else -> Column {
                RDTopBar("Edit fan profile", onBack)
                TrackingList {
                    item {
                        if (result is CommunityLoad.Failed) CommunityError(result.message) { retry++ }
                        else CommunityLoading()
                    }
                }
            }
        }
    }
}

@Composable
private fun FanProfileForm(
    profile: FanProfile, accountModel: AccountViewModel, dashboard: DashboardViewModel,
    repository: FanCommunityRepository, onClose: () -> Unit, reload: () -> Unit
) {
    val account by accountModel.state.collectAsStateWithLifecycle()
    val device by dashboard.favorites.collectAsStateWithLifecycle()
    val drivers by dashboard.driverStandings.collectAsStateWithLifecycle()
    val teams by dashboard.constructorStandings.collectAsStateWithLifecycle()
    val profiles by dashboard.driverProfiles.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val legal = remember(context) { LegalDocuments.config(context) }
    var favorites by rememberSaveable(stateSaver = FavoritesSaver) { mutableStateOf(profile.favorites) }
    val initialIds = profile.races.map(FanRace::id)
    var raceIds by rememberSaveable { mutableStateOf(ArrayList(initialIds)) }
    var stats by rememberSaveable { mutableStateOf(profile.showStats) }
    var gridPicker by rememberSaveable { mutableStateOf(false) }
    var racePicker by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var requestConsent by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var conflict by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val tracking = LocalTracking.current
    val metadata = tracking?.let { trackingMetadata(it.model, raceIds) }.orEmpty()
    val changed = favorites != profile.favorites || raceIds != initialIds || stats != profile.showStats
    val requiresConsent = (stats && !profile.showStats) || (raceIds - initialIds.toSet()).isNotEmpty() ||
        (setOfNotNull(favorites.driver1, favorites.driver2) - setOfNotNull(profile.favorites.driver1, profile.favorites.driver2)).isNotEmpty() ||
        (favorites.team != null && favorites.team != profile.favorites.team)
    val close = { if (!busy) { if (changed) discard = true else onClose() } }
    BackHandler(enabled = !gridPicker && !racePicker && !discard && !requestConsent, onBack = close)
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Edit fan profile", close)
        TrackingList {
            item("privacy-intro") {
                CommunityHeading("Public profile", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(6.dp))
                Caption("Anyone can see the favourites you save here. Device favourites stay private until you choose to share them.", maxLines = Int.MAX_VALUE)
            }
            item("edit-grid") {
                FanSection("Drivers and team")
                if (!favorites.isEmpty) {
                    Spacer(Modifier.height(8.dp))
                    FavoriteGrid(favorites, dashboard)
                }
                TextButton(onClick = { gridPicker = true }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(0.dp)) { Text(if (favorites.isEmpty) "Choose drivers and team" else "Edit drivers and team") }
                if (!device.isEmpty && device != favorites) {
                    TextButton(onClick = { favorites = device }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(0.dp)) { Text("Use device favourites") }
                }
            }
            item("edit-races") {
                FanSection("Favourite Grands Prix")
                Caption("${raceIds.size} of 3 selected", maxLines = Int.MAX_VALUE)
            }
            items(raceIds, key = { it }) { id ->
                val original = profile.races.firstOrNull { it.id == id }
                val label = metadata[id]?.name ?: original?.name ?: raceFallback(id)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("$label · ${id.take(4)}", Modifier.weight(1f), color = RD.ink, style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = { raceIds = ArrayList(raceIds - id) }, enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Remove $label" }) { Text("Remove") }
                }
            }
            if (raceIds.size < 3) item("add-race") {
                TextButton(onClick = { racePicker = true }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(0.dp)) { Text("Add a Grand Prix") }
            }
            item("edit-stats") {
                FanSection("Privacy")
                RDCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .toggleable(stats, enabled = !busy, role = Role.Switch) { stats = it }
                        .padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Share viewing statistics", color = RD.ink, style = MaterialTheme.typography.titleMedium)
                            Caption("Shares your total viewings and distinct Grands Prix watched. Your diary, dates, notes and queue stay private.", maxLines = Int.MAX_VALUE)
                        }
                        Switch(checked = stats, enabled = !busy, onCheckedChange = null)
                    }
                }
            }
            item("edit-save") {
                CommunityError(error)
                if (conflict) TextButton(onClick = reload, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Reload profile")
                }
                Button(onClick = {
                    if (requiresConsent && !account.hasCurrentConsent(legal.getString("termsVersion"), legal.getString("guidelinesVersion"))) {
                        requestConsent = true
                    } else {
                        busy = true
                        error = null
                        scope.launch {
                            val value = communityResult { repository.save(favorites, raceIds, stats, profile.revision) }
                            withContext(Dispatchers.Main.immediate) {
                                busy = false
                                value.onSuccess { onClose() }.onFailure {
                                    val functionError = it as? FirebaseFunctionsException
                                    val details = functionError?.details as? Map<*, *>
                                    when {
                                        details?.get("reason") == "terms-required" -> requestConsent = true
                                        details?.get("reason") == "profile-changed" -> {
                                            conflict = true
                                            error = "Your profile changed on another device. Reload to see the current settings."
                                        }
                                        functionError?.code == FirebaseFunctionsException.Code.INVALID_ARGUMENT ->
                                            error = functionError.message ?: "Check your profile choices."
                                        functionError?.code == FirebaseFunctionsException.Code.UNAUTHENTICATED ->
                                            error = "Sign in again and use a verified RaceDash installation to save."
                                        else -> error = communityError(it)
                                    }
                                }
                            }
                        }
                    }
                }, enabled = changed && !busy && !conflict, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RD.Shape) {
                    Text(if (busy) "Saving…" else "Save profile")
                }
            }
        }
    }
    if (gridPicker) FavoritesPickerSheet(drivers, teams, favorites, sharing = true, profiles = profiles,
        onFinish = { favorites = it; gridPicker = false }, onSkip = { gridPicker = false })
    if (racePicker) FanRacePicker(dashboard.raceCatalog.activeSeason, raceIds, { racePicker = false }) {
        raceIds = ArrayList(raceIds + it)
        racePicker = false
    }
    if (requestConsent) ParticipationGate(accountModel, onDismiss = { requestConsent = false }) {
        LaunchedEffect(Unit) { requestConsent = false }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false },
        title = { Text("Discard profile changes?") },
        confirmButton = { TextButton(onClick = onClose) { Text("Discard changes") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FanRacePicker(activeSeason: Int, selected: List<String>, onClose: () -> Unit, onRace: (String) -> Unit) {
    var year by rememberSaveable { mutableStateOf(activeSeason.toString()) }
    var retry by remember { mutableIntStateOf(0) }
    val season = year.toIntOrNull()?.takeIf { it in 1950..activeSeason }
    val races by produceState<CommunityLoad<List<TrackingRace>>>(CommunityLoad.Loading, season, retry) {
        value = if (season == null) CommunityLoad.Ready(emptyList()) else {
            value = CommunityLoad.Loading
            communityResult { CommunityRepository().completedRaces(season) }
                .fold({ it }, { CommunityLoad.Failed(communityError(it)) })
        }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 600.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CommunityHeading("Add a Grand Prix", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(year, { new -> year = new.filter(Char::isDigit).take(4) }, label = { Text("Season") },
                    modifier = Modifier.weight(1f), singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                TextButton(onClick = { season?.let { year = (it - 1).toString() } }, enabled = season != null && season > 1950,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Earlier") }
                TextButton(onClick = { season?.let { year = (it + 1).toString() } }, enabled = season != null && season < activeSeason,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Later") }
            }
            when (val result = races) {
                CommunityLoad.Loading -> CommunityLoading()
                is CommunityLoad.Failed -> CommunityError(result.message) { retry++ }
                is CommunityLoad.Ready -> {
                    val available = result.value.filterNot { it.id in selected }
                    if (available.isEmpty()) Caption(
                        if (season == null) "Enter a season from 1950 to $activeSeason." else "No more choices for this season.",
                        maxLines = Int.MAX_VALUE)
                    else LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 440.dp).testTag("fan-race-picker")) {
                        items(available, key = { it.id }, contentType = { "favourite-race" }) { race ->
                            TrackingRaceRow(race.id, race, illustrated = true) { onRace(race.id) }
                        }
                    }
                }
            }
        }
    }
}
