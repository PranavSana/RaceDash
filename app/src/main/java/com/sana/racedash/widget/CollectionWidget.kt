package com.sana.racedash.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.*
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.action.actionStartActivity as intentStartActivity
import androidx.glance.layout.*
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.FontFamily
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.color.ColorProvider as dayNightColor
import com.sana.racedash.*
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.ui.components.TeamCarbonPlate
import com.sana.racedash.ui.theme.getTeamColorById
import kotlinx.coroutines.flow.first

/** All picker providers render the same public snapshot; rendering never opens a network request. */
open class CollectionWidget(val kind: WidgetKind) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetData.read(context)
        val settingsFlow = SettingsPreferences(context).settings
        val initialSettings = settingsFlow.first()
        val previous = WidgetData.readPrior(context)
        val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val fontScale = context.resources.configuration.fontScale
        provideContent {
            // An active Glance session can render updates without calling provideGlance again.
            val settings by settingsFlow.collectAsState(initialSettings)
            val colors = WidgetColors(settings.themeMode.resolve(systemDark), system = settings.themeMode == ThemeMode.SYSTEM)
            CollectionContent(context, kind, snapshot, selectionForWidget(currentState<Preferences>(), kind), colors, fontScale,
                resultsHeld = settings.heldRace() != null, previous = previous)
        }
    }
}

private val LocalWidgetColors = staticCompositionLocalOf { WidgetColors(ThemeMode.GREY) }

internal class WidgetColors(mode: ThemeMode, private val system: Boolean = false) {
    val light = mode == ThemeMode.LIGHT
    val surface = when (mode) {
        ThemeMode.AMOLED -> Color(0xFF0A0A0A)
        ThemeMode.LIGHT -> Color.White
        else -> Color(0xFF27282C)
    }
    val ink = if (light) Color(0xFF111113) else Color.White
    val secondary = if (light) Color(0xFF57575F) else Color(0xFFB9BAC2)
    val line = if (light) Color(0xFFE0E0E5) else Color(0xFF44454B)
    val accent = if (light) Color(0xFFC70000) else Color(0xFFFF9A90)
    val panel = if (light) Color(0xFFF3F3F5) else Color(0xFF1A1B1E)

    fun provider(color: Color): ColorProvider {
        if (!system) return ColorProvider(color)
        return when (color) {
            surface -> dayNightColor(Color.White, Color(0xFF27282C))
            ink -> dayNightColor(Color(0xFF111113), Color.White)
            secondary -> dayNightColor(Color(0xFF57575F), Color(0xFFB9BAC2))
            line -> dayNightColor(Color(0xFFE0E0E5), Color(0xFF44454B))
            accent -> dayNightColor(Color(0xFFC70000), Color(0xFFFF9A90))
            panel -> dayNightColor(Color(0xFFF3F3F5), Color(0xFF1A1B1E))
            else -> ColorProvider(color)
        }
    }
}

private fun WidgetSnapshot.upcoming(now: Long, selected: String? = null): WidgetRace? {
    return nextWidgetRace(if (selected == null) races else races.filter { it.id.toString() == selected }, now)
}

private fun WidgetSnapshot.driver(selected: String?) = drivers.find { it.id == selected || it.code == selected }
private fun WidgetSnapshot.team(selected: String?) = teams.find { it.id == selected || mapConstructorId(it.name) == selected }

