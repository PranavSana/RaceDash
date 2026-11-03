package com.sana.racedash

import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.DriverStanding
import com.sana.racedash.ui.components.*

/* ─────────────────────────────────────────────
   DRIVER MODEL  (2026 grid — identity only)
   Numbers, teams and colours mirror OpenF1's driver profiles. Season and career
   statistics are deliberately NOT stored here: they go stale, so they are
   computed from published race results and the generated career-profile repository.
───────────────────────────────────────────── */

data class Driver(
    val code: String,
    val firstName: String,
    val lastName: String,
    val number: Int,
    val nationality: String,
    val nationalityFlag: String,
    val team: String,
    val teamColor: Color
)

fun get2026Drivers(): List<Driver> = listOf(
    Driver("NOR", "Lando", "Norris", 1, "British", "🇬🇧", "McLaren", Color(0xFFFF8000)),
    Driver("PIA", "Oscar", "Piastri", 81, "Australian", "🇦🇺", "McLaren", Color(0xFFFF8000)),
    Driver("ANT", "Kimi", "Antonelli", 12, "Italian", "🇮🇹", "Mercedes", Color(0xFF27F4D2)),
    Driver("RUS", "George", "Russell", 63, "British", "🇬🇧", "Mercedes", Color(0xFF27F4D2)),
    Driver("VER", "Max", "Verstappen", 3, "Dutch", "🇳🇱", "Red Bull Racing", Color(0xFF3671C6)),
    Driver("HAD", "Isack", "Hadjar", 6, "French", "🇫🇷", "Red Bull Racing", Color(0xFF3671C6)),
    Driver("LEC", "Charles", "Leclerc", 16, "Monégasque", "🇲🇨", "Ferrari", Color(0xFFE80020)),
    Driver("HAM", "Lewis", "Hamilton", 44, "British", "🇬🇧", "Ferrari", Color(0xFFE80020)),
    Driver("GAS", "Pierre", "Gasly", 10, "French", "🇫🇷", "Alpine", Color(0xFFFF87BC)),
    Driver("COL", "Franco", "Colapinto", 43, "Argentinian", "🇦🇷", "Alpine", Color(0xFFFF87BC)),
    Driver("OCO", "Esteban", "Ocon", 31, "French", "🇫🇷", "Haas F1 Team", Color(0xFFB6BABD)),
    Driver("BEA", "Oliver", "Bearman", 87, "British", "🇬🇧", "Haas F1 Team", Color(0xFFB6BABD)),
    Driver("TSU", "Yuki", "Tsunoda", 22, "Japanese", "🇯🇵", "Racing Bulls", Color(0xFF6692FF)),
    Driver("LAW", "Liam", "Lawson", 30, "New Zealander", "🇳🇿", "Racing Bulls", Color(0xFF6692FF)),
    Driver("LIN", "Arvid", "Lindblad", 41, "British", "🇬🇧", "Racing Bulls", Color(0xFF6692FF)),
    Driver("SAI", "Carlos", "Sainz", 55, "Spanish", "🇪🇸", "Williams", Color(0xFF64C4FF)),
    Driver("ALB", "Alexander", "Albon", 23, "Thai", "🇹🇭", "Williams", Color(0xFF64C4FF)),
    Driver("HUL", "Nico", "Hulkenberg", 27, "German", "🇩🇪", "Audi", Color(0xFF999999)),
    Driver("BOR", "Gabriel", "Bortoleto", 5, "Brazilian", "🇧🇷", "Audi", Color(0xFF999999)),
    Driver("PER", "Sergio", "Perez", 11, "Mexican", "🇲🇽", "Cadillac", Color(0xFFFFFFFF)),
    Driver("BOT", "Valtteri", "Bottas", 77, "Finnish", "🇫🇮", "Cadillac", Color(0xFFFFFFFF)),
    Driver("ALO", "Fernando", "Alonso", 14, "Spanish", "🇪🇸", "Aston Martin", Color(0xFF229971)),
    Driver("STR", "Lance", "Stroll", 18, "Canadian", "🇨🇦", "Aston Martin", Color(0xFF229971))
)


/* ─────────────────────────────────────────────
   DRIVERS LIST SCREEN  (instant load, sorted)
───────────────────────────────────────────── */

