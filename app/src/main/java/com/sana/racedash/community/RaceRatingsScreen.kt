package com.sana.racedash.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RaceRatingsScreen(viewModel: RatingsViewModel, onRace: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tracking = LocalTracking.current
    val ranks = rankingSlots(state.races) { tracking?.obscured(it) == true }
    val currentYear = state.seasons.firstOrNull()
    val mode = when { state.period.season != null -> 1; state.period.decade != null -> 2; else -> 0 }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp)
            ) {
                item {
                    RDDisplay("Race ratings", Modifier.padding(top = 4.dp, bottom = 8.dp), size = 36)
                    Caption("Completed Grands Prix, rated by fans. Open a race to join the discussion.", maxLines = Int.MAX_VALUE)
                }
                if (tracking?.unknownShield == true) item("ratings-shield-notice") {
                    CommunityUnknownSpoilers()
                }
                item {
                    CommunityPeriodTabs(mode) { next ->
                        viewModel.select(when (next) {
                            1 -> RatingPeriod(season = currentYear)
                            2 -> RatingPeriod(decade = currentYear?.let { it / 10 * 10 })
                            else -> RatingPeriod()
                        })
                    }
                }

                item {
                    // Period value and sort sit side by side when they fit, and wrap under large text.
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (mode != 0) {
                            val choices = if (mode == 1) state.seasons.map { it to it.toString() }
                                else state.seasons.map { it / 10 * 10 }.distinct().map { it to "${it}s" }
                            CommunityChoice(state.period.label, choices.map { it.second }, choices.indexOfFirst { it.second == state.period.label },
                                if (mode == 1) "Season" else "Decade") { index ->
                                val value = choices[index].first
                                viewModel.select(if (mode == 1) RatingPeriod(season = value) else RatingPeriod(decade = value))
                            }
                        }
                        CommunityChoice(state.sort.label, RatingSort.entries.map { it.label }, state.sort.ordinal, "Sort races") { viewModel.select(sort = RatingSort.entries[it]) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (state.error != null) item { CommunityError(state.error, viewModel::refresh) }
                if (!state.loading && state.error == null && state.races.isEmpty()) item {
                    Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No races here yet", color = RD.ink, style = MaterialTheme.typography.titleLarge)
                        Caption("No Community rankings are available for ${state.period.label.lowercase()}. Try another period.", maxLines = Int.MAX_VALUE)
                    }
                }
                items(ranks, key = { it.key }, contentType = { "ranking" }) { slot ->
                    RankingSlotRow(slot, onRace = onRace)
                }
                if (state.loading) item { CommunityLoading() }
                if (state.more && !state.loading) item { PillButton("Load more races", viewModel::more, Modifier.fillMaxWidth().padding(top = 12.dp), primary = false) }
            }
        }
    }
}

@Composable
internal fun RankingSlotRow(slot: RankingSlot, compact: Boolean = false, onRace: (String) -> Unit) {
    val race = slot.race
    if (race == null) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = RD.hair)
            Text("#${slot.rank} · Hidden by your spoiler shield",
                Modifier.padding(vertical = if (compact) 10.dp else 16.dp),
                color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
        }
    } else RankingRow(slot.rank, race, compact) { onRace(race.id) }
}

/** Underlined period tabs keep secondary choices separate from the ranking itself. */
@Composable
internal fun CommunityPeriodTabs(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).selectableGroup()) {
        listOf("All time", "Season", "Decade").forEachIndexed { index, label ->
            val active = index == selected
            val ink by animateColorAsState(if (active) RD.ink else RD.secondary, tween(180), label = "period")
            Column(Modifier.weight(1f).selectable(selected = active, role = Role.Tab,
                onClick = rememberHapticSelect(active) { onSelect(index) })) {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 12.dp), Alignment.Center) {
                    Text(label, color = ink, style = MaterialTheme.typography.titleSmall)
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (active) MaterialTheme.colorScheme.primary else RD.hair))
            }
        }
    }
}

/** Keep the rank and score scannable while the race name and counts can wrap independently. */
@Composable
internal fun RankingRow(rank: Int, race: CommunityRace, compact: Boolean = false, onClick: () -> Unit) {
    val click = rememberHapticClick(onClick = onClick)
    Column(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = rankingDescription(rank, race)
        role = Role.Button
        onClick("Open race Community") { click(); true }
    }.clickable(onClick = click)) {
        HorizontalDivider(color = RD.hair)
        Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 10.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(rank.toString().padStart(2, '0'), Modifier.widthIn(min = 28.dp), color = RD.secondary,
                style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(race.name, Modifier.weight(1f), color = RD.ink, style = MaterialTheme.typography.titleLarge)
                    if (race.ratingCount > 0) CommunityScore(race.average)
                    else Text("—", color = RD.secondary, style = MaterialTheme.typography.headlineSmall)
                }
                val ratings = communityCount(race.ratingCount, "rating")
                if (compact) {
                    Caption("${race.circuit} · $ratings", maxLines = Int.MAX_VALUE)
                } else {
                    Caption("${race.season} · ${race.circuit}", maxLines = Int.MAX_VALUE)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Caption("$ratings · ${communityCount(race.reviewCount, "review")}",
                            Modifier.weight(1f), maxLines = Int.MAX_VALUE)
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(16.dp), tint = RD.secondary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CommunityChoice(label: String, choices: List<String>, selected: Int, description: String, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = rememberHapticClick { expanded = true },
            modifier = Modifier.heightIn(min = 48.dp).semantics {
                contentDescription = "$description, $label"
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            }, contentPadding = PaddingValues(horizontal = 8.dp), colors = ButtonDefaults.textButtonColors(contentColor = RD.ink)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            choices.forEachIndexed { index, choice ->
                DropdownMenuItem(text = { Text(choice) }, modifier = Modifier.semantics { this.selected = index == selected; role = Role.RadioButton },
                    trailingIcon = { if (index == selected) Icon(Icons.Outlined.Check, null, tint = RD.ink) },
                    onClick = { expanded = false; onSelect(index) })
            }
        }
    }
}
