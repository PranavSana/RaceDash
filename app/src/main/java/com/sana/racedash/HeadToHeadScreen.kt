package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sana.racedash.community.communityFactory
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.share.HeadToHeadShareCard
import com.sana.racedash.ui.share.SharePreviewDialog
import com.sana.racedash.ui.share.headToHeadShareData
import com.sana.racedash.ui.theme.getTeamColorById

@Composable
fun HeadToHeadScreen(viewModel: DashboardViewModel, onBack: () -> Unit) {
    val h2h: HeadToHeadViewModel = viewModel(factory = communityFactory { HeadToHeadViewModel(viewModel) })
    val state by h2h.state.collectAsStateWithLifecycle()
    val season by h2h.selectedSeason.collectAsStateWithLifecycle()
    val seasons by h2h.seasons.collectAsStateWithLifecycle()
    val selection by h2h.selection.collectAsStateWithLifecycle()
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    HeadToHeadContent(
        seasonYear = season, seasons = seasons, state = state, leftId = selection.first, rightId = selection.second,
        onSeason = h2h::selectSeason, onRetry = h2h::retry, onBack = onBack,
        onPick = { side, id -> (state as? Result.Success)?.let { h2h.pick(it.data, side, id) } },
        // Headshots only exist for the live roster; historical drivers use the initials fallback.
        headshots = { d -> if (season == h2h.activeSeason) d.code?.let { profiles[it]?.headshots }.orEmpty() else emptyList() }
    )
}

/** Stateless so the whole screen can be driven from fixtures. */
@Composable
internal fun HeadToHeadContent(
    seasonYear: Int,
    seasons: List<Int>,
    state: Result<H2HSeason>,
    leftId: String?,
    rightId: String?,
    onSeason: (Int) -> Unit,
    onPick: (H2HSide, String) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    headshots: (H2HDriver) -> List<String> = { emptyList() }
) {
    var picker by rememberSaveable { mutableStateOf(false) }
    val data = (state as? Result.Success)?.data
    val pair = remember(data, leftId, rightId) { data?.let { reconcilePair(it, leftId, rightId) } }
    val comparison = remember(data, pair) {
        val l = pair?.first; val r = pair?.second
        if (data != null && l != null && r != null) compareHeadToHead(data, l, r) else null
    }
    var sharingCard by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = { RDTopBar("Head to head", onBack, onShare = comparison?.let { { sharingCard = true } }, shareLabel = "Share head to head card") },
        containerColor = Color.Transparent
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
            item(key = "season") { SeasonRow(seasonYear) { picker = true } }
            if (data != null && comparison != null) item(key = "selectors") {
                DriverSelectors(data, comparison.left, comparison.right, onPick)
            }
            when {
                state is Result.Loading -> item(key = "state") { RDState("Loading season", "Loading race results for $seasonYear.") }
                state is Result.Error -> item(key = "state") { RDState("Head to head unavailable", state.message, onRetry) }
                data == null || comparison == null -> item(key = "state") {
                    RDState("No comparison yet", "$seasonYear doesn’t have race results for two drivers to compare.")
                }
                else -> comparisonItems(comparison, headshots)
            }
        }
    }
    if (picker) SeasonPicker(seasons, seasonYear, onSeason) { picker = false }
    if (sharingCard) {
        if (comparison != null) {
            SharePreviewDialog(
                fileLabel = "h2h_${comparison.season}_${comparison.left.id}_${comparison.right.id}", onDismiss = { sharingCard = false },
                shareText = "${comparison.left.name} vs ${comparison.right.name} — ${comparison.season} · RaceDash"
            ) { HeadToHeadShareCard(headToHeadShareData(comparison)) }
        } else sharingCard = false
    }
}

/* ───────── season + driver selectors ───────── */

@Composable
private fun SeasonRow(year: Int, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("h2h-season")) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Choose season", onClick = rememberHapticClick(RDHaptic.Tick, onClick)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RDLabel("Season")
            Spacer(Modifier.width(12.dp))
            Text("$year", color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, style = Tabular)
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).size(18.dp), tint = RD.secondary)
        }
        Hairline()
    }
}