@Composable
fun DriversScreen(onDriverClick: (Driver) -> Unit, onHeadToHeadClick: () -> Unit, viewModel: DashboardViewModel, seasonCatalog: RaceCatalogViewModel? = null) {
    val live by viewModel.driverStandings.collectAsStateWithLifecycle()
    val state by viewModel.standingsResult.collectAsStateWithLifecycle()
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val catalog = remember { get2026Drivers().associateBy { it.code } }
    var sharing by remember { mutableStateOf<Driver?>(null) }
    var sharingChampionship by remember { mutableStateOf(false) }
    val publishedPoints = remember(state) {
        (state as? com.sana.racedash.data.Result.Success)?.data?.associate { it.driverCode to it.points }.orEmpty()
    }
    val championshipCard = remember(live, races, publishedPoints) {
        if (live.any { standingPointsLabel(publishedPoints[it.driverCode]) == "—" }) null
        else com.sana.racedash.ui.share.driversChampionshipShareData(
            com.sana.racedash.data.FirebaseRepository.ACTIVE_SEASON, live, races.count { it.status == SessionStatus.COMPLETED }, races.size)
    }
    fun identity(s: DashboardStanding): Driver = catalog[s.driverCode]?.copy(
        firstName = s.firstName, lastName = s.lastName, team = s.constructorName,
        teamColor = com.sana.racedash.ui.theme.getTeamColorById(s.constructorId)
    ) ?: Driver(s.driverCode, s.firstName, s.lastName, profiles[s.driverCode]?.number ?: 0, "", "", s.constructorName, com.sana.racedash.ui.theme.getTeamColorById(s.constructorId))
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Drivers' championship", onShare = championshipCard?.let { { sharingChampionship = true } }, shareLabel = "Share championship card")
        androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), modifier = Modifier.fillMaxSize()) {
            item(key = "heading") {
                StandingsHeading("Standings", if (races.isEmpty()) "${com.sana.racedash.data.FirebaseRepository.ACTIVE_SEASON} · Drivers" else
                    "${com.sana.racedash.data.FirebaseRepository.ACTIVE_SEASON} · ${races.count { it.status == SessionStatus.COMPLETED }} of ${races.size} rounds complete")
            }
            if (live.isEmpty()) item(key = "standings-state") {
                when (val result = state) {
                    is com.sana.racedash.data.Result.Error -> StandingsState("Standings unavailable", "${result.message}\nStandings reconnect automatically.")
                    is com.sana.racedash.data.Result.Success -> if (result.data.isEmpty())
                        StandingsState("Standings not published", "Championship data will appear after publication.")
                    else StandingsState("Loading standings", "Preparing championship standings.", loading = true)
                    else -> StandingsState("Loading standings", "Connecting to the championship standings.", loading = true)
                }
            }
            item(key = "compare") {
                TextButton(onClick = rememberHapticClick(onClick = onHeadToHeadClick), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Compare drivers", color = RD.ink)
                }
            }
            items(live, key = { it.driverCode }, contentType = { "driver-standing" }) { d ->
                val driver = identity(d)
                DriverStandingRow(d, profiles[d.driverCode]?.headshots.orEmpty(), driver.teamColor,
                    standingPointsLabel(publishedPoints[d.driverCode]),
                    if (d.position == 1) "Leader" else standingGapLabel(publishedPoints[d.driverCode], publishedPoints[live.first().driverCode]),
                    onClick = { onDriverClick(driver) }, onShare = { sharing = driver })
            }
            // Championship progression follows the complete standings list; the Races tab no longer hosts it.
            if (seasonCatalog != null) item(key = "championship-progression", contentType = "championship-progression") {
                val progression by seasonCatalog.progression.collectAsStateWithLifecycle()
                val category by seasonCatalog.progressionCategory.collectAsStateWithLifecycle()
                ChampionshipProgressionSection(com.sana.racedash.data.FirebaseRepository.ACTIVE_SEASON, category, progression,
                    seasonCatalog::selectProgressionCategory, seasonCatalog::retryProgression)
            }
            item(key = "freshness") { DataFreshness(viewModel.lastUpdated.collectAsStateWithLifecycle().value); Spacer(Modifier.height(24.dp)) }
        }
    }
    if (sharingChampionship) {
        if (championshipCard != null) {
            com.sana.racedash.ui.share.SharePreviewDialog(
                "drivers_championship_${championshipCard.season}", { sharingChampionship = false },
                shareText = DeepLink.shareText(DeepLinkTarget.Season(championshipCard.season), "")
            ) { com.sana.racedash.ui.share.ChampionshipShareCard(championshipCard) }
        } else sharingChampionship = false
    }
    sharing?.let { driver ->
        com.sana.racedash.ui.share.SharePreviewDialog("driver_${driver.code}_standing", { sharing = null }) {
            com.sana.racedash.ui.share.DriverStandingShareCard(driver, live.find { it.driverCode == driver.code }?.let { DriverStanding(it.position, it.driverCode, "${it.firstName} ${it.lastName}", it.constructorName, standingPointsLabel(publishedPoints[it.driverCode]), it.wins.toString()) })
        }
    }
}
