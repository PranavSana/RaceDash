package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.components.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal class TrackingUi(
    val account: AccountState,
    val state: TrackingState,
    val model: CommunityTrackingViewModel,
    val signIn: () -> Unit
) {
    // Ignore the previous user's snapshot immediately after the auth listener emits.
    val snapshot get() = state.snapshot.takeIf { account.uid != null && account.uid == state.uid }
    fun obscured(id: String, allowReveal: Boolean = false): Boolean =
        if (account.uid == null) account.loading
        else account.uid != state.uid || state.obscured(id, allowReveal)
}

internal val LocalTracking = compositionLocalOf<TrackingUi?> { null }
private val shortDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

@Composable
internal fun RaceTrackingActions(race: TrackingRace, onRate: () -> Unit, modifier: Modifier = Modifier) {
    val ui = LocalTracking.current ?: return
    val data = ui.snapshot
    val uid = ui.account.uid
    key(uid, race.id) {
        val logs = data?.byRace?.get(race.id).orEmpty()
        val queued = data?.queued?.contains(race.id) == true
        val enabled = if (uid == null) !ui.account.loading else data != null && ui.account.trackingReady && !ui.account.deleting
        var showLog by rememberSaveable { mutableStateOf(false) }
        var clearLogs by rememberSaveable { mutableStateOf(false) }
        fun requireSignIn(action: (String) -> Unit) { if (uid == null) ui.signIn() else action(uid) }
        val actions = listOf(
            TrackingAction("Watched", Icons.Outlined.CheckCircle, logs.isNotEmpty(), enabled) {
                requireSignIn { owner ->
                    if (logs.isEmpty()) ui.model.save(owner, race, LocalDate.now(), null, "", quick = true)
                    else if (logs.size == 1 && logs.single().id == "watched-${race.id}" &&
                        logs.single().note.isBlank() && logs.single().mode == null) ui.model.remove(owner, logs)
                    else clearLogs = true
                }
            },
            TrackingAction("Log", Icons.Outlined.EditCalendar, enabled = enabled) { requireSignIn { showLog = true } },
            TrackingAction("Watch later", Icons.Outlined.Bookmark, queued, enabled) {
                requireSignIn { ui.model.setQueued(it, race.id, !queued) }
            },
            TrackingAction("Rate", Icons.Outlined.StarOutline, enabled = !ui.obscured(race.id, allowReveal = true), click = onRate)
        )
        BoxWithConstraints(modifier.fillMaxWidth().testTag("race-tracking-actions")) {
            val columns = if (maxWidth >= 328.dp && LocalDensity.current.fontScale <= 1.3f) 4 else 2
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                actions.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { action ->
                            OutlinedButton(
                                onClick = rememberHapticClick(onClick = action.click), enabled = action.enabled,
                                shape = RD.Shape, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp).semantics {
                                    action.selected?.let { stateDescription = if (it) "On" else "Off" }
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (action.selected == true) MaterialTheme.colorScheme.primary else RD.ink,
                                    containerColor = if (action.selected == true) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent
                                )
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Icon(action.icon, null, Modifier.size(18.dp))
                                    Text(action.label, style = MaterialTheme.typography.labelMedium,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (uid != null && ui.state.setupFailed && !ui.account.trackingReady) {
            CommunityError("Connect to set up private tracking.") { ui.model.prepare(uid) }
        } else if (uid != null && ui.state.records is CommunityLoad.Failed) {
            CommunityError(ui.state.records.message) { ui.model.retry(uid) }
        }
        if (uid != null && showLog && data != null) {
            LogViewingSheet(race, onDismiss = { showLog = false }, onSave = { date, mode, note, alsoRate ->
                ui.model.save(uid, race, date, mode, note)
                showLog = false
                if (alsoRate) onRate()
            }, canRate = true)
        }
        if (uid != null && clearLogs) {
            AlertDialog(onDismissRequest = { clearLogs = false },
                title = { Text("Clear watched status?") },
                text = { Text("This deletes ${logs.size} ${if (logs.size == 1) "viewing" else "viewings"} and any private notes for this race.") },
                confirmButton = { TextButton(onClick = { ui.model.remove(uid, logs); clearLogs = false }) { Text("Delete viewings") } },
                dismissButton = { TextButton(onClick = { clearLogs = false }) { Text("Cancel") } })
        }
    }
}

private data class TrackingAction(
    val label: String, val icon: ImageVector, val selected: Boolean? = null,
    val enabled: Boolean = true, val click: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LogViewingSheet(
    race: TrackingRace, onDismiss: () -> Unit,
    onSave: (LocalDate, ViewingMode?, String, Boolean) -> Unit,
    existing: Viewing? = null, canRate: Boolean = false
) {
    val today = LocalDate.now()
    var dateText by rememberSaveable { mutableStateOf((existing?.watchedOn ?: today).toString()) }
    var mode by rememberSaveable { mutableStateOf(existing?.mode) }
    var note by rememberSaveable { mutableStateOf(existing?.note.orEmpty()) }
    var alsoRate by rememberSaveable { mutableStateOf(false) }
    var editedDate by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val date = remember(dateText) { runCatching { LocalDate.parse(dateText) }.getOrNull() }
    val valid = date != null && !date.isBefore(race.date) && !date.isAfter(today)
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CommunityHeading(if (existing == null) "Log viewing" else "Edit viewing", style = MaterialTheme.typography.headlineMedium)
                    Caption("${race.name} · ${race.identity.season}", maxLines = Int.MAX_VALUE)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Close, "Close viewing editor")
                }
            }
            OutlinedTextField(value = dateText, onValueChange = { dateText = it; editedDate = true },
                label = { Text("Date watched") }, singleLine = true, isError = editedDate && !valid,
                trailingIcon = {
                    IconButton(onClick = { showDatePicker = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.CalendarMonth, "Choose date watched")
                    }
                },
                supportingText = {
                    Text(if (editedDate && !valid) "Enter a date from ${race.date.format(shortDate)} to today."
                        else "YYYY-MM-DD · local date", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }, modifier = Modifier.fillMaxWidth().testTag("viewing-date"),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
            Column {
                CommunityHeading("How you watched", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewingMode.entries.forEach { option ->
                        FilterChip(selected = option == mode, onClick = { mode = option.takeUnless { it == mode } },
                            label = { Text(option.label) }, modifier = Modifier.heightIn(min = 48.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = .14f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ))
                    }
                }
            }
            OutlinedTextField(note, { if (it.length <= VIEWING_NOTE_LIMIT) note = it },
                label = { Text("Private note") }, supportingText = { Text("${note.length} / $VIEWING_NOTE_LIMIT") },
                minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth().testTag("viewing-note"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            if (canRate) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(alsoRate, role = Role.Checkbox) { alsoRate = it },
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(alsoRate, onCheckedChange = null)
                    Column {
                        Text("Also rate this race", color = RD.ink, style = MaterialTheme.typography.bodyLarge)
                        Caption("Ratings are public. Your viewing stays private.", maxLines = Int.MAX_VALUE)
                    }
                }
            }
            Button(onClick = { date?.let { onSave(it, mode, note.trim(), alsoRate) } }, enabled = valid,
                shape = RD.Shape, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (existing == null) "Save viewing" else "Save changes")
            }
        }
    }
    if (showDatePicker && !today.isBefore(race.date)) {
        val minimum = race.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val maximum = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val selectable = remember(minimum, maximum) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in minimum..maximum
                override fun isSelectableYear(year: Int) = year in race.date.year..today.year
            }
        }
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = (date?.takeIf { valid } ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = race.date.year..today.year,
            initialDisplayMode = if (LocalDensity.current.fontScale > 1.4f) DisplayMode.Input else DisplayMode.Picker,
            selectableDates = selectable
        )
        DatePickerDialog(onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                    picker.selectedDateMillis?.let { dateText = Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().toString() }
                    showDatePicker = false
                }) { Text("Use date") }
            }, dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }) {
            DatePicker(picker, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
    }
}

