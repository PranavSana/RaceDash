package com.sana.racedash.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RaceRatingsScreen(viewModel: RatingsViewModel, onRace: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentYear = state.seasons.firstOrNull()
    val mode = when { state.period.season != null -> 1; state.period.decade != null -> 2; else -> 0 }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Community")
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp)
            ) {
                item {
                    RDLabel("The community grid")
                    RDDisplay("Community", Modifier.padding(vertical = 12.dp), size = 36)
                    Caption("Completed Grands Prix, rated by RaceDash fans.", maxLines = 2)
                }
                item {
                    ScrollablePills(listOf("All time", "Season", "Decade"), mode, { next ->
                        viewModel.select(when (next) {
                            1 -> RatingPeriod(season = currentYear)
                            2 -> RatingPeriod(decade = currentYear?.let { it / 10 * 10 })
                            else -> RatingPeriod()
                        })
                    }, Modifier.padding(top = 12.dp))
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
                    Caption(rankingCaption(state.period, state.sort), Modifier.padding(top = 8.dp), maxLines = 2)
                }
                if (state.error != null) item { CommunityError(state.error, viewModel::refresh) }
                if (!state.loading && state.error == null && state.races.isEmpty()) item {
                    RDState("No races here yet", "No community catalog is available for ${state.period.label.lowercase()}. Historical races will appear as they are added.")
                }
                itemsIndexed(state.races, key = { _, race -> race.id }) { index, race -> RankingRow(index + 1, race) { onRace(race.id) } }
                if (state.loading) item { CommunityLoading() }
                if (state.more && !state.loading) item { PillButton("Load more races", viewModel::more, Modifier.fillMaxWidth().padding(top = 12.dp), primary = false) }
            }
        }
    }
}

/** One compact row per race: rank, race and metadata on the left, the average on the right. Hairlines, no cards. */
@Composable
internal fun RankingRow(rank: Int, race: CommunityRace, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = rankingDescription(rank, race) }
        .clickable(role = Role.Button, onClickLabel = "Open race Community", onClick = rememberHapticClick(onClick = onClick))) {
        HorizontalDivider(color = RD.hair)
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$rank", Modifier.widthIn(min = 36.dp).padding(end = 8.dp), color = RD.secondary, fontSize = 18.sp, fontWeight = FontWeight.Medium, softWrap = false)
            Column(Modifier.weight(1f)) {
                Text(race.name, color = RD.ink, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Caption(rankingMeta(race), maxLines = 2)
                Caption(rankingActivity(race), maxLines = 2)
            }
            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (race.ratingCount > 0) {
                    Icon(Icons.Filled.Star, null, Modifier.size(14.dp), tint = RD.Red)
                    Text(starsLabel(race.average), Modifier.padding(start = 3.dp), color = RD.ink, fontSize = 22.sp, fontWeight = FontWeight.Medium, softWrap = false)
                } else Text("—", color = RD.tertiary, fontSize = 22.sp)
            }
        }
    }
}

/** Pill-opened menu; the selected option is a check plus a selected radio state, never colour alone. */
@Composable
internal fun CommunityChoice(label: String, choices: List<String>, selected: Int, description: String, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        PillButton("$label ▾", { expanded = true }, Modifier.semantics { contentDescription = "$description, $label" }, primary = false)
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            choices.forEachIndexed { index, choice ->
                DropdownMenuItem(text = { Text(choice) }, modifier = Modifier.semantics { this.selected = index == selected; role = Role.RadioButton },
                    trailingIcon = { if (index == selected) Icon(Icons.Outlined.Check, null, tint = RD.ink) },
                    onClick = { expanded = false; onSelect(index) })
            }
        }
    }
}
