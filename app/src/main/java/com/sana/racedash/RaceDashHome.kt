package com.sana.racedash

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.DriverProfile
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.Result
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.getTeamColorById
import kotlinx.coroutines.delay
import java.time.*
import java.time.format.DateTimeFormatter

internal fun nextHomeRace(races: List<Race>, now: LocalDateTime): Race? =
    races.sortedBy { it.raceDateTime }.firstOrNull { it.status != SessionStatus.CANCELLED && it.status != SessionStatus.COMPLETED && it.raceDateTime.plusHours(3).isAfter(now) }
        ?: races.filter { it.status != SessionStatus.CANCELLED }.maxByOrNull { it.raceDateTime }

internal fun nextHomeSession(race: Race, now: LocalDateTime): Session? =
    race.sessions.sortedBy { it.dateTime }.firstOrNull { it.statusAt(now) != SessionStatus.CANCELLED && it.statusAt(now) != SessionStatus.COMPLETED }

@Composable
fun RaceDashHome(viewModel: DashboardViewModel, onRace: (Int) -> Unit, onDrivers: () -> Unit, onTeams: () -> Unit,
                 onDriver: (String) -> Unit, onTeam: (String) -> Unit, onCompare: () -> Unit, onAwards: () -> Unit,
                 discovery: HistoricalDiscoveryViewModel? = null, onHistoricRace: (String) -> Unit = {},
                 onSeasonForm: () -> Unit = {}, onWidgets: () -> Unit = {}) {
    val online = rememberRDOnline()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val calendar by viewModel.calendarResult.collectAsStateWithLifecycle()
    val drivers by viewModel.driverStandings.collectAsStateWithLifecycle()
    val driverState by viewModel.standingsResult.collectAsStateWithLifecycle()
    val constructors by viewModel.constructorStandings.collectAsStateWithLifecycle()
    val constructorState by viewModel.constructorStandingsResult.collectAsStateWithLifecycle()
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    val results by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val local by viewModel.useLocalTime.collectAsStateWithLifecycle()
    val updated by viewModel.lastUpdated.collectAsStateWithLifecycle()
    val publishedDriverPoints = remember(driverState) {
        (driverState as? Result.Success)?.data?.associate { it.driverCode to it.points }.orEmpty()
    }
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val favoritesPrompted by viewModel.favoritesPrompted.collectAsStateWithLifecycle()
    // First run asks once, and only when real standings are on screen; any answer (Finish, Skip, swipe away) is remembered.
    val standingsReady = drivers.isNotEmpty() && constructors.isNotEmpty()
    var favoritesEditor by rememberSaveable { mutableStateOf(false) }
    var firstRunShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(standingsReady, favoritesPrompted, favorites) {
        if (!firstRunShown && shouldPromptFavorites(favoritesPrompted, favorites, standingsReady)) { firstRunShown = true; favoritesEditor = true }
    }
    if (favoritesEditor) FavoritesPickerSheet(drivers, constructors, favorites, firstRun = !favoritesPrompted && favorites.isEmpty,
        onFinish = { viewModel.setFavorites(it); favoritesEditor = false },
        onSkip = { if (!favoritesPrompted) viewModel.skipFavorites(); favoritesEditor = false })
    val race = nextHomeRace(races, LocalDateTime.now())
    Column(Modifier.fillMaxSize()) {
        RDTopBar(race?.let { "${it.name} ${it.raceDateTime.year}" } ?: "RaceDash")
        if (race == null) {
            Column(Modifier.padding(horizontal = ScreenPadding)) {
                when (val state = calendar) {
                    is Result.Error -> CalendarState("Couldn't load the calendar", "${state.message}\nUpdates reconnect automatically.")
                    is Result.Success -> when {
                        state.data.isEmpty() -> CalendarState("Calendar not published", "The season calendar will appear when it is available.")
                        races.isEmpty() -> CalendarState("Loading the season", "Preparing the race calendar…", loading = true)
                        else -> CalendarState("No race weekend available", "No non-cancelled rounds are available in this calendar.")
                    }
                    else -> CalendarState("Loading the season", "Connecting to RaceDash…", loading = true)
                }
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
            if (!online) item(key = "offline", contentType = "state") {
                Text("Offline · showing saved data", Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp), color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
            }
            item(key = "hero") { HomeHero(race) }
            item(key = "countdown") { HomeCountdown(race, local, onRace) }
            item(key = "weekend") {
                SectionHeader("Weekend schedule", onClick = { onRace(race.id) })
                RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    HomeSchedule(race, local) { onRace(race.id) }
                }
            }
            item(key = "leaders") {
                SectionHeader("Championship", onClick = onDrivers)
                if (drivers.isEmpty() && constructors.isEmpty()) Column(Modifier.padding(horizontal = ScreenPadding)) {
                    when {
                        driverState is Result.Error || constructorState is Result.Error -> CalendarState("Championship unavailable", "Updates reconnect automatically.")
                        driverState is Result.Loading || constructorState is Result.Loading -> CalendarState("Loading championship", "Waiting for the latest standings.", loading = true)
                        else -> CalendarState("Standings not published", "Championship leaders appear after standings are published.")
                    }
                } else HomeChampionship(drivers, constructors, profiles, onDriver, onTeams, publishedDriverPoints)
            }
            // Favourites: compact, between Championship and Last race so the upcoming race keeps the top of Home.
            item(key = "my-grid") { HomeMyGrid(favorites, drivers, constructors, { favoritesEditor = true },
                { code -> onDriver(code) }, { team -> onTeam(team) }) }
            val last = races.filter { results[it.round]?.raceResults?.isNotEmpty() == true }.maxByOrNull { it.round }
            if (last != null) item(key = "last") {
                SectionHeader("Last race", onClick = { onRace(last.id) })
                RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open race results", onClick = rememberHapticClick { onRace(last.id) })) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        RDCircuit(last.circuitName, Modifier.size(64.dp).clearAndSetSemantics {})
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            RDLabel("Round ${last.round} · ${last.city}")
                            Text("${results[last.round]?.raceResults?.firstOrNull { it.position == 1 }?.driverName ?: "Race complete"}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = RD.ink, modifier = Modifier.padding(vertical = 6.dp))
                            Caption(last.name, maxLines = 2)
                        }
                    }
                    RDFooter("${last.shortName} · Full results  →")
                }
            }
            item(key = "explore") {
                SectionHeader("Explore")
                HomeExploreRow(onCompare, onAwards, onSeasonForm, onWidgets)
                if (discovery != null) {
                    val day by discovery.day.collectAsStateWithLifecycle()
                    day?.takeIf { it.items.isNotEmpty() }?.let { HistoryEntryRow(it, { discovery.open(DiscoverySheet.Moment) }, Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) }
                }
                DataFreshness(updated)
            }
        }
    }
    if (discovery != null) HistoricalDiscoveryHost(discovery, onHistoricRace)
}