@Composable
internal fun CollectionContent(context: Context, kind: WidgetKind, data: WidgetSnapshot, selected: String?, c: WidgetColors, fontScale: Float, preview: Boolean = false, resultsHeld: Boolean = false, previous: WidgetSnapshot? = null) {
    val size = LocalSize.current
    val now = System.currentTimeMillis()
    val small = size.height.value < 155 * fontScale
    val narrow = size.width.value < 245
    val driver = data.driver(selected)
    val team = data.team(selected)
    val champion = data.champions.find { it.id == selected }
    val race = data.upcoming(now, if (kind == WidgetKind.COUNTDOWN) selected else null)
    val action = widgetAction(context, kind, data, driver, team, champion, race)
    CompositionLocalProvider(LocalWidgetColors provides c) {
    Column(GlanceModifier.fillMaxSize().background(c.provider(c.surface)).cornerRadius(22.dp)
        .clickable(action).padding(if (small) 10.dp else if (narrow) 12.dp else 15.dp)) {
        val resultWidgets = setOf(WidgetKind.LAST_SESSION, WidgetKind.WDC_COMPACT, WidgetKind.WCC_COMPACT,
            WidgetKind.DRIVERS_STANDINGS, WidgetKind.TEAMS_STANDINGS, WidgetKind.FAVOURITE_DRIVER,
            WidgetKind.FAVOURITE_TEAM, WidgetKind.DRIVER_TIMELINE, WidgetKind.TEAM_MINI)
        if (resultsHeld && kind in resultWidgets) {
            Empty("Results held", "Open RaceDash to reveal", c)
        } else if (data.races.isEmpty() && kind in listOf(WidgetKind.NEXT_RACE, WidgetKind.COUNTDOWN, WidgetKind.WEEKEND_SCHEDULE)) {
            if (!small) Heading(kind.title, data.season.toString(), c)
            Empty("Calendar unavailable", "Open RaceDash to refresh the published calendar.", c)
        } else when (kind) {
            WidgetKind.TEAM_MINI -> TeamMini(context, team, selected, c, size.height.value < 90 * fontScale)
            WidgetKind.WCC_COMPACT, WidgetKind.WDC_COMPACT, WidgetKind.DRIVERS_STANDINGS, WidgetKind.TEAMS_STANDINGS ->
                Leaderboard(kind, data, c, fontScale)
            WidgetKind.NEXT_RACE -> NextRace(context, race, data.season, now, c, size.height.value < 95 * fontScale)
            WidgetKind.COUNTDOWN -> RaceCountdown(context, race, selected, data.season, now, c, small, fontScale)
            WidgetKind.WEEKEND_SCHEDULE -> Weekend(context, race, data.season, now, c, fontScale)
            WidgetKind.FAVOURITE_DRIVER, WidgetKind.FAVOURITE_TEAM -> {
                val isDriver = kind == WidgetKind.FAVOURITE_DRIVER
                val current = if (isDriver) driver else team
                val prior = if (current == null) {
                    if (isDriver) previous?.driver(selected) else previous?.team(selected)
                } else null
                val grid = if (isDriver) data.gridDriverIds else data.gridTeamIds
                val priorSeason = previous?.season?.takeIf { prior != null }
                val onGrid = grid.takeIf { it.isNotEmpty() && selected != null }?.let {
                    selected in it || prior?.id in it || prior?.code in it
                }
                Favourite(context, current ?: prior, kind, selected, data.season, c, small, priorSeason, onGrid)
            }
            WidgetKind.CHAMPION -> Champion(champion, c, small)
            WidgetKind.DRIVER_TIMELINE -> Timeline(driver, data, c, small)
            WidgetKind.LAST_SESSION -> LastSession(data, c, fontScale)
            WidgetKind.SEASON_PROGRESS -> SeasonProgress(data, c, small)
        }
        if (!small && data.updatedAt > 0 && kind != WidgetKind.CHAMPION) {
            if (kind in listOf(WidgetKind.WCC_COMPACT, WidgetKind.WDC_COMPACT, WidgetKind.DRIVERS_STANDINGS,
                    WidgetKind.TEAMS_STANDINGS, WidgetKind.LAST_SESSION, WidgetKind.SEASON_PROGRESS)) {
                Spacer(GlanceModifier.defaultWeight())
            }
            Label(if (preview) "Preview · illustrative data" else "Snapshot ${widgetLocalTime(data.updatedAt, "d MMM · HH:mm")}", c.secondary, 10)
        }
    }
    }
}

