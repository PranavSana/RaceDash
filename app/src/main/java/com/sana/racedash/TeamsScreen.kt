package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import com.sana.racedash.ui.components.TeamCarImage
import com.sana.racedash.ui.components.MoveChip
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.ErgastRepository
import com.sana.racedash.data.FALLBACK_CONSTRUCTOR_STANDINGS
import com.sana.racedash.data.RoundResults
import java.time.LocalDateTime

/* ─────────────────────────────────────────────
   TEAM MODEL  (11 teams, 2026)
───────────────────────────────────────────── */

data class Team(
    val id: String,
    val name: String,
    val shortName: String,
    val base: String,
    val teamPrincipal: String,
    val founded: Int,
    val championships: Int,
    val wins: Int,
    val poles: Int,
    val color: Color,
    val accentColor: Color,
    val nationality: String,
    val nationalityFlag: String,
    val drivers: List<String>,
    val powerUnit: String,
    val bio: String,
    val history: String
)

fun get2026Teams(): List<Team> = listOf(
    Team("mclaren","McLaren F1 Team","McLaren","Woking, UK","Andrea Stella",
        1966,8,183,156,Color(0xFFFF8000),Color(0xFF000000),"British","🇬🇧",
        listOf("Lando Norris","Oscar Piastri"),"Mercedes",
        "Back-to-back Constructors' Champions 2024 and 2025. The sport's most exciting pairing.",
        """McLaren was founded by New Zealand racing driver Bruce McLaren in 1963, built on an obsession with innovation from day one. Bruce McLaren died testing one of his own cars at Goodwood in 1970, aged just 32, but the team he built survived and eventually thrived beyond anything he might have imagined.

The 1980s and early 1990s were McLaren's golden age. With Niki Lauda, then Alain Prost, and most memorably Ayrton Senna, McLaren dominated entire seasons. Senna's 1988 season — fifteen wins from sixteen races — remains perhaps the most dominant individual campaign in the sport's history. The Honda partnership was the engine of an era.

The years that followed brought mixed fortunes. Lewis Hamilton delivered a championship in 2008. Then came the catastrophic Honda partnership from 2015 to 2017, three years of embarrassment for all involved, and a long rebuilding process that tested the patience of everyone at Woking.

The resurgence was gradual and then sudden. Under Andrea Stella's technical leadership and with the papaya car becoming the fastest on the grid through 2024, McLaren reclaimed the Constructors' title — their first since 1998, ending a 26-year wait. They defended it in 2025 with Piastri winning the Drivers' crown. In 2026, as defending champions, they carry the weight of expectation into a new technical era."""),

    Team("mercedes","Mercedes-AMG Petronas","Mercedes","Brackley, UK","Toto Wolff",
        1954,8,125,128,Color(0xFF27F4D2),Color(0xFF000000),"German","🇩🇪",
        listOf("Kimi Antonelli","George Russell"),"Mercedes",
        "Eight consecutive titles 2014–2021. Resurgent in 2026 with Antonelli leading the championship.",
        """Mercedes-Benz has one of the longest and most storied histories in motorsport, stretching back to the 1930s when their Silver Arrows dominated Grand Prix racing in an era defined by political tension and raw engineering ambition. The W125 and W154 were machines of another age — brutal, powerful, and virtually unbeatable.

Their reentry to Formula 1 as a works team in 2010 — purchasing Brawn GP, the team that had shocked the paddock by winning the championship with an underfunded double-diffuser concept — set the stage for what would follow. The 2014 hybrid regulations were aligned with Mercedes' engineering philosophy, and the results were comprehensive. Eight consecutive Constructors' Championships. Lewis Hamilton winning six of his seven titles. A dominance so complete that the FIA began designing regulations specifically to break it.

Toto Wolff built a team culture that was simultaneously ruthless and human — a meritocratic environment that attracted and retained some of the finest engineers in the world. The partnership with Hamilton was the longest and most successful in the sport's modern era.

The 2022 ground-effect regulations ended the dynasty. Mercedes misjudged the concept of porpoising and spent two years fighting the midfield while Red Bull dominated. The departure of Hamilton to Ferrari and the arrival of teenage prodigy Kimi Antonelli marks the beginning of a deliberate new chapter. In 2026, with Antonelli leading the championship through eight rounds, the Silver Arrows appear to be back."""),

    Team("ferrari","Scuderia Ferrari","Ferrari","Maranello, Italy","Frédéric Vasseur",
        1950,16,243,243,Color(0xFFE8002D),Color(0xFFFFD700),"Italian","🇮🇹",
        listOf("Charles Leclerc","Lewis Hamilton"),"Ferrari",
        "The most storied name in Formula 1. Sixteen championships. Leclerc and Hamilton chase history in 2026.",
        """Scuderia Ferrari is not merely a Formula 1 team. It is an institution, a religion, a piece of Italian national identity wrapped in red paint. No other team carries the same weight, the same passion, or the same relentless expectation. From the day Enzo Ferrari founded the team in 1950 to compete in the inaugural World Championship, Ferrari has been present at every single season — the only constructor to achieve that distinction.

Enzo Ferrari was a complicated man who treated his drivers as instruments of his ambitions and reportedly cried when a car failed but never when a driver was hurt. His difficult relationship with his engineers, his tendency to play drivers against each other, and his extraordinary vision created a culture that persists in the team's DNA to this day.

The Schumacher era — five consecutive Drivers' and Constructors' Championships from 2000 to 2004 — delivered the most sustained period of Ferrari dominance since the 1970s. Built on the partnership between Schumacher's relentless will and the engineering genius of Ross Brawn and Rory Byrne, those years remain the benchmark for what Ferrari expects of itself.

The last championship came in 2008. The years since have been a long, agonising cycle of near misses, strategy errors, mechanical failures, and internal instability that has kept the Tifosi in perpetual heartbreak. The arrival of Lewis Hamilton in 2025 — the greatest driver of his generation joining the most famous team in the sport — is perhaps the most significant moment in Ferrari's recent history. In 2026, Leclerc and Hamilton represent the most expensive and celebrated pairing on the grid. The pressure is immense. So is the potential."""),

    Team("red_bull","Red Bull Racing","Red Bull","Milton Keynes, UK","Laurent Mekies",
        2005,6,120,101,Color(0xFF3671C6),Color(0xFFCC1E4A),"Austrian","🇦🇹",
        listOf("Max Verstappen","Isack Hadjar"),"Honda RBPT",
        "Six constructor titles. Verstappen and new signing Hadjar face a challenging 2026 regulation reset.",
        """Red Bull Racing was founded in 2005 when the energy drink company purchased the Jaguar Racing team from Ford for a reported one dollar. Few in the paddock took them seriously. Within five years, they were World Champions — and what followed rewrote everything the paddock thought it knew about newcomers.

The arrival of Adrian Newey as Technical Director, combined with Sebastian Vettel at the wheel, produced four consecutive Drivers' and Constructors' Championships from 2010 to 2013. Newey's cars were aerodynamic masterpieces, exploiting the regulations to a degree that left rivals bewildered. The blown diffuser, the exhaust-blown floors — Red Bull pushed every boundary that existed and invented new ones.

After a difficult transition through the early hybrid era, Red Bull regrouped around Max Verstappen and a deepening relationship with Honda power. The 2021 championship — claimed in the most controversial of final-lap circumstances in Abu Dhabi — unleashed a period of near-total domination. Fifteen wins in 2022. A record-breaking nineteen in 2023. Statistics that seemed impossible until they happened.

The 2026 regulations have temporarily disrupted the hierarchy, leaving Verstappen and new partner Isack Hadjar — promoted from the junior programme — fighting through the midfield in the opening rounds. Christian Horner's departure and Laurent Mekies' arrival as team principal adds another layer of change to a team navigating a genuine period of transition. History, however, has a habit of underestimating Red Bull."""),

    Team("aston_martin","Aston Martin Aramco","Aston Martin","Silverstone, UK","Adrian Newey",
        2021,0,0,0,Color(0xFF358C75),Color(0xFFCEDC00),"British","🇬🇧",
        listOf("Fernando Alonso","Lance Stroll"),"Honda RBPT",
        "Massive investment. Adrian Newey leads technical direction. A genuine future championship contender.",
        """The team currently known as Aston Martin has existed under many names across three decades — Jordan, Midland, Spyker, Force India, Racing Point — each chapter marked by financial drama and the brilliance of engineers who produced competitive cars on minimal budgets.

Eddie Jordan's team was perhaps the most romantic of the era, a scrappy Irish operation that gave Michael Schumacher his debut, ran Damon Hill in his final season, and produced cars that regularly outperformed their budget. When Jordan sold to Midland and eventually Spyker, the soul changed but the factory's capability remained.

Force India under Vijay Mallya was perhaps the peak of the underdog era. Using a layout closely inspired by the Mercedes concept, the team consistently finished fifth or sixth in the Constructors' Championship with a budget a fraction of their rivals. The 2017 car was widely admired as one of the most ingeniously conceived machines on the grid.

Lawrence Stroll's takeover in 2020, the rebranding to Aston Martin, and subsequent investment in an entirely new factory complex represents the most significant transformation in the team's history. The signing of Fernando Alonso in 2023 delivered immediate results — podiums and a genuine fight with the frontrunners. Most significantly for 2026, the capture of Adrian Newey — the most celebrated aerodynamicist in the sport's history, who departed Red Bull after 19 years — as technical director has sent a signal of intent across the paddock. Few believe Aston Martin will be fighting for championships immediately. Most believe they eventually will."""),

    Team("alpine","BWT Alpine F1 Team","Alpine","Enstone, UK","Oliver Oakes",
        2021,2,1,0,Color(0xFF0093CC),Color(0xFFFF87BC),"French","🇫🇷",
        listOf("Pierre Gasly","Franco Colapinto"),"Renault",
        "Gasly and Colapinto revamp Alpine's lineup. The Enstone factory has a championship-winning history.",
        """The factory in Enstone has housed some of Formula 1's most important chapters across four decades. Built originally as Benetton — the team that gave Michael Schumacher his first two championships in 1994 and 1995 — it was purchased by Renault in 2000 and transformed into a works operation.

Fernando Alonso's back-to-back championships in 2005 and 2006 are Enstone's most celebrated achievement. The team produced cars of genuine technical sophistication and Alonso wrung every fraction of performance from them. Those years feel increasingly distant now, but the memory of what the factory is capable of remains present in everything the team does.

The team was sold, became Lotus — a particularly painful chapter that ended in administration — returned to Renault ownership, and eventually became Alpine when Renault repositioned the brand. Through all these changes, the core engineering capability at Enstone remained largely intact.

The instability of the modern Alpine era has been its defining feature. Technical directors, team principals, and drivers have rotated with unsettling frequency. The decision to replace Jack Doohan with Franco Colapinto mid-process, bringing in Gasly as senior driver, represents the latest attempt to find a stable foundation. The potential of the Enstone facility is undeniable. Converting it into consistent results has proved elusive."""),

    Team("williams","Williams Racing","Williams","Grove, UK","James Vowles",
        1977,9,114,128,Color(0xFF64C4FF),Color(0xFF002F5F),"British","🇬🇧",
        listOf("Carlos Sainz","Alexander Albon"),"Mercedes",
        "Nine constructor titles. Sainz and Albon lead a genuine revival under James Vowles.",
        """Williams is arguably the greatest constructor in Formula 1 history to have fallen from grace so completely. Nine Constructors' Championships. One hundred and fourteen race wins. The names Mansell, Piquet, Prost, Senna, Hill, Villeneuve — all wore Williams overalls at the peak of their powers.

Frank Williams built his team from nothing, literally — he sold his car to fund his racing ambitions, lived in near poverty, and drove himself with a determination that redefined what obsession looked like. The accident that left him in a wheelchair in 1986 never diminished his grip on the sport he loved. He continued to lead the team, to hire and fire, to compete, to win — from his chair, across multiple decades.

The Adrian Newey years produced technical masterpieces in the FW14B and FW15C that exploited every regulation loop available. Active suspension, traction control, semi-automatic gearboxes — Williams led every technical revolution of the early 1990s. The championship years felt inevitable because the cars were genuinely in a different category.

The decline was long, painful, and hard to watch for anyone who remembered what the team had been. Underinvestment, the loss of Newey to Red Bull, resistance to modernisation, and family ownership that couldn't match the resources of factory-backed operations left Williams at the back of the grid for years. The sale in 2020 was difficult but necessary.

Under James Vowles — headhunted from Mercedes where he was Chief Strategist — and with Carlos Sainz alongside the exceptional Alex Albon, Williams in 2026 is its most competitive iteration in over a decade. The foundation is being rebuilt correctly. The history demands they get there eventually."""),

    Team("haas","MoneyGram Haas F1 Team","Haas","Kannapolis, USA","Ayao Komatsu",
        2016,0,0,0,Color(0xFFB6BABD),Color(0xFFE8002D),"American","🇺🇸",
        listOf("Esteban Ocon","Oliver Bearman"),"Ferrari",
        "America's F1 team. Bearman and Ocon form a competitive midfield lineup in 2026.",
        """Haas F1 Team represents something genuinely rare in Formula 1 — a new constructor that arrived in the modern era and immediately competed. Gene Haas, an American businessman and co-owner of the NASCAR Stewart-Haas Racing team, founded the F1 team in 2016 with a calculated approach: partner closely with Ferrari for components, avoid the enormous cost of full in-house development, and focus resources on the areas where teams can genuinely differentiate.

The strategy worked well in the early years. Haas scored points on their debut — a remarkable achievement — and in 2018 finished fifth in the Constructors' Championship, outperforming teams with far longer histories and far larger budgets. The Ferrari partnership gave them access to power unit and transmission technology that independent teams could only dream of.

The years that followed were more difficult. The VF-21 was widely regarded as one of the worst cars in the modern era, leaving their drivers with little to work with. The Nikita Mazepin situation — culminating in his removal when Russia invaded Ukraine — was one of the most turbulent episodes in the team's brief history.

The recovery was real. By 2022 the car was competitive again, and Magnussen's return produced strong results. Ayao Komatsu's technical leadership has brought greater stability and focus. In 2026, with Esteban Ocon's experience and the electrifying talent of Oliver Bearman, Haas has their most promising lineup since the early years. America's Formula 1 team is growing up."""),

    Team("racing_bulls","Visa Cash App Racing Bulls","Racing Bulls","Faenza, Italy","Alan Permane",
        2006,0,1,0,Color(0xFF6692FF),Color(0xFFFFFFFF),"Italian","🇮🇹",
        listOf("Liam Lawson","Arvid Lindblad"),"Honda RBPT",
        "Red Bull's talent factory. Lawson and rookie Lindblad carry the next generation.",
        """The team based in Faenza, Italy has operated under more names than almost any other in the sport — Minardi, Toro Rosso when Red Bull purchased it in 2006, AlphaTauri as a fashion brand vehicle, and most recently Racing Bulls following another rebrand. Through all these iterations, the purpose has remained consistent: serve as Red Bull's driver development programme and prepare talents for the main team.

The results have been extraordinary and consistent. Sebastian Vettel drove for Toro Rosso and won his first Formula 1 race at Monza 2008 in a car with no business being competitive — one of the sport's most shocking results. Daniel Ricciardo refined his craft before moving to Red Bull and winning seven races. Max Verstappen debuted here at 17 and was so obviously exceptional that Red Bull promoted him mid-season to the senior team.

The lineage continues: Carlos Sainz, Daniil Kvyat, Pierre Gasly, Yuki Tsunoda, Isack Hadjar — all have graduated through the Faenza operation. It is the most consistently productive driver factory in the paddock.

The one Grand Prix victory — Gasly at Monza 2020 — came in circumstances that felt almost cinematic: a driver demoted from Red Bull, returning to the junior team, winning in front of an empty grandstand during the pandemic. One of the most emotionally resonant moments in recent F1 history.

In 2026, Liam Lawson leads the lineup with rookie Arvid Lindblad alongside him. The programme continues exactly as designed."""),

    Team("audi","Audi F1 Team","Audi","Hinwil, Switzerland","Mattia Binotto",
        2026,0,0,1,Color(0xFF52E252),Color(0xFFBB0A30),"German","🇩🇪",
        listOf("Nico Hulkenberg","Gabriel Bortoleto"),"Audi",
        "Brand new works team in 2026. Audi's F1 debut. Binotto leads a multi-year championship project.",
        """Audi's arrival in Formula 1 represents one of the most significant manufacturer entries the sport has seen since Toyota and BMW joined in the early 2000s. The decision by Volkswagen Group to use the Audi brand — rather than Porsche, which had been the earlier frontrunner — was announced in 2022 after years of speculation about VAG's intentions.

The entry came through the acquisition of the Sauber team in Hinwil, Switzerland — a facility with over three decades of Formula 1 experience and a reputation for technical competence. Sauber had spent years as a Ferrari customer operation and periodic works programme, producing drivers and results that consistently exceeded their modest budgets.

The appointment of Mattia Binotto as team principal was a signal of serious intent. Binotto had served as Ferrari's team principal and before that as their technical director, overseeing the construction of championship-threatening cars and the development of their power unit programme. His knowledge of what it takes to build a competitive Formula 1 operation is extensive.

The 2026 regulations — requiring hybrid power units with a 50/50 split between combustion and electrical energy — were specifically chosen by Audi as their entry point. The new rules level the playing field and offer a new team the opportunity to compete with an entirely clean-sheet design rather than fighting against the established advantage of existing power unit suppliers.

Whether Audi can translate their automotive engineering heritage and significant financial commitment into Formula 1 success within a reasonable timeframe remains the defining question of their project. The sport has seen many manufacturer entries come and go. Audi intend to stay."""),

    Team("cadillac","Cadillac F1 Team","Cadillac","Silverstone, UK","Graeme Lowdon",
        2026,0,0,0,Color(0xFF00A651),Color(0xFFA71930),"American","🇺🇸",
        listOf("Valtteri Bottas","Sergio Perez"),"Ferrari",
        "F1's newest team. America's second entry. Perez and Bottas bring 527 combined race starts.",
        """Cadillac's entry into Formula 1 in 2026 is the culmination of one of the most protracted approval battles in the sport's history. The Andretti Global project — which eventually became Cadillac — faced years of resistance from the existing teams, who were reluctant to share the commercial pie with a new entrant, before the FIA and eventually Formula 1's commercial rights holder approved the application.

The team is backed by General Motors through the Cadillac brand, representing a genuine American manufacturer presence in Formula 1 for the first time since the brief and unsuccessful efforts of decades past. The racing pedigree comes from the Andretti side — Michael Andretti's operation has competed at the highest levels of American motorsport for generations, and his father Mario Andretti remains the last American to win the Formula 1 World Championship in 1978.

Graeme Lowdon, formerly Sporting Director at Marussia, leads the operation as CEO. The choice of Valtteri Bottas and Sergio Pérez — both experienced race winners returning to the grid after losing their previous seats — provides the technical foundation that a new team desperately needs. Combined, they bring over 527 race starts, ten wins, and the kind of detailed feedback from competitive cars that engineers rely on to develop a new machine.

The ambitions are long-term. General Motors is developing their own power unit for introduction by 2029, replacing the current Ferrari supply arrangement. The roadmap is clear: stabilise, learn, develop, and eventually compete. Whether Cadillac can achieve what Haas managed — immediate points in their debut season — will define the narrative of their first year.""")
)