@Composable internal fun HomeHero(race: Race) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(race.id) { while (true) { now = LocalDateTime.now(); delay(30_000) } }
    val next = nextHomeSession(race, now)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RDLabel("Round ${race.round} · ${race.flagEmoji} ${race.city}, ${race.country}", Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        RDDisplay(race.shortName, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), size = 40, centered = true)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(RD.Red, RoundedCornerShape(50)))
            Spacer(Modifier.width(7.dp))
            Text((next?.let { "${if (it.statusAt(now) == SessionStatus.LIVE) "Live" else "Up next"} — ${it.name}" } ?: "Weekend complete") + if (race.isSprintWeekend) " · Sprint weekend" else "", color = RD.secondary, fontSize = 12.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
        }
        RDCircuit(race.circuitName, Modifier.fillMaxWidth().height(176.dp).clearAndSetSemantics {}, hero = true)
    }
}

@Composable internal fun HomeCountdown(race: Race, local: Boolean, onRace: (Int) -> Unit) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(race.id) { while (true) { now = LocalDateTime.now(); delay(30_000) } }
    val unitColor = RD.secondary
    val remaining = Duration.between(now, race.raceDateTime).toMinutes().coerceAtLeast(0)
    val displayTime = if (local || race.gmtOffsetSeconds == null) race.raceDateTime else race.raceDateTime.toTrackTime(race.gmtOffsetSeconds)
    RDCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(role = Role.Button, onClickLabel = "Open race weekend", onClick = rememberHapticClick { onRace(race.id) })) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { RDLabel(if (remaining > 0) "Lights out in" else if (race.status == SessionStatus.COMPLETED) "Race complete" else "Race weekend"); Icon(Icons.Outlined.Flag, null, Modifier.size(24.dp), tint = RD.ink) }
            Spacer(Modifier.height(10.dp))
            if (remaining > 0) BoxWithConstraints {
            val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            val valueSize = (maxWidth.value / (6.2f * scale)).coerceIn(24f, 42f)
            Text(buildAnnotatedString {
                fun part(value: Long, unit: String) { withStyle(SpanStyle(fontSize = valueSize.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1).sp)) { append(value.toString()) }; withStyle(SpanStyle(fontSize = (valueSize * .4f).sp, color = unitColor)) { append(unit) }; append(" ") }
                part(remaining / 1440, "d"); part(remaining / 60 % 24, "h"); part(remaining % 60, "m")
            }, color = RD.ink, lineHeight = (valueSize * 1.1f).sp, fontSize = valueSize.sp)
            } else Text(when (race.status) {
                SessionStatus.COMPLETED -> "View race results"
                SessionStatus.CANCELLED -> "Race cancelled"
                SessionStatus.LIVE -> "Race in progress"
                else -> "Scheduled start reached"
            }, color = RD.ink, style = MaterialTheme.typography.headlineSmall)
        }
        RDFooter("Race · ${displayTime.format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm"))} ${if (local || race.gmtOffsetSeconds == null) "your time" else "track time"}${if (race.laps > 0) " · ${race.laps} laps" else ""}")
    }
}