private fun widgetAction(context: Context, kind: WidgetKind, data: WidgetSnapshot, driver: WidgetStanding?, team: WidgetStanding?,
                         champion: WidgetChampion?, race: WidgetRace?): Action {
    val target: DeepLinkTarget? = when (kind) {
        WidgetKind.TEAM_MINI, WidgetKind.FAVOURITE_TEAM -> team?.let { DeepLinkTarget.Team(it.id) }
        WidgetKind.FAVOURITE_DRIVER, WidgetKind.DRIVER_TIMELINE -> driver?.let { DeepLinkTarget.Driver(it.id) }
        WidgetKind.CHAMPION -> champion?.let { DeepLinkTarget.Driver(it.id) }
        WidgetKind.NEXT_RACE, WidgetKind.COUNTDOWN, WidgetKind.WEEKEND_SCHEDULE -> race?.let { DeepLinkTarget.Race(RaceIdentity(data.season, it.round)) }
        WidgetKind.LAST_SESSION -> data.lastSession?.let { last -> data.races.find { it.id == last.raceId } }
            ?.let { DeepLinkTarget.Race(RaceIdentity(data.season, it.round)) }
        WidgetKind.SEASON_PROGRESS -> DeepLinkTarget.Season(data.season)
        else -> null
    }
    if (target != null) return intentStartActivity(Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        this.data = Uri.parse(DeepLink.build(target))
    })
    val destination = when (kind) {
        WidgetKind.WCC_COMPACT, WidgetKind.TEAMS_STANDINGS, WidgetKind.TEAM_MINI, WidgetKind.FAVOURITE_TEAM -> "teams"
        WidgetKind.WDC_COMPACT, WidgetKind.DRIVERS_STANDINGS, WidgetKind.FAVOURITE_DRIVER, WidgetKind.DRIVER_TIMELINE, WidgetKind.CHAMPION -> "drivers"
        else -> "home"
    }
    return actionStartActivity<MainActivity>(actionParametersOf(WIDGET_DESTINATION_KEY to destination))
}

@Composable private fun Label(text: String, color: Color, size: Int = 12, bold: Boolean = false,
                              modifier: GlanceModifier = GlanceModifier, lines: Int = 1, align: TextAlign = TextAlign.Start) {
    Text(text, modifier, style = TextStyle(color = LocalWidgetColors.current.provider(color), fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontFamily = FontFamily("sans-serif-condensed"), textAlign = align), maxLines = lines)
}

@Composable private fun Heading(title: String, meta: String, c: WidgetColors) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.width(3.dp).height(12.dp).background(c.provider(c.accent))) {}
        Spacer(GlanceModifier.width(7.dp))
        Label(title.uppercase(), c.ink, 11, true, GlanceModifier.defaultWeight())
        Label(meta, c.secondary, 11)
    }
    Spacer(GlanceModifier.height(8.dp))
}

@Composable private fun Rule(c: WidgetColors) { Box(GlanceModifier.fillMaxWidth().height(1.dp).background(c.provider(c.line))) {} }

@Composable private fun Empty(title: String, detail: String, c: WidgetColors) {
    val small = LocalSize.current.height.value < 100
    if (small) { Label(title, c.ink, 14, true, lines = 1); return }
    Label(title, c.ink, 17, true, lines = 2)
    Spacer(GlanceModifier.height(6.dp))
    Label(detail, c.secondary, 12, lines = 3)
}

@Composable private fun Stat(value: String, title: String, c: WidgetColors, modifier: GlanceModifier = GlanceModifier) {
    Column(modifier) { Label(value, c.ink, 23, true); Label(title, c.secondary, 11) }
}

@Composable private fun Identity(code: String, color: Color, c: WidgetColors, large: Boolean = true) {
    Box(GlanceModifier.width(if (large) 100.dp else 64.dp).fillMaxHeight().background(c.provider(c.panel)).cornerRadius(14.dp), contentAlignment = Alignment.Center) {
        Image(ImageProvider(WidgetArtwork.identity(color, c.light)), null, GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Label(code.take(3).uppercase(), c.ink, if (large) 30 else 20, true)
    }
}

@Composable private fun TeamMini(context: Context, team: WidgetStanding?, selected: String?, c: WidgetColors, small: Boolean) {
    if (team == null) { Empty(if (selected == null) "Choose a team" else "Team unavailable", "Hold widget → Configure", c); return }
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.width(4.dp).fillMaxHeight().background(getTeamColorById(mapConstructorId(team.name)))) {}
        Spacer(GlanceModifier.width(8.dp))
        val logo = WidgetArtwork.logo(context, team.id)
        if (logo != 0 && LocalSize.current.width.value >= 160 && LocalSize.current.height.value >= 70) {
            TeamArtwork(logo, team.name, c, GlanceModifier.size(34.dp), 3)
            Spacer(GlanceModifier.width(7.dp))
        }
        Column(GlanceModifier.defaultWeight()) {
            Label(team.name, c.ink, 16, true)
            if (LocalSize.current.height.value >= 80) Label("${team.rank?.let { "P$it" } ?: "—"} · ${widgetPoints(team.points)} pts", c.secondary, 12)
            if (!small) Label(team.drivers.joinToString(" / ").let { if (it.isBlank()) "Roster unavailable" else "Season · $it" }, c.secondary, 11)
        }
    }
}

