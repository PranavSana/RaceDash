package com.sana.racedash

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.CareerProfile
import com.sana.racedash.data.ProfileIdentity
import com.sana.racedash.data.ProfileKind
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.RoundResults
import com.sana.racedash.ui.components.*

/* ─────────────────────────────────────────────
   TEAM MODEL  (11 teams, 2026)
───────────────────────────────────────────── */

/** Current identity metadata only; career records come from ProfileRepository. */
data class Team(
    val id: String,
    val name: String,
    val shortName: String,
    val base: String,
    val teamPrincipal: String,
    val color: Color,
    val accentColor: Color,
    val nationality: String,
    val nationalityFlag: String,
    val drivers: List<String>,
    val powerUnit: String
)

fun get2026Teams(): List<Team> = listOf(
    Team("mclaren","McLaren F1 Team","McLaren","Woking, UK","Andrea Stella",
        ConstructorBrand.resolve("mclaren").color,Color(0xFF000000),"British","🇬🇧",
        listOf("Lando Norris","Oscar Piastri"),"Mercedes"),
    Team("mercedes","Mercedes-AMG Petronas","Mercedes","Brackley, UK","Toto Wolff",
        ConstructorBrand.resolve("mercedes").color,Color(0xFF000000),"German","🇩🇪",
        listOf("Kimi Antonelli","George Russell"),"Mercedes"),
    Team("ferrari","Scuderia Ferrari","Ferrari","Maranello, Italy","Frédéric Vasseur",
        ConstructorBrand.resolve("ferrari").color,Color(0xFFFFD700),"Italian","🇮🇹",
        listOf("Charles Leclerc","Lewis Hamilton"),"Ferrari"),
    Team("red_bull","Red Bull Racing","Red Bull","Milton Keynes, UK","Laurent Mekies",
        ConstructorBrand.resolve("red_bull").color,Color(0xFFCC1E4A),"Austrian","🇦🇹",
        listOf("Max Verstappen","Isack Hadjar"),"Honda RBPT"),
    Team("aston_martin","Aston Martin Aramco","Aston Martin","Silverstone, UK","Adrian Newey",
        ConstructorBrand.resolve("aston_martin").color,Color(0xFFCEDC00),"British","🇬🇧",
        listOf("Fernando Alonso","Lance Stroll"),"Honda RBPT"),
    Team("alpine","BWT Alpine F1 Team","Alpine","Enstone, UK","Oliver Oakes",
        ConstructorBrand.resolve("alpine").color,Color(0xFFFF87BC),"French","🇫🇷",
        listOf("Pierre Gasly","Franco Colapinto"),"Renault"),
    Team("williams","Williams Racing","Williams","Grove, UK","James Vowles",
        ConstructorBrand.resolve("williams").color,Color(0xFF002F5F),"British","🇬🇧",
        listOf("Carlos Sainz","Alexander Albon"),"Mercedes"),
    Team("haas","MoneyGram Haas F1 Team","Haas","Kannapolis, USA","Ayao Komatsu",
        ConstructorBrand.resolve("haas").color,Color(0xFFE8002D),"American","🇺🇸",
        listOf("Esteban Ocon","Oliver Bearman"),"Ferrari"),
    Team("racing_bulls","Visa Cash App Racing Bulls","Racing Bulls","Faenza, Italy","Alan Permane",
        ConstructorBrand.resolve("racing_bulls").color,Color(0xFFFFFFFF),"Italian","🇮🇹",
        listOf("Liam Lawson","Arvid Lindblad"),"Honda RBPT"),
    Team("audi","Audi F1 Team","Audi","Hinwil, Switzerland","Mattia Binotto",
        ConstructorBrand.resolve("audi").color,Color(0xFFBB0A30),"German","🇩🇪",
        listOf("Nico Hulkenberg","Gabriel Bortoleto"),"Audi"),
    Team("cadillac","Cadillac F1 Team","Cadillac","Silverstone, UK","Graeme Lowdon",
        ConstructorBrand.resolve("cadillac").color,Color(0xFFA71930),"American","🇺🇸",
        listOf("Valtteri Bottas","Sergio Perez"),"Ferrari")
)

/* ─────────────────────────────────────────────
   TEAMS LIST SCREEN  (instant load, sorted)
───────────────────────────────────────────── */