@Composable fun RDFooter(text: String) {
    Column(Modifier.fillMaxWidth().background(RD.ink.copy(alpha = .035f))) { HorizontalDivider(color = RD.hair); Text(text, color = RD.secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) }
}

@Composable fun HomeSchedule(race: Race, local: Boolean, onClick: () -> Unit) {
    val now = LocalDateTime.now(); val next = nextHomeSession(race, now)
    race.sessions.sortedBy { it.dateTime }.forEachIndexed { index, s ->
        val date = if (local || race.gmtOffsetSeconds == null) s.dateTime else s.dateTime.toTrackTime(race.gmtOffsetSeconds)
        if (index > 0) HorizontalDivider(color = RD.hair)
        val status = when { s.statusAt(now) == SessionStatus.LIVE -> "Live"; s == next -> "Next"; s.statusAt(now) == SessionStatus.COMPLETED -> "Done"; s.statusAt(now) == SessionStatus.CANCELLED -> "Cancelled"; else -> date.format(DateTimeFormatter.ofPattern("d MMM")) }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth / LocalDensity.current.fontScale < 300.dp
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open weekend schedule", onClick = rememberHapticClick(onClick = onClick))
                .heightIn(min = 64.dp).then(if (s == next) Modifier.drawBehind { drawLine(RD.Red, androidx.compose.ui.geometry.Offset(0f, 10.dp.toPx()), androidx.compose.ui.geometry.Offset(0f, size.height - 10.dp.toPx()), 2.dp.toPx()) } else Modifier)
                .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.widthIn(min = 40.dp)) { Text(date.format(DateTimeFormatter.ofPattern("EEE")).uppercase(), style = MaterialTheme.typography.bodySmall, color = RD.secondary); Text("${date.dayOfMonth}", style = MaterialTheme.typography.headlineSmall, color = RD.ink) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(s.name, color = RD.ink, style = MaterialTheme.typography.titleSmall)
                    Text("${date.format(DateTimeFormatter.ofPattern("HH:mm"))} · ${if (local || race.gmtOffsetSeconds == null) "your time" else "track time"}", color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                    if (compact) Text(status, Modifier.padding(top = 4.dp), color = RD.ink, style = MaterialTheme.typography.labelLarge)
                }
                if (!compact) StatusPill(status, highlighted = s == next)
            }
        }
    }
}

