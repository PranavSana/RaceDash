package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.CircuitPaths
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.share.SeasonRecapShareCard
import com.sana.racedash.ui.share.SharePreviewDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class FanSeasonSummary(val season: Int, val progress: TrackingProgress, val viewings: Int, val modes: Map<ViewingMode, Int>)

internal fun fanSeasonSummary(snapshot: TrackingSnapshot, season: Int, completed: List<String>): FanSeasonSummary {
    val eligible = completed.toSet()
    val records = snapshot.viewings.filter { it.raceId in eligible }
    return FanSeasonSummary(season, snapshot.progress(eligible), records.size,
        records.mapNotNull(Viewing::mode).groupingBy { it }.eachCount())
}

@Composable
internal fun FanSeasonRecapScreen(onBack: () -> Unit, onDiary: () -> Unit) {
    val tracking = LocalTracking.current
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var preview by rememberSaveable { mutableStateOf(false) }
    val data = tracking?.snapshot
    val years = remember(data) { data?.byRace?.keys?.mapNotNull { RaceIdentity.parse(it)?.season }?.distinct()?.sortedDescending().orEmpty() }
    val year = selected?.takeIf { it in years } ?: years.firstOrNull()
    val seasons = tracking?.model?.seasons?.collectAsStateWithLifecycle()?.value.orEmpty()
    val season = year?.let(seasons::get)
    LaunchedEffect(year, tracking?.model) { if (year != null) tracking?.model?.loadSeason(year) }
    val summary = if (data != null && year != null && season is CommunityLoad.Ready && !season.fromCache) {
        fanSeasonSummary(data, year, season.value.map(TrackingRace::id))
    } else null
    val context = LocalContext.current.applicationContext
    // Choose from the completed season, independently of the viewer’s viewing history.
    val outline by key(year) {
        produceState<String?>(null, season) {
            val races = (season as? CommunityLoad.Ready)?.value ?: return@produceState
            value = withContext(Dispatchers.IO) {
                val layouts = runCatching { CircuitPaths.load(context) }.getOrDefault(emptyMap())
                races.firstNotNullOfOrNull { it.artworkKey?.takeIf { artwork -> artwork in layouts } }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Season in review", onBack)
        TrackingList {
            if (tracking?.account?.uid == null && tracking?.account?.loading == false) item {
                TextButton(onClick = tracking.signIn, modifier = Modifier.heightIn(min = 48.dp)) { Text("Sign in") }
            } else if (data == null) item {
                CommunityLoading()
            } else if (years.isEmpty()) item {
                RDState("No season to share yet", "Log a Grand Prix to start your retrospective.")
                TextButton(onClick = onDiary, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open Diary") }
            } else {
                if (years.size > 1) item("season-selection") {
                    ScrollablePills(years.map(Int::toString), years.indexOf(year), { selected = years[it]; preview = false })
                }
                if (summary != null && summary.progress.completed > 0) {
                    item("recap-preview") {
                        RDCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        RDDisplay(summary.season.toString(), size = 44)
                                        Caption(communityCount(summary.viewings.toLong(), "viewing"), maxLines = Int.MAX_VALUE)
                                    }
                                    if (LocalDensity.current.fontScale <= 1.4f) {
                                        CommunityCircuitPanel(outline, summary.season, Modifier.size(120.dp, 72.dp))
                                    }
                                }
                                ProgressMeter(summary.progress)
                            }
                        }
                    }
                    items(summary.modes.entries.sortedBy { it.key.ordinal }, key = { it.key.name }) { (mode, count) ->
                        Caption("${mode.label} · ${communityCount(count.toLong(), "viewing")}", maxLines = Int.MAX_VALUE)
                    }
                    item("share-recap") {
                        Caption("The card includes totals and viewing modes. Your diary entries, dates and notes stay private.", maxLines = Int.MAX_VALUE)
                        Spacer(Modifier.height(8.dp))
                        PillButton("Preview share card", { preview = true }, Modifier.fillMaxWidth(), primary = false)
                    }
                } else if (season is CommunityLoad.Failed || season is CommunityLoad.Ready) item("recap-error") {
                    CommunityError("Connect to load completed Grands Prix for $year.") { year?.let { tracking.model.loadSeason(it, retry = true) } }
                } else item { CommunityLoading() }
            }
        }
    }
    if (preview && summary != null) {
        SharePreviewDialog(fileLabel = "racedash_fan_season_${summary.season}", onDismiss = { preview = false }, fitCardWidth = true) {
            SeasonRecapShareCard(summary.season, summary.progress.watched, summary.progress.completed, summary.viewings,
                summary.modes.entries.sortedBy { it.key.ordinal }.map { it.key.label to it.value }, outline)
        }
    }
}