/* ─────────────────────────────────────────────
   TEAMS LIST SCREEN  (instant load, sorted)
───────────────────────────────────────────── */

@Composable
fun TeamsScreen(
    onTeamClick: (Team) -> Unit,
    viewModel: DashboardViewModel
) {
    val allTeams = remember { get2026Teams() }
    val constructorStandingsResult by viewModel.constructorStandingsResult.collectAsStateWithLifecycle()
    val firebaseStandings by viewModel.constructorStandings.collectAsStateWithLifecycle()
    val standings = if (firebaseStandings.isNotEmpty()) firebaseStandings else FALLBACK_CONSTRUCTOR_STANDINGS

    var shareTeam by remember { mutableStateOf<Team?>(null) }

    val sortedTeams = remember(standings) {
        allTeams.sortedBy { team ->
            standings.find { s ->
                s.teamName.contains(team.shortName, ignoreCase = true) ||
                team.name.contains(s.teamName, ignoreCase = true)
            }?.position ?: 99
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFFE10600).copy(alpha = 0.15f), Color.Transparent)))
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Column {
                Text("TEAMS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE10600), letterSpacing = 2.sp)
                Text("2026 Season", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("11 constructors · sorted by championship points",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
        }

        if (constructorStandingsResult is com.sana.racedash.data.Result.Error && firebaseStandings.isEmpty()) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Showing preseason data — live sync unavailable",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(sortedTeams) { _, team ->
                val standing = standings.find { s ->
                    s.teamName.contains(team.shortName, ignoreCase = true) ||
                    team.name.contains(s.teamName, ignoreCase = true)
                }
                TeamListRow(
                    team = team,
                    standing = standing,
                    onClick = { onTeamClick(team) },
                    onShareClick = { shareTeam = team }
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }

        shareTeam?.let { team ->
            val standing = standings.find { s ->
                s.teamName.contains(team.shortName, ignoreCase = true) ||
                team.name.contains(s.teamName, ignoreCase = true)
            }
            com.sana.racedash.ui.share.SharePreviewDialog(
                fileLabel = "team_${team.shortName}_standing",
                onDismiss = { shareTeam = null }
            ) {
                com.sana.racedash.ui.share.ConstructorShareCard(team = team, standing = standing)
            }
        }
    }
}

/* ─────────────────────────────────────────────
   TEAM LIST ROW
───────────────────────────────────────────── */

@Composable
fun TeamListRow(
    team: Team,
    standing: ConstructorStanding?,
    onShareClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val posColor = when (standing?.position) {
        1 -> Color(0xFFFFD700); 2 -> Color(0xFFC0C0C0); 3 -> Color(0xFFCD7F32)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row {
            Box(
                Modifier.width(4.dp).fillMaxHeight()
                    .background(
                        Brush.verticalGradient(listOf(team.color, team.accentColor.copy(alpha = 0.5f))),
                        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
                    )
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (standing != null) standing.position.toString() else "—",
                        fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = posColor, textAlign = TextAlign.Center
                    )
                    if (standing != null) MoveChip(standing.movement)
                }
                Spacer(Modifier.width(10.dp))
                TeamCarImage(team.id, Modifier.width(76.dp).height(32.dp)) { Text(team.nationalityFlag, fontSize = 20.sp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(team.shortName, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (team.championships > 0) {
                            Spacer(Modifier.width(6.dp))
                            Surface(shape = RoundedCornerShape(4.dp), color = Color(0xFFFFD700).copy(alpha = 0.18f)) {
                                Text("${team.championships}✕", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFFD700), modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                            }
                        }
                    }
                    Text(team.powerUnit, fontSize = 12.sp, color = team.color, fontWeight = FontWeight.Medium)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(standing?.points ?: "0", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("PTS", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), letterSpacing = 0.8.sp)
                }
                if (onShareClick != null) {
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onShareClick) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share team standing",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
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
    onBack: () -> Unit
) {
    // Get standing from Firebase constructor standings
    val standing = constructorStandings.find { s ->
        s.teamName.contains(team.shortName, ignoreCase = true) ||
        team.name.contains(s.teamName, ignoreCase = true) ||
        s.teamName.lowercase().contains(team.id.lowercase())
    }

    // Get both drivers for this team from driver standings
    val teamDrivers = driverStandings.filter { d ->
        d.constructorName.contains(team.shortName, ignoreCase = true) ||
        team.name.contains(d.constructorName, ignoreCase = true)
    }.sortedBy { it.position }

    // Build race history from Firebase resultsByRound
    val raceHistory = remember(resultsByRound, team.id) {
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
                val best = teamResults.filter { it.isClassifiedFinish }.minOfOrNull { it.position }
                TeamRacePoints(race.round, race.shortName, race.flagEmoji, pts, best)
            }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(team.shortName, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            /* Hero */
            item {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.fillMaxWidth().height(170.dp)
                            .background(Brush.verticalGradient(listOf(team.color.copy(alpha = 0.4f), Color.Transparent)))
                    ) {
                        TeamCarImage(team.id, Modifier.align(Alignment.BottomEnd).fillMaxWidth(0.62f).height(72.dp).padding(bottom = 6.dp, end = 8.dp))
                        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                            Column {
                                Text(team.shortName, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                                Text(team.name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                                Spacer(Modifier.height(6.dp))
                                Text(team.base, fontSize = 13.sp, color = team.color, fontWeight = FontWeight.Medium)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(team.nationalityFlag, fontSize = 28.sp)
                                if (team.championships > 0) {
                                    Spacer(Modifier.height(6.dp))
                                    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFFFD700).copy(alpha = 0.18f)) {
                                        Text("${team.championships}✕ WCC", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFFD700), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            /* 2026 Standing */
            if (standing != null) {
                item {
                    TeamDetailSectionHeader("2026 Constructor Standing")
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceAround) {
                            TeamStatBox("Position", "P${standing.position}")
                            TeamStatBox("Points", standing.points)
                            TeamStatBox("Wins", standing.wins)
                        }
                    }
                }
            }

            /* Drivers */
            if (teamDrivers.isNotEmpty()) {
                item { TeamDetailSectionHeader("2026 Drivers") }
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            teamDrivers.forEachIndexed { index, driver ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Position badge
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = when (driver.position) {
                                            1 -> Color(0xFFFFD700).copy(alpha = 0.15f)
                                            2 -> Color(0xFFC0C0C0).copy(alpha = 0.15f)
                                            3 -> Color(0xFFCD7F32).copy(alpha = 0.15f)
                                            else -> team.color.copy(alpha = 0.1f)
                                        }
                                    ) {
                                        Text(
                                            text = "P${driver.position}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when (driver.position) {
                                                1 -> Color(0xFFFFD700)
                                                2 -> Color(0xFFC0C0C0)
                                                3 -> Color(0xFFCD7F32)
                                                else -> team.color
                                            },
                                            modifier = Modifier.padding(
                                                horizontal = 8.dp, vertical = 4.dp
                                            )
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    // Driver name
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "${driver.firstName} ${driver.lastName.uppercase()}",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = driver.driverCode,
                                            fontSize = 11.sp,
                                            color = team.color,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    // Points
                                    Text(
                                        text = "${formatTeamPoints(driver.points)} pts",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                                if (index < teamDrivers.lastIndex) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                                        modifier = Modifier.padding(vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            /* Race-by-race points */
            item { TeamDetailSectionHeader("Points Per Race — 2026") }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    if (raceHistory.isEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text("No completed races yet", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                        }
                    } else {
                        Column(Modifier.padding(16.dp)) {
                            val total = raceHistory.sumOf { it.points }
                            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${raceHistory.size} races", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                                Text("${"%.0f".format(total)} pts total", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = team.color)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                            Spacer(Modifier.height(10.dp))
                            raceHistory.forEachIndexed { i, rp ->
                                TeamRacePointsRow(rp = rp, teamColor = team.color)
                                if (i < raceHistory.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f), modifier = Modifier.padding(vertical = 6.dp))
                            }
                        }
                    }
                }
            }

            /* Team Info */
            item { TeamDetailSectionHeader("Team Info") }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        listOf(
                            "Team Principal" to team.teamPrincipal,
                            "Power Unit"     to team.powerUnit,
                            "Founded"        to team.founded.toString(),
                            "Base"           to team.base,
                            "Championships"  to team.championships.toString(),
                            "Race Wins"      to team.wins.toString(),
                            "Pole Positions" to team.poles.toString()
                        ).forEachIndexed { i, (label, value) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                                Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (i < 6) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        }
                    }
                }
            }

            /* Drivers */
            item { TeamDetailSectionHeader("2026 Drivers") }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        team.drivers.forEach { name ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).background(team.color, shape = RoundedCornerShape(4.dp)))
                                Spacer(Modifier.width(10.dp))
                                Text(name, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }

            /* About */
            item { TeamDetailSectionHeader("About") }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Text(team.bio, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f), lineHeight = 22.sp, modifier = Modifier.padding(16.dp))
                }
            }

            /* Full History */
            item { TeamDetailSectionHeader("Team History") }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        team.history.trim().split("\n\n").forEach { paragraph ->
                            Text(paragraph.trim(), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f), lineHeight = 23.sp)
                        }
                    }
                }
            }
        }
    }
}