@Composable
fun TeamsScreen(onTeamClick: (Team) -> Unit, viewModel: DashboardViewModel) {
    val teams = remember { get2026Teams() }
    val state by viewModel.constructorStandingsResult.collectAsStateWithLifecycle()
    val standings by viewModel.constructorStandings.collectAsStateWithLifecycle()
    val drivers by viewModel.driverStandings.collectAsStateWithLifecycle()
    val driversByTeam = remember(drivers) { drivers.groupBy { ConstructorBrand.resolve(it.constructorId).id } }
    var sharing by remember { mutableStateOf<Team?>(null) }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Constructors' championship")
        LazyColumn(contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 6.dp), modifier = Modifier.fillMaxSize()) {
            item(key = "heading") { StandingsHeading("Teams", "${com.sana.racedash.data.FirebaseRepository.ACTIVE_SEASON} · Constructors") }
            if (standings.isEmpty()) item(key = "standings-state") {
                when (val result = state) {
                    is com.sana.racedash.data.Result.Error -> StandingsState("Constructors unavailable", "${result.message}\nStandings reconnect automatically.")
                    is com.sana.racedash.data.Result.Success -> if (result.data.isEmpty())
                        StandingsState("Standings not published", "Constructor standings will appear after publication.")
                    else StandingsState("Loading constructors", "Preparing constructor standings.", loading = true)
                    else -> StandingsState("Loading constructors", "Waiting for championship data.", loading = true)
                }
            }
            items(standings, key = { it.teamName }, contentType = { "constructor-standing" }) { s ->
                val team = teams.find { ConstructorBrand.resolve(it.id).id == ConstructorBrand.resolve(s.teamName).id }
                ConstructorStandingRow(s, team, driversByTeam[ConstructorBrand.resolve(s.teamName).id].orEmpty(),
                    onClick = { team?.let(onTeamClick) }, onShare = { sharing = team })
            }
            item(key = "freshness") { DataFreshness(viewModel.lastUpdated.collectAsStateWithLifecycle().value) }
        }
    }
    sharing?.let { team -> com.sana.racedash.ui.share.SharePreviewDialog("team_${team.id}", { sharing = null }) { com.sana.racedash.ui.share.ConstructorShareCard(team, standings.find { ConstructorBrand.resolve(it.teamName).id == ConstructorBrand.resolve(team.id).id }) } }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ConstructorStandingRow(standing: ConstructorStanding, team: Team?, drivers: List<DashboardStanding>, onClick: () -> Unit, onShare: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth / LocalDensity.current.fontScale < 300.dp
        val brand = ConstructorBrand.resolve(team?.id ?: standing.teamName)
        val points = standingPointsLabel(standing.points)
        Row(Modifier.fillMaxWidth()
            .background(if (standing.position == 1) RD.ink.copy(alpha = .035f) else Color.Transparent)
            .then(if (team != null) Modifier.combinedClickable(role = Role.Button, onClickLabel = "Open team profile",
                onClick = rememberHapticClick(onClick = onClick), onLongClickLabel = "Share team", onLongClick = onShare)
                else Modifier.semantics(mergeDescendants = true) {})
            .heightIn(min = 88.dp).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            StandingRank(standing.position)
            Box(Modifier.width(3.dp).height(36.dp).background(readableTeamColor(brand.color)))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(team?.shortName ?: standing.teamName, color = RD.ink, style = MaterialTheme.typography.titleLarge)
                if (drivers.isNotEmpty()) Text(drivers.joinToString(" · ") { it.lastName.ifBlank { it.firstName } },
                    Modifier.padding(top = 5.dp), color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                if (compact) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    StandingPoints(points, if (standing.position == 1) "Leader" else null)
                }
            }
            if (!compact) StandingPoints(points, if (standing.position == 1) "Leader" else null)
        }
    }
    HorizontalDivider(color = RD.hair)
}

/* ─────────────────────────────────────────────
   TEAM DETAIL SCREEN
───────────────────────────────────────────── */

data class TeamRacePoints(val round: Int, val raceShort: String, val flag: String, val points: Double, val bestPosition: Int?)

