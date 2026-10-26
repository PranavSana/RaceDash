package com.sana.racedash.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*
import java.time.LocalDate

@Composable
fun RaceRatingsScreen(viewModel: RatingsViewModel, onRace: (String) -> Unit, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentYear = maxOf(LocalDate.now().year, state.seasons.maxOrNull() ?: 1950)
    val mode = when { state.period.season != null -> 1; state.period.decade != null -> 2; else -> 0 }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Race ratings", onBack)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    RDLabel("The community grid")
                    RDDisplay("Race ratings", Modifier.padding(vertical = 12.dp), size = 36)
                    Caption("Completed Grands Prix, rated by RaceDash fans.", maxLines = 2)
                }
                item {
                    ScrollablePills(listOf("All time", "Season", "Decade"), mode, { next ->
                        viewModel.select(when (next) {
                            1 -> RatingPeriod(season = state.seasons.firstOrNull() ?: currentYear)
                            2 -> RatingPeriod(decade = currentYear / 10 * 10)
                            else -> RatingPeriod()
                        })
                    })
                }
                if (mode != 0) item {
                    val choices = if (mode == 1) (currentYear downTo 1950).map { it to it.toString() }
                        else (currentYear / 10 * 10 downTo 1950 step 10).map { it to "${it}s" }
                    CommunityChoice(state.period.label, choices.map { it.second }) { index ->
                        val value = choices[index].first
                        viewModel.select(if (mode == 1) RatingPeriod(season = value) else RatingPeriod(decade = value))
                    }
                }
                item {
                    CommunityChoice(state.sort.label, RatingSort.entries.map { it.label }) { viewModel.select(sort = RatingSort.entries[it]) }
                }
                if (state.error != null) item { CommunityError(state.error, viewModel::refresh) }
                if (!state.loading && state.error == null && state.races.isEmpty()) item {
                    RDState("No races here yet", "No community catalog is available for ${state.period.label.lowercase()}. Historical races will appear as they are added.")
                }
                itemsIndexed(state.races, key = { _, race -> race.id }) { index, race ->
                    RDCard(Modifier.fillMaxWidth().clickable(onClick = rememberHapticClick { onRace(race.id) })) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            RDLabel("${index + 1}  /  ${race.season} · ROUND ${race.round}")
                            Text(race.name, color = RD.ink, fontWeight = FontWeight.SemiBold)
                            Caption(race.circuit, maxLines = 2)
                            if (race.ratingCount > 0) RatingStars(race.average) else Caption("Not rated yet")
                            Caption("${race.ratingCount} ratings · ${race.reviewCount} reviews", maxLines = 2)
                        }
                    }
                }
                if (state.loading) item { CommunityLoading() }
                if (state.more && !state.loading) item { PillButton("Load more races", viewModel::more, Modifier.fillMaxWidth(), primary = false) }
            }
        }
    }
}

@Composable
internal fun CommunityChoice(label: String, choices: List<String>, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        PillButton("$label ▾", { expanded = true }, Modifier.fillMaxWidth(), primary = false)
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            choices.forEachIndexed { index, choice ->
                DropdownMenuItem(text = { Text(choice) }, onClick = { expanded = false; onSelect(index) })
            }
        }
    }
}