@Composable
private fun DriverSelectors(season: H2HSeason, left: H2HDriver, right: H2HDriver, onPick: (H2HSide, String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        // Narrow widths and large text stack the selectors instead of squeezing names into truncation.
        val stacked = maxWidth < 340.dp || LocalDensity.current.fontScale > 1.3f
        val a: @Composable (Modifier) -> Unit = { DriverDropdown("Driver A", left, season.ordered, { onPick(H2HSide.LEFT, it) }, it) }
        val b: @Composable (Modifier) -> Unit = { DriverDropdown("Driver B", right, season.ordered, { onPick(H2HSide.RIGHT, it) }, it) }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { a(Modifier.fillMaxWidth()); b(Modifier.fillMaxWidth()) }
        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { a(Modifier.weight(1f)); b(Modifier.weight(1f)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DriverDropdown(label: String, selected: H2HDriver, drivers: List<H2HDriver>, onSelected: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        Row(
            Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth().heightIn(min = 56.dp)
                .border(1.dp, RD.hair, RD.Shape).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                RDLabel(label)
                Text(selected.name, color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
        }
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            drivers.forEach { driver ->
                DropdownMenuItem(
                    text = { Text(driver.name + (driver.code?.let { " · $it" } ?: ""), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    onClick = rememberHapticClick(RDHaptic.Tick) { onSelected(driver.id); expanded = false }
                )
            }
        }
    }
}

/* ───────── comparison ───────── */

private fun androidx.compose.foundation.lazy.LazyListScope.comparisonItems(c: HeadToHeadComparison, headshots: (H2HDriver) -> List<String>) {
    val l = c.leftStats; val r = c.rightStats
    val ln = c.left.name; val rn = c.right.name
    item(key = "identity") { IdentityHeader(c, headshots) }
    item(key = "championship") {
        Section("Championship") {
            MetricRow("Position", pos(l.position), pos(r.position), betterSide(l.position, r.position, lowerIsBetter = true), ln, rn)
            MetricRow("Points", l.points, r.points, betterPoints(l.points, r.points), ln, rn)
        }
    }
    item(key = "race") {
        Section("Race") {
            MetricRow("Race H2H", c.raceScore?.left?.toString(), c.raceScore?.right?.toString(), c.raceScore?.let { betterSide(it.left, it.right, lowerIsBetter = false) }, ln, rn,
                caption = c.raceScore?.let { "${it.compared} ${if (it.compared == 1) "race" else "races"} compared" })
            MetricRow("Starts", l.starts?.toString(), r.starts?.toString(), null, ln, rn)
            MetricRow("Wins", l.wins?.toString(), r.wins?.toString(), betterSide(l.wins, r.wins, lowerIsBetter = false), ln, rn)
            MetricRow("Podiums", l.podiums?.toString(), r.podiums?.toString(), betterSide(l.podiums, r.podiums, lowerIsBetter = false), ln, rn)
            MetricRow("Best finish", pos(l.bestFinish), pos(r.bestFinish), betterSide(l.bestFinish, r.bestFinish, lowerIsBetter = true), ln, rn)
            MetricRow("Average finish", dec(l.averageFinish), dec(r.averageFinish), betterSide(l.averageFinish, r.averageFinish, lowerIsBetter = true), ln, rn)
            MetricRow("Average grid", dec(l.averageGrid), dec(r.averageGrid), betterSide(l.averageGrid, r.averageGrid, lowerIsBetter = true), ln, rn)
            MetricRow("DNFs", l.dnfs?.toString(), r.dnfs?.toString(), betterSide(l.dnfs, r.dnfs, lowerIsBetter = true), ln, rn)
        }
    }
    item(key = "qualifying") {
        Section("Qualifying") {
            if (c.qualifyingUnavailable) {
                Text("Qualifying results aren’t available for the ${c.season} season.", color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp).testTag("h2h-qualifying-unavailable"))
            } else {
                MetricRow("Qualifying H2H", c.qualifyingScore?.left?.toString(), c.qualifyingScore?.right?.toString(),
                    c.qualifyingScore?.let { betterSide(it.left, it.right, lowerIsBetter = false) }, ln, rn,
                    caption = c.qualifyingScore?.let { "${it.compared} ${if (it.compared == 1) "session" else "sessions"} compared" })
                MetricRow("Poles", l.poles?.toString(), r.poles?.toString(), betterSide(l.poles, r.poles, lowerIsBetter = false), ln, rn)
            }
        }
    }
    item(key = "rounds-header") { RoundsHeader(c) }
    if (c.rounds.isEmpty()) item(key = "rounds-empty") {
        Text("No race results for these drivers yet.", color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
    } else items(c.rounds, key = { "round-${it.round}" }) { RoundRow(it, c.left, c.right) }
}

@Composable
private fun IdentityHeader(c: HeadToHeadComparison, headshots: (H2HDriver) -> List<String>) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.Top) {
        Identity(c.left, headshots(c.left), Alignment.Start, TextAlign.Start, Modifier.weight(1f))
        Text("VS", color = RD.tertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 20.dp).clearAndSetSemantics { })
        Identity(c.right, headshots(c.right), Alignment.End, TextAlign.End, Modifier.weight(1f))
    }
}

@Composable
private fun Identity(driver: H2HDriver, urls: List<String>, align: Alignment.Horizontal, textAlign: TextAlign, modifier: Modifier) {
    val color = getTeamColorById(driver.team.orEmpty())
    val team = driver.team?.takeIf { it.isNotBlank() }?.let { ConstructorBrand.resolve(it).displayName }
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = driver.name + (team?.let { ", $it" } ?: "") }, horizontalAlignment = align) {
        // Without photos (historical seasons) the large code already identifies the driver; no repeated fallback tile.
        if (urls.isNotEmpty()) RDPortrait(urls, displayCode(driver), color, Modifier.size(56.dp).clearAndSetSemantics { })
        Text(displayCode(driver), color = color, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = if (urls.isNotEmpty()) 8.dp else 0.dp).clearAndSetSemantics { })
        Text(driver.name, color = RD.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, textAlign = textAlign, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
        team?.let { Text(it, color = RD.secondary, fontSize = 11.sp, textAlign = textAlign, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { }) }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp).testTag("h2h-section-$title")) {
        RDLabel(title, Modifier.padding(bottom = 4.dp).semantics { heading() })
        Hairline()
        content()
    }
}