@Composable
internal fun SpoilerNotice(action: String, onReveal: (() -> Unit)?, waiting: Boolean = false, onRetry: (() -> Unit)? = null) {
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Shield, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            CommunityHeading(if (waiting) "Checking spoiler protection" else "Spoiler shield",
                style = MaterialTheme.typography.titleLarge)
            Caption(if (waiting) "Connect to check your Watch later list."
                else "Saved to Watch later. Log a viewing or reveal this race when you’re ready.", maxLines = Int.MAX_VALUE)
            if (onReveal != null) TextButton(onClick = rememberHapticClick(onClick = onReveal), modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text(action)
            } else if (onRetry != null) TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again") }
        }
    }
}

@Composable
internal fun TrackingRacePageGate(
    race: TrackingRace?, raceId: String?, onBack: () -> Unit, onRate: () -> Unit, content: @Composable () -> Unit
) {
    val ui = LocalTracking.current
    var revealed by remember(raceId, ui?.account?.uid) { mutableStateOf(false) }
    if (raceId == null || ui?.obscured(raceId) != true || revealed) {
        content()
        return
    }
    val known = ui.snapshot?.shielded(raceId) == true
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Race results", onBack)
        Box(Modifier.fillMaxWidth().weight(1f), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                race?.let { FeaturedRaceTicket(it.ticket(), onClick = null); RaceTrackingActions(it, onRate) }
                SpoilerNotice("Reveal race results", if (known) ({ revealed = true }) else null, waiting = !known,
                    onRetry = ui.account.uid?.let { uid -> { ui.model.retry(uid) } })
            }
        }
    }
}
