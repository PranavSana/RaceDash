package com.sana.racedash

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*

/** One career surface for current and archive identities. Current data is supplied by wrappers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CareerProfileScreen(
    profile: CareerProfile,
    onBack: () -> Unit,
    onRetry: () -> Unit = {},
    onDriver: (String) -> Unit = {},
    onConstructor: (String) -> Unit = {},
    imageUrls: List<String> = emptyList(),
    currentSummary: @Composable () -> Unit = {},
    currentDetails: @Composable () -> Unit = {},
    onShare: (() -> Unit)? = null,
    teamColor: Color? = null
) {
    val context = LocalContext.current
    var allSeasons by rememberSaveable(profile.identity.id) { mutableStateOf(false) }
    var allPeople by rememberSaveable(profile.identity.id) { mutableStateOf(false) }
    var allFacts by rememberSaveable(profile.identity.id) { mutableStateOf(false) }
    val seasons = remember(profile.seasons) { profile.seasons.sortedByDescending { it.year } }
    val debut = seasons.lastOrNull()?.year
    val brand = remember(profile.kind, profile.identity, seasons) {
        val team = if (profile.kind == ProfileKind.CONSTRUCTOR) profile.identity.name else seasons.firstOrNull()?.teams?.lastOrNull()?.name
        team?.let { ConstructorBrand.resolve(it) }
    }
    val accent = teamColor ?: brand?.color ?: RD.secondary
    val portraits = remember(imageUrls, profile.identity, profile.kind, seasons) {
        val latest = seasons.firstOrNull()
        if (imageUrls.isEmpty() && profile.kind == ProfileKind.DRIVER && latest != null) {
            HeadshotUrls.candidates(latest.teams.lastOrNull()?.name.orEmpty(), "", latest.year, profile.identity.name)
        } else imageUrls
    }
    val roster = remember(seasons, profile.kind) {
        seasons.flatMap { if (profile.kind == ProfileKind.DRIVER) it.teams else it.drivers }.distinctBy { it.id }
    }
    val openSource: (String) -> Unit = { url ->
        val uri = url.toUri()
        if (uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
            } catch (_: ActivityNotFoundException) { /* No browser installed; retain the profile. */ }
        }
    }
    Column(Modifier.fillMaxSize()) {
        RDTopBar(if (profile.kind == ProfileKind.DRIVER) "Driver profile" else "Constructor profile", onBack,
            onShare = onShare, shareLabel = if (profile.kind == ProfileKind.DRIVER) "Share driver" else "Share team")
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("career-content"),
            contentPadding = PaddingValues(bottom = 40.dp)
        ) {
            item(key = "identity", contentType = "identity") {
                Row(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (profile.kind == ProfileKind.DRIVER && (portraits.isNotEmpty() || profile.identity.code != null || profile.active)) {
                        RDPortrait(portraits, profile.identity.code.orEmpty(), accent,
                            Modifier.padding(end = 16.dp).size(64.dp), classic = debut != null && debut <= 1969,
                            canonicalId = profile.identity.id)
                    } else if (profile.kind == ProfileKind.CONSTRUCTOR && brand != null && brand.lightLogo != 0) {
                        TeamLogo(brand, Modifier.padding(end = 16.dp).size(64.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        if (brand != null) Box(Modifier.width(36.dp).height(4.dp).background(accent))
                        Text(profile.identity.name, color = RD.ink, fontSize = 34.sp, fontWeight = FontWeight.Medium,
                            letterSpacing = (-1).sp, lineHeight = 38.sp,
                            modifier = Modifier.padding(top = 8.dp).testTag("career-name").semantics { heading() })
                        profile.identity.code?.takeIf { it.isNotBlank() }?.let {
                            Text(it, color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
                CareerSummary(profile, seasons)
            }
            if (profile.active) item(key = "current-summary", contentType = "current-summary") { currentSummary() }
            if (profile.loading || profile.message != null) item(key = "coverage-state", contentType = "state") {
                Column(Modifier.padding(horizontal = ScreenPadding, vertical = 12.dp)) {
                    Text(profile.message ?: "Loading recent seasons…", color = RD.secondary, fontSize = 13.sp)
                    if (!profile.loading && profile.message != null && profile.retryable) TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Retry recent seasons", color = if (RD.dark) RD.RedHi else RD.Red)
                    }
                }
            }
            if (seasons.isNotEmpty()) {
                item(key = "timeline-heading", contentType = "heading") { CareerHeading("Season by season") }
                items(if (allSeasons) seasons else seasons.take(4), key = { "season-${it.year}" }, contentType = { "season" }) { season ->
                    CareerSeasonRow(season, profile.kind, onDriver, onConstructor)
                }
                if (seasons.size > 4) item(key = "timeline-expand", contentType = "expand") {
                    CareerExpand(if (allSeasons) "Fewer seasons" else "Show all seasons", { allSeasons = !allSeasons })
                }
            } else if (!profile.loading) item(key = "empty-history", contentType = "state") {
                Text("Season history is unavailable.", color = RD.secondary, fontSize = 14.sp, modifier = Modifier.padding(ScreenPadding))
            }
            if (roster.isNotEmpty()) {
                item(key = "roster-heading", contentType = "heading") { CareerHeading(if (profile.kind == ProfileKind.DRIVER) "Teams raced for" else "Drivers") }
                items(if (allPeople) roster else roster.take(8), key = { "roster-${it.id}" }, contentType = { "identity-link" }) { identity ->
                    CareerIdentityLink(identity, "roster-${identity.id}", if (profile.kind == ProfileKind.DRIVER) onConstructor else onDriver)
                }
                if (roster.size > 8) item(key = "roster-expand", contentType = "expand") {
                    CareerExpand(if (allPeople) "Show fewer" else if (profile.kind == ProfileKind.DRIVER) "All teams" else "All drivers", { allPeople = !allPeople })
                }
            }
            if (profile.facts.isNotEmpty()) {
                item(key = "facts-heading", contentType = "heading") { CareerHeading("Did you know?") }
                items(if (allFacts) profile.facts else profile.facts.take(3), key = { "fact-${it.id}" }, contentType = { "fact" }) { fact ->
                    CareerFactRow(fact, openSource)
                }
                if (profile.facts.size > 3) item(key = "facts-expand", contentType = "expand") {
                    CareerExpand(if (allFacts) "Fewer facts" else "More facts", { allFacts = !allFacts })
                }
            }
            if (profile.active) item(key = "current-details", contentType = "current-details") { currentDetails() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CareerSummary(profile: CareerProfile, seasons: List<CareerSeason>) {
    val contested = seasons.filter { profile.kind == ProfileKind.DRIVER || it.year >= 1958 }
    val stats = buildList {
        if (contested.isNotEmpty()) add(Triple("titles", "Championships", profile.championships.toString()))
        fun metric(key: String, title: String, read: (CareerSeason) -> Int?) {
            val known = seasons.mapNotNull(read)
            if (known.isEmpty()) return
            val label = if (known.size == seasons.size) title else "$title · ${known.size}/${seasons.size} seasons"
            add(Triple(key, label, known.sum().toString()))
        }
        metric("wins", "Wins") { it.wins }
        if (profile.kind == ProfileKind.DRIVER) metric("podiums", "Podiums") { it.podiums }
        metric("qualifying", "Qualifying P1s") { it.qualifyingFirsts }
    }
    Column(Modifier.padding(horizontal = ScreenPadding)) {
        Text(if (profile.complete) "Career record" else "Recorded history", color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(profile.coverageLabel, color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        if (stats.isNotEmpty()) FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), maxItemsInEachRow = 2,
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            stats.forEach { (id, label, value) ->
                Column(Modifier.weight(1f).testTag("career-stat-$id").semantics(mergeDescendants = true) {}) {
                    Text(value, color = RD.ink, fontSize = 24.sp, lineHeight = 30.sp)
                    Text(label, color = RD.secondary, fontSize = 12.sp, lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 4.dp).testTag("career-stat-label-$id"))
                }
            }
        }
        if (seasons.isNotEmpty()) {
            val best = profile.bestChampionshipPosition
            Text(listOfNotNull(plural(seasons.size, "season"), best?.let { "Best P$it" }).joinToString(" · "),
                color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp, bottom = 20.dp))
        }
        HorizontalDivider(color = RD.hair)
    }
}

@Composable
private fun CareerHeading(title: String) {
    Text(title.uppercase(), color = RD.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 20.dp).semantics { heading() })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CareerSeasonRow(season: CareerSeason, kind: ProfileKind, onDriver: (String) -> Unit, onConstructor: (String) -> Unit) {
    var allDrivers by rememberSaveable(season.year) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 12.dp)) {
        Text(season.year.toString(), color = RD.ink, fontSize = 24.sp, fontWeight = FontWeight.Medium)
        if (kind == ProfileKind.DRIVER && season.teams.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                season.teams.forEach { team ->
                    Box(Modifier.testTag("season-team-${season.year}-${team.id}")
                        .clickable { onConstructor(team.id) }.heightIn(min = 48.dp).padding(vertical = 12.dp)) {
                        Text(team.name, color = RD.ink, fontSize = 14.sp,
                            modifier = Modifier.testTag("season-team-name-${season.year}-${team.id}"))
                    }
                }
            }
        }
        val noChampionship = kind == ProfileKind.CONSTRUCTOR && season.year < 1958
        val record = buildList {
            if (noChampionship) add("Championship not contested")
            else season.position?.let { add(if (it == 1 && season.completed) "Champion" else "P$it") }
            if (!noChampionship) season.points?.let {
                val points = standingPointsLabel(it)
                if (points != "—") add(if (points == "1") "1 pt" else "$points pts")
            }
            season.wins?.let { add(plural(it, "win")) }
            if (!season.completed) add("In progress")
        }
        // Keep the pre-1958 state independently discoverable and never imply a championship P1.
        if (noChampionship) {
            Text("Championship not contested", color = RD.secondary, fontSize = 13.sp)
            season.wins?.let { Text(plural(it, "win"), color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        } else Text(record.joinToString(" · "), color = RD.secondary, fontSize = 13.sp, lineHeight = 20.sp,
            modifier = Modifier.testTag("season-record-${season.year}"))
        val details = listOfNotNull(
            season.entries?.let { plural(it, "entry", "entries") },
            season.qualifyingFirsts?.let { plural(it, "qualifying P1") }
        )
        if (details.isNotEmpty()) Text(details.joinToString(" · "), color = RD.secondary, fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp))
        season.lapsLed?.let { Caption("${plural(it, "lap")} led in published timing") }
        if (season.substituteEntries > 0) Caption("Substitute · ${plural(season.substituteEntries, "entry", "entries")}")
        if (kind == ProfileKind.CONSTRUCTOR && season.drivers.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                (if (allDrivers) season.drivers else season.drivers.take(3)).forEach { driver ->
                    Box(Modifier.clickable { onDriver(driver.id) }.heightIn(min = 48.dp).padding(vertical = 12.dp)) {
                        Text(driver.name, color = RD.ink, fontSize = 13.sp, lineHeight = 20.sp)
                    }
                }
            }
            if (season.drivers.size > 3) TextButton(onClick = { allDrivers = !allDrivers }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (allDrivers) "Fewer drivers" else "All ${season.drivers.size} drivers", color = if (RD.dark) RD.RedHi else RD.Red)
            }
        }
        HorizontalDivider(color = RD.hair, modifier = Modifier.padding(top = 14.dp))
    }
}

@Composable
private fun CareerIdentityLink(identity: ProfileIdentity, tag: String, onClick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onClick(identity.id) }.heightIn(min = 48.dp).testTag(tag)) {
        Text(identity.name, color = RD.ink, fontSize = 14.sp, lineHeight = 21.sp,
            modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 14.dp))
        HorizontalDivider(color = RD.hair, modifier = Modifier.padding(horizontal = ScreenPadding))
    }
}