@Composable private fun Leaderboard(kind: WidgetKind, data: WidgetSnapshot, c: WidgetColors, fontScale: Float) {
    val teams = kind in listOf(WidgetKind.WCC_COMPACT, WidgetKind.TEAMS_STANDINGS)
    val compact = kind in listOf(WidgetKind.WCC_COMPACT, WidgetKind.WDC_COMPACT)
    val rows = if (teams) data.teams else data.drivers
    Heading(if (teams) "WCC" else "WDC", data.season.toString(), c)
    if (rows.isEmpty()) { Empty("Standings unpublished", "Official championship points appear after publication.", c); return }
    val secondary = !compact && LocalSize.current.height.value > 205 * fontScale
    val count = widgetRowCount(LocalSize.current.height.value, fontScale, compact, secondary)
    Column {
    rows.sortedBy { it.rank ?: Int.MAX_VALUE }.take(count).forEachIndexed { index, row ->
        Row(GlanceModifier.fillMaxWidth().padding(vertical = if (compact) 3.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(row.rank?.toString()?.padStart(2, '0') ?: "—", c.secondary, 12, modifier = GlanceModifier.width(24.dp))
            Box(GlanceModifier.width(if (teams) 4.dp else 2.dp).height(18.dp).background(getTeamColorById(mapConstructorId(row.team)))) {}
            Spacer(GlanceModifier.width(7.dp))
            Column(GlanceModifier.defaultWeight()) {
                Label(if (compact && !teams) row.code else row.name, c.ink, if (compact) 12 else 14, true)
                if (secondary) Label(if (teams) row.drivers.joinToString(" / ") else row.team, c.secondary, 10)
            }
            Spacer(GlanceModifier.width(4.dp))
            Label(widgetPoints(row.points), c.ink, if (compact) 13 else 16, true, align = TextAlign.End)
            if (!compact) Label("  PTS", c.secondary, 10)
        }
        if (index < minOf(count, rows.size) - 1) Rule(c)
    }
    }
}

@Composable private fun NextRace(context: Context, race: WidgetRace?, season: Int, now: Long, c: WidgetColors, small: Boolean) {
    if (race == null) { Empty("No upcoming Grand Prix", "$season calendar · awaiting the next event", c); return }
    val size = LocalSize.current
    val tight = size.height.value < 75
    val track = if (!small && size.width.value >= 320) WidgetArtwork.circuit(context, race.venue, c.ink) else null
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        if (track != null) {
            Image(ImageProvider(track), race.venue + " circuit layout", GlanceModifier.width(64.dp).height(48.dp), contentScale = ContentScale.Fit)
            Spacer(GlanceModifier.width(6.dp))
        }
        Column(GlanceModifier.defaultWeight()) {
            if (!tight) Label("R${race.round.toString().padStart(2, '0')}  /  $season", c.accent, 10, true)
            Label(race.shortName.ifBlank { race.name }, c.ink, if (small) 17 else 22, true)
            if (!small) Label(race.venue, c.secondary, 11)
        }
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            val session = race.sessions.filter { it.status !in listOf(SessionStatus.CANCELLED, SessionStatus.POSTPONED, SessionStatus.COMPLETED) && it.start > now }.minByOrNull { it.start }
            if (!small) Label(session?.name ?: "Grand Prix", c.ink, 12, true)
            if (!tight) Label(widgetLocalTime(session?.start ?: race.start, "EEE d MMM"), c.secondary, 11)
            Label(widgetLocalTime(session?.start ?: race.start, if (small) "HH:mm" else "HH:mm z"), c.accent, 14, true)
        }
    }
}

