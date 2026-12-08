package com.sana.racedash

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.DriverProfile
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.getTeamColorById

/** Keeps a half-finished selection across rotation (blank string = unset). */
internal val FavoritesSaver = androidx.compose.runtime.saveable.listSaver<Favorites, String>(
    save = { listOf(it.driver1.orEmpty(), it.driver2.orEmpty(), it.team.orEmpty()) },
    restore = { Favorites(it[0].ifBlank { null }, it[1].ifBlank { null }, it[2].ifBlank { null }) }
)

internal data class PickOption(val key: String, val title: String, val detail: String, val color: Color)

private val driverCodePattern = Regex("[A-Z]{3}")

/** Use published codes that the profile callable can validate, with the bundled grid for offline use. */
internal fun driverOptions(drivers: List<DashboardStanding>): List<PickOption> =
    drivers.sortedBy { it.position }
        .filter { driverCodePattern.matches(it.driverCode) }
        .distinctBy { it.driverCode }
        .map { PickOption(it.driverCode, "${it.firstName} ${it.lastName}".trim(), it.constructorName, getTeamColorById(it.constructorId)) }
        .ifEmpty { get2026Drivers().map { PickOption(it.code, "${it.firstName} ${it.lastName}", it.team, it.teamColor) } }

internal fun teamOptions(teams: List<ConstructorStanding>): List<PickOption> =
    if (teams.isNotEmpty()) teams.sortedBy { it.position }.map { PickOption(mapConstructorId(it.teamName), ConstructorBrand.resolve(it.teamName).displayName, "Constructor", getTeamColorById(mapConstructorId(it.teamName))) }
    else ConstructorBrand.current.map { PickOption(it.id, it.displayName, "Constructor", it.color) }

/**
 * Three-stage picker: favourite driver → second driver → favourite team, each optional, with Skip/Cancel and Done.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoritesPickerSheet(
    drivers: List<DashboardStanding>, teams: List<ConstructorStanding>, initial: Favorites, sharing: Boolean,
    profiles: Map<String, DriverProfile>, onFinish: (Favorites) -> Unit, onSkip: () -> Unit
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
    val visibleOptions = if (chosen != null && options.none { it.key == chosen }) {
        listOf(PickOption(chosen, chosen, "Saved favourite", RD.hair)) + options
    } else options
    ModalBottomSheet(onDismissRequest = onSkip, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RDLabel("Step ${stage + 1} of 3", Modifier.weight(1f))
                TextButton(onClick = rememberHapticClick(onClick = onSkip), Modifier.heightIn(min = 48.dp)) { Text("Cancel", color = RD.secondary) }
            }
            Text(when (slot) { FavoriteSlot.DRIVER_1 -> "Who's your favourite driver?"; FavoriteSlot.DRIVER_2 -> "Add a second driver"; FavoriteSlot.TEAM -> "And your favourite team?" },
                Modifier.semantics { heading() }, color = RD.ink, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            Caption(if (sharing) "These choices go public when you save your fan profile." else "These choices stay on this device.", Modifier.padding(top = 4.dp, bottom = 8.dp), maxLines = Int.MAX_VALUE)
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 380.dp).selectableGroup().testTag("favourites-picker-list")) {
                items(visibleOptions, key = { slot.name + it.key }) { option ->
                    val selected = option.key == chosen
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(selected, role = Role.RadioButton, onClick = { draft = when (slot) {
                                FavoriteSlot.DRIVER_1 -> draft.copy(driver1 = if (selected) null else option.key,
                                    driver2 = draft.driver2.takeUnless { it == option.key })
                                FavoriteSlot.DRIVER_2 -> draft.copy(driver2 = if (selected) null else option.key)
                                FavoriteSlot.TEAM -> draft.copy(team = if (selected) null else option.key)
                            } })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (slot == FavoriteSlot.TEAM) {
                            TeamLogo(ConstructorBrand.resolve(option.key), Modifier.size(40.dp).padding(4.dp))
                        } else {
                            val profile = profiles[option.key]
                            val headshots = remember(profile) { profile?.headshots.orEmpty() }
                            DriverAvatar(headshots, option.key, option.color, 40.dp, Modifier.clearAndSetSemantics {})
                        }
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