fun calculateF1PointsForPosition(position: Int, isDnf: Boolean): Int {
    if (isDnf) return 0
    return when (position) {
        1 -> 25; 2 -> 18; 3 -> 15; 4 -> 12; 5 -> 10
        6 -> 8;  7 -> 6;  8 -> 4;  9 -> 2;  10 -> 1
        else -> 0
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamDetailScreen(
    team: Team,
    races: List<Race>,
    constructorStandings: List<ConstructorStanding> = emptyList(),
    driverStandings: List<DashboardStanding> = emptyList(),
    resultsByRound: Map<Int, RoundResults> = emptyMap(),
    profiles: Map<String, com.sana.racedash.data.DriverProfile> = emptyMap(),
    onDriverClick: (String) -> Unit = {},
    onBack: () -> Unit,
    career: CareerProfile? = null,
    onRetry: () -> Unit = {},
    onCareerDriver: (String) -> Unit = {},
    onCareerConstructor: (String) -> Unit = {},
    onShare: (() -> Unit)? = null,
    publishedDriverPoints: Map<String, String> = emptyMap(),
    standingsLoading: Boolean = false,
    resultsLoading: Boolean = false
) {
    // Get standing from Firebase constructor standings
    val brand = ConstructorBrand.resolve(team.id)
    val standing = constructorStandings.find { ConstructorBrand.resolve(it.teamName).id == brand.id }
    val teamDrivers = driverStandings.filter { ConstructorBrand.resolve(it.constructorId).id == brand.id }.sortedBy { it.position }

    // Build race history from Firebase resultsByRound
    val raceHistory = remember(resultsByRound, races, team.id) {
        races.filter { it.status == SessionStatus.COMPLETED }
            .mapNotNull { race ->
                val roundData = resultsByRound[race.round] ?: return@mapNotNull null
                val teamResults = roundData.raceResults.filter { r ->
                    r.team.contains(team.shortName, ignoreCase = true) ||
                    team.name.contains(r.team, ignoreCase = true)
                }
                if (teamResults.isEmpty()) return@mapNotNull null
                val pts = teamResults.sumOf { r ->
                    (r.officialPoints
                        ?: calculateF1PointsForPosition(r.position, !r.isClassifiedFinish)).toDouble()
                }
                // Sprint points count towards the constructors' championship too.
                val sprintPts = roundData.sprintResults
                    .filter { r -> r.team.contains(team.shortName, ignoreCase = true) || team.name.contains(r.team, ignoreCase = true) }
                    .sumOf { r -> (r.officialPoints ?: calculateSprintPoints(r.position, !r.isClassifiedFinish)).toDouble() }
                val best = teamResults.filter { it.isClassifiedFinish }.minOfOrNull { it.position }
                TeamRacePoints(race.round, race.shortName, race.flagEmoji, pts + sprintPts, best)
            }
    }

    val resolvedCareer = career ?: CareerProfile(
        kind = ProfileKind.CONSTRUCTOR, identity = ProfileIdentity(team.id, team.name),
        seasons = emptyList(), coverageLabel = "Career history is loading", complete = false,
        loading = true, active = true
    )
    CareerProfileScreen(
        profile = resolvedCareer, onBack = onBack, onRetry = onRetry,
        onDriver = onCareerDriver, onConstructor = onCareerConstructor, onShare = onShare,
        currentSummary = {
            Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 20.dp)) {
                RDLabel("Current season")
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        if (standing != null) {
                            ChampionshipSummary(standing.position, standingPointsLabel(standing.points))
                            Text("${standing.wins} wins this season", color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                        } else Text(if (standingsLoading) "Loading current championship…" else "Current championship data is unavailable.", color = RD.secondary, fontSize = 14.sp)
                    }
                    TeamLogo(brand, Modifier.size(width = 88.dp, height = 64.dp))
                }
                HorizontalDivider(color = RD.hair, modifier = Modifier.padding(top = 16.dp))
                if (teamDrivers.isNotEmpty()) {
                    Text("Current drivers", Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() },
                        color = RD.ink, style = MaterialTheme.typography.titleLarge)
                    teamDrivers.forEach { driver ->
                        key(driver.driverCode) {
                            DriverStandingRow(driver, profiles[driver.driverCode]?.headshots.orEmpty(), team.color,
                                standingPointsLabel(publishedDriverPoints[driver.driverCode]), onClick = { onDriverClick(driver.driverCode) })
                        }
                    }
                }
            }
        },
        currentDetails = {
            Column {
                SectionHeader("Current season · points per race")
                if (raceHistory.isNotEmpty()) {
                    RDSeriesChart(
                        points = orderedSeriesPoints(
                            raceHistory.map { teamSeriesPoint(it.round, it.raceShort, it.points) },
                            races.filter { it.status == SessionStatus.COMPLETED }.associate { it.round to it.shortName }
                        ), color = readableTeamColor(team.color), description = "Constructor points per round including sprints", bars = true
                    )
                    Caption("${raceHistory.size} races · ${formatCareerTeamPoints(raceHistory.sumOf { it.points })} pts incl. sprints", Modifier.padding(ScreenPadding), maxLines = 2)
                    raceHistory.forEach { rp ->
                        TeamRacePointsRow(rp = rp, teamColor = team.color)
                        HorizontalDivider(color = RD.hair)
                    }
                } else Caption(if (resultsLoading) "Loading current race results…" else "Current race data is unavailable.", Modifier.padding(ScreenPadding), maxLines = Int.MAX_VALUE)
                SectionHeader("Current team")
                listOf("Base" to team.base, "Team principal" to team.teamPrincipal, "Power unit" to team.powerUnit).forEach { (label, value) ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 12.dp)) {
                        Text(label, color = RD.secondary, fontSize = 12.sp)
                        Text(value, color = RD.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    )
}

private fun formatCareerTeamPoints(points: Double): String = if (points % 1.0 == 0.0) points.toInt().toString() else points.toString()

/* ─────────────────────────────────────────────
   TEAM RACE POINTS ROW
───────────────────────────────────────────── */

@Composable
fun TeamRacePointsRow(rp: TeamRacePoints, teamColor: Color) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(rp.flag, fontSize = 20.sp, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Text(rp.raceShort, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(end = 12.dp))
            Caption("R${rp.round} · best ${rp.bestPosition?.let { "P$it" } ?: "—"}")
        }
        Text((if (rp.points > 0) "+" else "") + standingPointsLabel(rp.points.toString()), fontSize = 14.sp, fontWeight = FontWeight.Medium,
            color = if (rp.points > 0) RD.ink else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/* ─────────────────────────────────────────────
   HELPERS
───────────────────────────────────────────── */

@Composable fun TeamStatBox(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
    }
}

fun formatTeamPoints(points: Float): String {
    return if (points % 1 == 0f) points.toInt().toString() else points.toString()
}

@Composable fun TeamDetailSectionHeader(text: String) {
    Text(text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
        letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
}