/* ─────────────────────────────────────────────
   TEAM RACE POINTS ROW
───────────────────────────────────────────── */

@Composable
fun TeamRacePointsRow(rp: TeamRacePoints, teamColor: Color) {
    val posLabel = when (rp.bestPosition) { 1 -> "🥇 P1"; 2 -> "🥈 P2"; 3 -> "🥉 P3"; null -> "—"; else -> "P${rp.bestPosition}" }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(rp.flag, fontSize = 16.sp, modifier = Modifier.width(24.dp))
        Spacer(Modifier.width(8.dp))
        Text(rp.raceShort, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(posLabel, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), modifier = Modifier.width(52.dp), textAlign = TextAlign.Center)
        Surface(shape = RoundedCornerShape(6.dp), color = if (rp.points > 0) teamColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)) {
            Text(
                if (rp.points > 0) "+${"%.0f".format(rp.points)}" else "0",
                fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = if (rp.points > 0) teamColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

/* ─────────────────────────────────────────────
   HELPERS
───────────────────────────────────────────── */

@Composable fun TeamStatBox(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
    }
}

fun formatTeamPoints(points: Float): String {
    return if (points % 1 == 0f) points.toInt().toString() else points.toString()
}

@Composable fun TeamDetailSectionHeader(text: String) {
    Text(text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
        letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
}