@Composable
internal fun HomeChampionship(
    drivers: List<DashboardStanding>, constructors: List<ConstructorStanding>, profiles: Map<String, DriverProfile>,
    onDriver: (String) -> Unit, onTeams: () -> Unit,
    publishedDriverPoints: Map<String, String>? = null,
) {
    HomeLeadersRow { label ->
        val d = drivers.firstOrNull()
        if (d != null) HomeLeader("Drivers", d.lastName, "${d.firstName} · ${d.constructorName}",
            if (publishedDriverPoints == null) formatTeamPoints(d.points) else standingPointsLabel(publishedDriverPoints[d.driverCode]),
            drivers.getOrNull(1)?.let { if (publishedDriverPoints == null) homeDriverGap(d.points, it.points, it.lastName)
                else homeGap(publishedDriverPoints[d.driverCode].orEmpty(), publishedDriverPoints[it.driverCode].orEmpty(), it.lastName) }.orEmpty(), label, Modifier.weight(1f), { onDriver(d.driverCode) }) {
            RDPortrait(profiles[d.driverCode]?.headshots.orEmpty(), d.driverCode, getTeamColorById(d.constructorId), Modifier.size(64.dp).testTag("championship-portrait"))
        }
        val t = constructors.firstOrNull()
        if (t != null) HomeLeader("Constructors", homeConstructorBrand(t.teamName).displayName, "Season leader", standingPointsLabel(t.points), constructors.getOrNull(1)?.let { homeConstructorGap(t.points, it.points, it.teamName) }.orEmpty(), label, Modifier.weight(1f), onTeams) {
            TeamLogo(homeConstructorBrand(t.teamName), Modifier.size(72.dp).testTag("championship-logo"))
        }
    }
}

internal fun homeConstructorBrand(teamName: String): ConstructorBrand = ConstructorBrand.resolve(teamName)

/** Decimal-string subtraction keeps "340.3 - 238.1" exact and never invents a gap from missing/invalid points. */
internal fun homeGap(leaderPoints: String, runnerPoints: String, runnerName: String): String {
    val leader = leaderPoints.replace(",", "").trim().toBigDecimalOrNull() ?: return "Gap unavailable"
    val runner = runnerPoints.replace(",", "").trim().toBigDecimalOrNull() ?: return "Gap unavailable"
    val gap = leader - runner
    return when {
        gap.signum() < 0 -> "Gap unavailable"
        gap.signum() == 0 -> "Level with $runnerName"
        else -> "+${gap.stripTrailingZeros().toPlainString()} over $runnerName"
    }
}

internal fun homeConstructorGap(leaderPoints: String, runnerPoints: String, runnerName: String): String =
    homeGap(leaderPoints, runnerPoints, homeConstructorBrand(runnerName).displayName)

internal fun homeDriverGap(leaderPoints: Float, runnerPoints: Float, runnerLastName: String): String =
    homeGap(formatTeamPoints(leaderPoints), formatTeamPoints(runnerPoints), runnerLastName)