@Composable private fun ColumnScope.RaceCountdown(context: Context, race: WidgetRace?, selected: String?, season: Int, now: Long, c: WidgetColors, small: Boolean, fontScale: Float) {
    Heading("Race countdown", season.toString(), c)
    if (race == null) { Empty(if (selected == null) "No upcoming Grand Prix" else "Selected race is no longer upcoming", "Configure to select another race.", c); return }
    val track = if (LocalSize.current.height.value >= 182 * fontScale) WidgetArtwork.circuit(context, race.venue, c.ink) else null
    Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            if (track != null) TrackImage(track, race.venue, 52)
            if (!small) Label("ROUND ${race.round.toString().padStart(2, '0')}", c.accent, 11, true)
            Label(race.shortName.ifBlank { race.name }, c.ink, if (small || track != null) 18 else 27, true, lines = if (small || track != null) 1 else 2)
            if (!small) Label(race.venue, c.secondary, 11, lines = 2)
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Label(widgetCountdown(race.start, now), c.ink, if (small) 18 else 25, true, lines = 2)
            Label(widgetLocalTime(race.start, "d MMM · HH:mm z"), c.secondary, 11, lines = 2)
            if (!small) Label("Time remaining at refresh", c.secondary, 10)
        }
    }
}

@Composable private fun ColumnScope.Weekend(context: Context, race: WidgetRace?, season: Int, now: Long, c: WidgetColors, fontScale: Float) {
    Heading("Weekend schedule", season.toString(), c)
    if (race == null) { Empty("No upcoming weekend", "The next published Grand Prix schedule will appear here.", c); return }
    val height = LocalSize.current.height.value
    val compact = height < 155 * fontScale
    val track = if (height >= 182 * fontScale) WidgetArtwork.circuit(context, race.venue, c.ink) else null
    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
        Column(GlanceModifier.defaultWeight()) {
            if (track != null) TrackImage(track, race.venue, if (height >= 210 * fontScale) 66 else 48)
            Label("R${race.round.toString().padStart(2, '0')}", c.accent, if (compact || track != null) 20 else 32, true)
            Label(race.shortName, c.ink, if (compact) 16 else 18, true, lines = if (compact || track != null) 1 else 2)
            if (!compact) Label(widgetLocalTime(race.start, "d MMM"), c.secondary, 11)
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            val sessions = race.sessions.filter { it.status != SessionStatus.CANCELLED }
            val rowCount = ((LocalSize.current.height.value - 65 * fontScale) / (32 * fontScale)).toInt().coerceIn(1, 5)
            val future = sessions.filter { it.start + it.durationMinutes * 60_000 > now }
            (future.ifEmpty { sessions }).sortedBy { it.start }.take(rowCount).forEach { session ->
                Column {
                Label(session.name, c.ink, 12, true)
                Label(if (session.status == SessionStatus.POSTPONED) "Postponed · time TBC" else if (session.status == SessionStatus.DELAYED) "Delayed · ${widgetLocalTime(session.start, "EEE HH:mm")}" else widgetLocalTime(session.start, "EEE d · HH:mm"), c.secondary, 10)
                Spacer(GlanceModifier.height(5.dp))
                }
            }
            if (sessions.isEmpty()) Label("Session times unpublished", c.secondary, 12, lines = 2)
        }
    }
}

@Composable private fun TrackImage(track: android.graphics.Bitmap, venue: String, height: Int) {
    Image(ImageProvider(track), venue + " circuit layout", GlanceModifier.fillMaxWidth().height(height.dp), contentScale = ContentScale.Fit)
}

@Composable private fun TeamArtwork(logo: Int, name: String, c: WidgetColors, modifier: GlanceModifier, padding: Int) {
    val backing = if (c.light) modifier else modifier.background(Color(0xFFF3F3F5)).cornerRadius(10.dp)
    Image(ImageProvider(logo), name + " logo", backing.padding(padding.dp), contentScale = ContentScale.Fit)
}