@Composable
private fun CareerExpand(label: String, onClick: () -> Unit) {
    PillButton(label, onClick, Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 8.dp), primary = false)
}

@Composable
private fun CareerFactRow(fact: ProfileFact, openSource: (String) -> Unit) {
    var expanded by rememberSaveable(fact.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding)) {
        Column(Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 48.dp)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }.padding(vertical = 12.dp)) {
            Text(fact.title.ifBlank { "Historical fact" }, color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(fact.text, color = RD.secondary, fontSize = 14.sp, lineHeight = 22.sp,
                modifier = Modifier.padding(top = 8.dp).testTag("fact-text-${fact.id}"))
        }
        if (expanded) {
            fact.detail?.takeIf { it.isNotBlank() }?.let { Text(it, color = RD.secondary, fontSize = 14.sp, lineHeight = 22.sp, modifier = Modifier.padding(bottom = 8.dp)) }
            fact.sources.forEachIndexed { index, source ->
                TextButton(onClick = { openSource(source.url) }, modifier = Modifier.heightIn(min = 48.dp).testTag("fact-source-${fact.id}-$index")) {
                    Text("Source · ${source.title}", color = RD.Red, fontSize = 13.sp)
                }
            }
        }
        HorizontalDivider(color = RD.hair)
    }
}
