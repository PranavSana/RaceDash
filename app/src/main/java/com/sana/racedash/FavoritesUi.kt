package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.getTeamColorById

/** Keeps a half-finished selection across rotation (blank string = unset). */
private val FavoritesSaver = androidx.compose.runtime.saveable.listSaver<Favorites, String>(
    save = { listOf(it.driver1.orEmpty(), it.driver2.orEmpty(), it.team.orEmpty()) },
    restore = { Favorites(it[0].ifEmpty { null }, it[1].ifEmpty { null }, it[2].ifEmpty { null }) }
)

internal data class PickOption(val key: String, val title: String, val detail: String, val color: Color)

/** Live standings when published, otherwise the bundled current grid, so the picker is never empty offline on first launch. */
internal fun driverOptions(drivers: List<DashboardStanding>): List<PickOption> =
    if (drivers.isNotEmpty()) drivers.sortedBy { it.position }.map { PickOption(it.driverCode, "${it.firstName} ${it.lastName}".trim(), it.constructorName, getTeamColorById(it.constructorId)) }
    else get2026Drivers().map { PickOption(it.code, "${it.firstName} ${it.lastName}", it.team, it.teamColor) }

internal fun teamOptions(teams: List<ConstructorStanding>): List<PickOption> =
    if (teams.isNotEmpty()) teams.sortedBy { it.position }.map { PickOption(mapConstructorId(it.teamName), ConstructorBrand.resolve(it.teamName).displayName, "Constructor", getTeamColorById(mapConstructorId(it.teamName))) }
    else ConstructorBrand.current.map { PickOption(it.id, it.displayName, "Constructor", it.color) }

/**
 * Three-stage picker: favourite driver → second driver → favourite team, each optional, with Skip/Cancel and Done.
 * First run: Skip or swiping the sheet away is remembered so the sheet never returns. Edit: Cancel changes nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoritesPickerSheet(
    drivers: List<DashboardStanding>, teams: List<ConstructorStanding>, initial: Favorites, firstRun: Boolean,
    onFinish: (Favorites) -> Unit, onSkip: () -> Unit
) {
    var stage by rememberSaveable { mutableIntStateOf(0) }
    var draft by rememberSaveable(stateSaver = FavoritesSaver) { mutableStateOf(initial) }
    val driverList = remember(drivers) { driverOptions(drivers) }
    val teamList = remember(teams) { teamOptions(teams) }
    val slot = FavoriteSlot.entries[stage]
    val options = when (slot) {
        FavoriteSlot.DRIVER_1 -> driverList
        FavoriteSlot.DRIVER_2 -> driverList.filter { it.key != draft.driver1 }
        FavoriteSlot.TEAM -> teamList
    }
    val chosen = when (slot) { FavoriteSlot.DRIVER_1 -> draft.driver1; FavoriteSlot.DRIVER_2 -> draft.driver2; FavoriteSlot.TEAM -> draft.team }
    ModalBottomSheet(onDismissRequest = onSkip, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RDLabel("Step ${stage + 1} of 3", Modifier.weight(1f))
                TextButton(onClick = rememberHapticClick(onClick = onSkip), Modifier.heightIn(min = 48.dp)) { Text(if (firstRun) "Skip" else "Cancel", color = RD.secondary) }
            }
            Text(when (slot) { FavoriteSlot.DRIVER_1 -> "Who's your favourite driver?"; FavoriteSlot.DRIVER_2 -> "Add a second driver"; FavoriteSlot.TEAM -> "And your favourite team?" },
                Modifier.semantics { heading() }, color = RD.ink, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            Caption("Used for My Grid on Home and as the starting point for new driver and team widgets. Stored on this device only.", Modifier.padding(top = 4.dp, bottom = 8.dp), maxLines = 3)
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 380.dp).selectableGroup()) {
                items(options, key = { slot.name + it.key }) { option ->
                    val selected = option.key == chosen
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(selected, role = Role.RadioButton, onClick = { draft = draft.with(slot, if (selected) null else option.key) })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(4.dp).height(32.dp).background(option.color))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(option.title, color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Caption(option.detail)
                        }
                        if (selected) Icon(Icons.Filled.Check, "Selected", tint = RD.Red)
                    }
                    HorizontalDivider(color = RD.hair)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (stage > 0) PillButton("Back", { stage -= 1 }, Modifier.weight(1f).heightIn(min = 48.dp), primary = false)
                PillButton(
                    when { stage == 2 -> "Done"; chosen == null -> "Skip this step"; else -> "Next" },
                    { if (stage == 2) onFinish(draft.normalized()) else stage += 1 },
                    Modifier.weight(1f).heightIn(min = 48.dp)
                )
            }
        }
    }
}

/** Home → "My Grid": switches between the favourites without leaving Home; a tap opens the profile. Setup entry when empty. */
@Composable
internal fun HomeMyGrid(
    favorites: Favorites, drivers: List<DashboardStanding>, teams: List<ConstructorStanding>,
    onEdit: () -> Unit, onDriver: (String) -> Unit, onTeam: (String) -> Unit
) {
    SectionHeader("My Grid")
    if (favorites.isEmpty) {
        RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Set up favourites", onClick = rememberHapticClick(onClick = onEdit))) {
            Column(Modifier.padding(16.dp)) {
                Text("Set up My Grid", color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Caption("Pick your favourite drivers and team to see their standings here.", Modifier.padding(top = 4.dp), maxLines = 3)
            }
        }
        return
    }
    val views = favoriteViews(favorites, drivers, teams)
    var selectedSlot by rememberSaveable { mutableStateOf(views.firstOrNull()?.slot?.name) }
    val current = views.firstOrNull { it.slot.name == selectedSlot } ?: views.first()
    RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            views.forEach { view ->
                PillButton(if (view.slot == FavoriteSlot.TEAM) view.title else view.key, { selectedSlot = view.slot.name },
                    Modifier.heightIn(min = 48.dp).semantics { contentDescription = "${view.slot.label}: ${view.title}" },
                    primary = view.slot == current.slot, horizontalPadding = 14.dp, selected = view.slot == current.slot)
            }
        }
        HorizontalDivider(color = RD.hair)
        val open: (() -> Unit)? = when {
            current.stale -> null
            current.slot == FavoriteSlot.TEAM -> { { onTeam(current.profileName) } }
            else -> { { onDriver(current.key) } }
        }
        Row(
            Modifier.fillMaxWidth().then(if (open != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open profile", onClick = rememberHapticClick(onClick = open)) else Modifier)
                .padding(14.dp).semantics(mergeDescendants = true) {
                    contentDescription = if (current.stale) "${current.title}: ${current.subtitle}"
                    else "${current.title}, ${current.subtitle}, position ${current.position}, ${current.points} points, ${current.wins} wins"
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.width(4.dp).height(56.dp).background(if (current.stale) RD.hair else getTeamColorById(current.teamId)))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(current.title, color = RD.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Caption(current.subtitle, maxLines = 2)
            }
            if (!current.stale) {
                MyGridStat("P${current.position}", "Pos")
                MyGridStat(current.points.orEmpty(), "Pts")
                MyGridStat(current.wins.orEmpty(), "Wins")
            }
        }
        HorizontalDivider(color = RD.hair)
        TextButton(onClick = rememberHapticClick(onClick = onEdit), Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (current.stale) "Choose again" else "Edit favourites", color = RD.ink, fontSize = 13.sp)
        }
    }
}