@Composable private fun ColumnScope.Favourite(context: Context, row: WidgetStanding?, kind: WidgetKind, selected: String?, season: Int, c: WidgetColors, small: Boolean, priorSeason: Int? = null, onGrid: Boolean? = null) {
    val isDriver = kind == WidgetKind.FAVOURITE_DRIVER
    Heading(if (isDriver) "Favourite driver" else "Favourite team", season.toString(), c)
    if (row == null) {
        val title = when {
            selected == null -> "Choose your ${if (isDriver) "driver" else "team"}"
            onGrid == false -> "Not on the $season grid"
            else -> "Standings unpublished"
        }
        Empty(title, "Hold widget → Configure to choose again.", c)
        return
    }
    Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
        if (LocalSize.current.width.value >= 300 && !small) {
            val artwork = if (isDriver) WidgetArtwork.portrait(context, row.id) else WidgetArtwork.logo(context, row.id)
            if (artwork == 0 && isDriver) {
                Identity(row.code.ifBlank { row.name.take(3).uppercase() }, getTeamColorById(mapConstructorId(row.team)), c)
            } else if (artwork == 0) {
                val color = getTeamColorById(mapConstructorId(row.team))
                val initials = row.code.ifBlank { row.name }.take(3).uppercase()
                Box(GlanceModifier.width(100.dp).fillMaxHeight().cornerRadius(14.dp), contentAlignment = Alignment.Center) {
                    if (!c.light) Image(ImageProvider(TeamCarbonPlate), null, GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Box(GlanceModifier.fillMaxSize().background(c.provider(c.panel))) {}
                    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Box(GlanceModifier.width(4.dp).fillMaxHeight().background(color)) {}
                        Text(initials, GlanceModifier.defaultWeight(), style = TextStyle(
                            color = c.provider(if (c.light) c.ink else Color.White), fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center), maxLines = 1)
                    }
                }
            } else if (isDriver) {
                val tint = getTeamColorById(mapConstructorId(row.team)).copy(alpha = .12f)
                Box(GlanceModifier.width(100.dp).fillMaxHeight().background(tint).cornerRadius(14.dp)) {
                    Image(ImageProvider(artwork), row.name + " portrait", GlanceModifier.fillMaxSize().cornerRadius(14.dp), contentScale = ContentScale.Crop)
                }
            } else {
                TeamArtwork(artwork, row.name, c, GlanceModifier.width(100.dp).height(78.dp), 8)
            }
            Spacer(GlanceModifier.width(14.dp))
        }
        Column(GlanceModifier.defaultWeight()) {
            Label(row.name, c.ink, if (small) 18 else 22, true, lines = if (small) 1 else 2)
            if (priorSeason != null) {
                val status = if (onGrid == false) "Not on the $season grid" else "$season standings unpublished"
                Label("$status · $priorSeason stats", c.secondary, 11, lines = 2)
            }
            else Label(if (isDriver) row.team else row.drivers.joinToString(" / ").let {
                if (it.isBlank()) "Roster unavailable" else "Season · $it"
            }, c.secondary, 11)
            Spacer(GlanceModifier.height(if (small) 4.dp else 10.dp))
            if (small) Label("${row.rank?.let { "P$it" } ?: "—"} · ${widgetPoints(row.points)} pts", c.ink, 18, true)
            else Row(GlanceModifier.fillMaxWidth()) {
                Stat(row.rank?.let { "P$it" } ?: "—", "Position", c, GlanceModifier.defaultWeight())
                Stat(widgetPoints(row.points), "Points", c, GlanceModifier.defaultWeight())
                if (!small) Stat(widgetPoints(row.wins), "Wins", c, GlanceModifier.defaultWeight())
            }
        }
    }
}

@Composable private fun ColumnScope.Champion(champion: WidgetChampion?, c: WidgetColors, small: Boolean) {
    Heading("World champion", "CAREER", c)
    if (champion == null) { Empty("Choose a champion", "Hold widget → Configure to explore a World Champion’s recorded career.", c); return }
    Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            Label(champion.titles.toString().padStart(2, '0'), c.accent, if (small) 26 else 46, true)
            Label("WORLD TITLES", c.secondary, 10, true)
        }
        Column(GlanceModifier.defaultWeight()) {
            Label(champion.name, c.ink, if (small) 18 else 24, true, lines = 2)
            if (!small) {
                Spacer(GlanceModifier.height(8.dp))
                Label("${champion.wins?.toString() ?: "—"} wins   /   ${champion.podiums?.toString() ?: "—"} podiums", c.secondary, 12)
                Label("${champion.poles?.toString() ?: "—"} qualifying firsts", c.secondary, 11)
            }
        }
    }
    Label(champion.coverage, c.secondary, 10, lines = 2)
}