/** Largest label that stays on one line: tighten tracking first, then shrink toward [floor]. */
internal fun fitHomeLabel(widthOf: (sizeSp: Float, spacingSp: Float) -> Float, available: Float, nominal: Float = 10f, floor: Float = 8f): Pair<Float, Float> {
    var size = nominal
    while (size >= floor) {
        for (spacing in listOf(1f, .4f)) if (widthOf(size, spacing) <= available) return size to spacing
        size -= .5f
    }
    return floor to .4f
}

internal class HomeLabelFit(val size: TextUnit, val spacing: TextUnit)

/** Both cards share one label size so "DRIVERS" and "CONSTRUCTORS" always match. */
@Composable internal fun HomeLeadersRow(content: @Composable RowScope.(HomeLabelFit) -> Unit) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textStyle = LocalTextStyle.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val innerPx = with(density) { ((maxWidth - 10.dp) / 2 - 24.dp).toPx() }
        val fit = remember(innerPx, density.density, density.fontScale, textStyle) {
            fitHomeLabel({ size, spacing ->
                measurer.measure("CONSTRUCTORS", textStyle.copy(fontSize = size.sp, letterSpacing = spacing.sp, fontWeight = FontWeight.Medium), maxLines = 1, softWrap = false).size.width.toFloat()
            }, innerPx)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) { content(HomeLabelFit(fit.first.sp, fit.second.sp)) }
    }
}

@Composable internal fun HomeLeader(label: String, name: String, sub: String, points: String, gap: String, labelFit: HomeLabelFit, modifier: Modifier, onClick: () -> Unit, avatar: @Composable () -> Unit) {
    RDCard(modifier.fillMaxHeight().semantics(mergeDescendants = true) {}.clickable(onClick = rememberHapticClick(onClick = onClick))) {
        Column(Modifier.fillMaxHeight().padding(12.dp)) {
            Text(label.uppercase(), color = RD.secondary, fontSize = labelFit.size, fontWeight = FontWeight.Medium, letterSpacing = labelFit.spacing, maxLines = 1, softWrap = false)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.height(72.dp), contentAlignment = Alignment.CenterStart) { avatar() }
            Spacer(Modifier.height(8.dp))
            Text(name, color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = RD.secondary, fontSize = 12.sp)
            Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
            Text(buildAnnotatedString {
                append(points)
                withStyle(SpanStyle(fontSize = 14.sp, letterSpacing = 0.sp)) { append(" pts") }
            }, color = RD.ink, fontSize = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = (-.5).sp)
            Spacer(Modifier.height(6.dp))
            Text(gap, color = RD.secondary, fontSize = 12.sp, minLines = 2)
        }
    }
}
/** Both shortcuts grow to the taller card's wrapped content without a fixed height. */
@Composable internal fun HomeExploreRow(onCompare: () -> Unit, onAwards: () -> Unit, onSeasonForm: () -> Unit = {}, onWidgets: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeShortcut("Head to head", "Compare any two drivers", "⇄", Modifier.weight(1f).fillMaxHeight(), onCompare)
            HomeShortcut("Season awards", "Wins, poles, movers", "☆", Modifier.weight(1f).fillMaxHeight(), onAwards)
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeShortcut("Season Form", "Points and qualifying pace by round", "↗", Modifier.weight(1f).fillMaxHeight(), onSeasonForm)
            HomeShortcut("Widgets", "Add RaceDash to your home screen", "▦", Modifier.weight(1f).fillMaxHeight(), onWidgets)
        }
    }
}

@Composable private fun HomeShortcut(title: String, detail: String, symbol: String, modifier: Modifier, onClick: () -> Unit) {
    RDCard(modifier.clickable(role = Role.Button, onClick = rememberHapticClick(onClick = onClick))) { Column(Modifier.padding(14.dp)) { Text(symbol, color = RD.Red, fontSize = 22.sp, modifier = Modifier.clearAndSetSemantics {}); Spacer(Modifier.height(12.dp)); Text(title, color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold); Caption(detail, maxLines = Int.MAX_VALUE) } }
}