/** One spoken line per row: label, both values (or "unavailable") and who is ahead. */
@Composable
private fun MetricRow(label: String, left: String?, right: String?, better: H2HSide?, leftName: String, rightName: String, caption: String? = null) {
    val spoken = buildString {
        append(label); if (caption != null) append(", $caption"); append(". ")
        append("$leftName ${left ?: "unavailable"}. $rightName ${right ?: "unavailable"}.")
        better?.let { append(" ${if (it == H2HSide.LEFT) leftName else rightName} is ahead.") }
    }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = spoken }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), Alignment.CenterStart) { Value(left, better == H2HSide.LEFT) }
            Column(Modifier.weight(1.5f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = RD.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                caption?.let { Text(it, color = RD.tertiary, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 2) }
            }
            Box(Modifier.weight(1f), Alignment.CenterEnd) { Value(right, better == H2HSide.RIGHT) }
        }
        Hairline()
    }
}

/** The leading side is heavier and red; ties, unavailable values and the trailing side stay neutral (color is never the only cue). */
@Composable
private fun Value(text: String?, leads: Boolean) {
    when {
        text == null -> Text("—", color = RD.tertiary, fontSize = 15.sp, style = Tabular)
        leads -> Text(text, color = if (RD.dark) RD.RedHi else RD.Red, fontSize = 16.sp, fontWeight = FontWeight.Bold, style = Tabular)
        else -> Text(text, color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, style = Tabular)
    }
}

/* ───────── round by round ───────── */

@Composable
private fun RoundsHeader(c: HeadToHeadComparison) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            RDLabel("Round by round", Modifier.weight(1f).padding(bottom = 4.dp).semantics { heading() })
            listOf(c.left, c.right).forEach { d ->
                Text(displayCode(d), color = getTeamColorById(d.team.orEmpty()), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End, modifier = Modifier.width(RESULT_WIDTH).padding(bottom = 4.dp).clearAndSetSemantics { })
            }
        }
        Hairline()
    }
}

private val RESULT_WIDTH = 52.dp

@Composable
private fun RoundRow(round: H2HRound, left: H2HDriver, right: H2HDriver) {
    fun say(e: H2HEntry?) = when (e?.outcome) {
        null -> "no result"
        H2HOutcome.CLASSIFIED -> e.classifiedPosition?.let { "P$it" } ?: "no result"
        H2HOutcome.RETIRED -> "did not finish"
        H2HOutcome.NOT_CLASSIFIED -> "not classified"
        H2HOutcome.DISQUALIFIED -> "disqualified"
        H2HOutcome.DID_NOT_START -> "did not start"
    }
    val spoken = "Round ${round.round}, ${round.name}. ${left.name} ${say(round.left)}. ${right.name} ${say(round.right)}." +
        (round.winner?.let { " ${if (it == H2HSide.LEFT) left.name else right.name} is ahead." } ?: "")
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = spoken }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Text("R${round.round}", color = RD.tertiary, fontSize = 12.sp, fontWeight = FontWeight.Medium, style = Tabular, modifier = Modifier.widthIn(min = 32.dp))
            Text("${round.flag} ${round.name}", color = RD.ink, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.width(RESULT_WIDTH), Alignment.CenterEnd) { Value(finishLabel(round.left), round.winner == H2HSide.LEFT) }
            Box(Modifier.width(RESULT_WIDTH), Alignment.CenterEnd) { Value(finishLabel(round.right), round.winner == H2HSide.RIGHT) }
        }
        Hairline()
    }
}

/* ───────── small helpers ───────── */

@Composable
private fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(RD.hair))

private val Tabular = TextStyle(fontFeatureSettings = "tnum")
private fun pos(v: Int?) = v?.let { "P$it" }
private fun dec(v: Double?) = v?.let { "%.1f".format(it) }
private fun displayCode(d: H2HDriver) = d.code ?: d.name.substringAfterLast(' ').take(3).uppercase()

internal fun finishLabel(e: H2HEntry?): String? = when (e?.outcome) {
    null -> null
    H2HOutcome.CLASSIFIED -> e.classifiedPosition?.let { "P$it" }
    H2HOutcome.RETIRED -> "DNF"
    H2HOutcome.NOT_CLASSIFIED -> "NC"
    H2HOutcome.DISQUALIFIED -> "DSQ"
    H2HOutcome.DID_NOT_START -> "DNS"
}