@Composable private fun ColumnScope.Timeline(driver: WidgetStanding?, data: WidgetSnapshot, c: WidgetColors, small: Boolean) {
    Heading("Driver timeline", "${data.season} · CUMULATIVE PTS", c)
    if (driver == null) { Empty("Choose a driver", "Hold widget → Configure. Official post-round point snapshots appear here.", c); return }
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(driver.name, c.ink, 17, true, GlanceModifier.defaultWeight())
        Label(widgetPoints(driver.points), c.accent, 22, true)
    }
    val points = data.timelines[driver.id].orEmpty()
    if (points.none { it.points != null }) { Label("Official progression unavailable", c.secondary, 12, lines = 2); return }
    Spacer(GlanceModifier.height(6.dp))
    Image(ImageProvider(WidgetArtwork.timeline(points, getTeamColorById(mapConstructorId(driver.team)), c.light)),
        "Cumulative official championship points by round. Gaps are missing snapshots; future rounds are unfilled.",
        GlanceModifier.fillMaxWidth().defaultWeight(), contentScale = ContentScale.FillBounds)
    if (!small) Row(GlanceModifier.fillMaxWidth()) {
        Label("R${points.first().round}", c.secondary, 10, modifier = GlanceModifier.defaultWeight())
        Label("R${points.last().round} · gaps = unavailable", c.secondary, 10)
    }
}

@Composable private fun LastSession(data: WidgetSnapshot, c: WidgetColors, fontScale: Float) {
    val last = data.lastSession
    Heading("Last session", data.season.toString(), c)
    if (last == null) { Empty("No completed classification", "Results appear when a session and its classification are published.", c); return }
    Label("${last.event} · ${last.session}", c.ink, 14, true)
    Label(widgetLocalTime(last.date, "d MMM · HH:mm z"), c.secondary, 10)
    if (last.rows.isEmpty()) { Label("Classification not yet published", c.secondary, 12, lines = 2); return }
    Spacer(GlanceModifier.height(5.dp))
    val count = ((LocalSize.current.height.value - 87 * fontScale) / (22 * fontScale)).toInt().coerceIn(1, 5)
    Column {
    last.rows.take(count).forEach { row ->
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(row.rank?.toString()?.padStart(2, '0') ?: "—", if ((row.rank ?: 99) <= 3) c.accent else c.secondary, 13, true, GlanceModifier.width(27.dp))
            Box(GlanceModifier.width(2.dp).height(14.dp).background(getTeamColorById(mapConstructorId(row.team)))) {}
            Spacer(GlanceModifier.width(5.dp))
            Label(row.name.ifBlank { row.code }, c.ink, 12, (row.rank ?: 99) <= 3, GlanceModifier.defaultWeight())
            if (LocalSize.current.width.value >= 330 && fontScale <= 1.2f) Label(row.team, c.secondary, 10, modifier = GlanceModifier.width(65.dp))
            Spacer(GlanceModifier.width(4.dp))
            Label(row.value ?: "—", c.secondary, 11)
        }
    }
    }
}

@Composable private fun SeasonProgress(data: WidgetSnapshot, c: WidgetColors, small: Boolean) {
    Heading("Season progress", data.season.toString(), c)
    val races = data.races.filter { it.status != SessionStatus.CANCELLED }
    if (races.isEmpty()) { Empty("Calendar unavailable", "Season progress needs a published championship calendar.", c); return }
    val done = races.count { it.status == SessionStatus.COMPLETED }
    val percent = done * 100 / races.size
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label("$percent%", c.ink, if (small) 30 else 44, true, GlanceModifier.defaultWeight())
        Column { Label("$done / ${races.size}", c.accent, 25, true); Label("Grands Prix completed", c.secondary, 11) }
    }
    Spacer(GlanceModifier.height(8.dp))
    Image(ImageProvider(WidgetArtwork.progress(races.map { it.status == SessionStatus.COMPLETED }, c.accent, c.light)),
        "$done of ${races.size} non-cancelled championship rounds completed", GlanceModifier.fillMaxWidth().height(if (small) 16.dp else 34.dp), contentScale = ContentScale.FillBounds)
    if (!small) Label("Published completed status · cancelled rounds excluded", c.secondary, 10, lines = 2)
}