@Composable
private fun MyGridStat(value: String, label: String) {
    Column(Modifier.padding(start = 14.dp), horizontalAlignment = Alignment.End) {
        Text(value, color = RD.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(label, color = RD.secondary, fontSize = 10.sp)
    }
}

/** Settings → Favourites: summary plus the same three-stage picker for editing any selection at any time. */
@Composable
internal fun FavoritesSettingsSection(viewModel: DashboardViewModel) {
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val drivers by viewModel.driverStandings.collectAsStateWithLifecycle()
    val teams by viewModel.constructorStandings.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    val views = remember(favorites, drivers, teams) { favoriteViews(favorites, drivers, teams) }
    SectionHeader("Favourites")
    RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        FavoriteSlot.entries.forEach { slot ->
            val view = views.firstOrNull { it.slot == slot }
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClickLabel = "Edit ${slot.label.lowercase()}", onClick = rememberHapticClick { editing = true })
                .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(slot.label, Modifier.weight(1f), color = RD.secondary, fontSize = 13.sp)
                Text(view?.let { if (it.stale) "${it.key} (not in this season)" else it.title } ?: "Not set", color = RD.ink, fontSize = 13.sp)
            }
            HorizontalDivider(color = RD.hair)
        }
        TextButton(onClick = rememberHapticClick { editing = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (favorites.isEmpty) "Choose favourites" else "Edit favourites", color = RD.ink, fontSize = 13.sp)
        }
    }
    if (editing) FavoritesPickerSheet(drivers, teams, favorites, firstRun = false,
        onFinish = { viewModel.setFavorites(it); editing = false }, onSkip = { editing = false })
}
