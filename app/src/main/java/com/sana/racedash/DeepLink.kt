package com.sana.racedash

import android.content.Intent
import com.sana.racedash.community.FAN_LIST_DETAIL_ROUTE
import com.sana.racedash.data.RaceIdentity

/** Everything an external link can point at. IDs are always the app's stable canonical identities. */
sealed interface DeepLinkTarget {
    data class Race(val identity: RaceIdentity) : DeepLinkTarget
    data class Driver(val id: String) : DeepLinkTarget
    data class Team(val id: String) : DeepLinkTarget
    data class Season(val year: Int) : DeepLinkTarget
    data class Community(val identity: RaceIdentity) : DeepLinkTarget
    data class FanList(val id: String) : DeepLinkTarget
}

/**
 * One place that builds, parses, routes and shares external links. Two spellings of the same
 * `<kind>/<canonicalId>` path are accepted: `racedash://<kind>/<id>` and `https://racedash99.web.app/<kind>/<id>`.
 * Parsing is strict on purpose — anything that is not exactly this form is rejected, never guessed.
 */
object DeepLink {
    private const val CUSTOM = "racedash://"
    private const val WEB = "https://racedash99.web.app/"
    // ponytail: flip to true only after Hosting is deployed with assetlinks.json carrying the distribution
    // signing SHA-256 (see hosting/); until then shared https links would land on a "Site Not Found" page.
    private const val SHARE_HTTPS = false
    // Career-profile IDs (e.g. max_verstappen, red_bull, modern-oliver-bearman): never needs URL-encoding.
    private val PROFILE_ID = Regex("[a-z0-9][a-z0-9_-]{0,63}")
    private val FAN_LIST_ID = Regex("[a-f0-9]{32}")
    private val YEAR = Regex("[0-9]{4}")
    private val SEASONS = 1950..2100 // same lower bound as RaceIdentity; whether a season has data is the Races tab's job

    private fun path(target: DeepLinkTarget): String = when (target) {
        is DeepLinkTarget.Race -> "race/${target.identity.id}"
        is DeepLinkTarget.Driver -> "driver/${target.id}"
        is DeepLinkTarget.Team -> "team/${target.id}"
        is DeepLinkTarget.Season -> "season/${target.year}"
        is DeepLinkTarget.Community -> "community/${target.identity.id}"
        is DeepLinkTarget.FanList -> "list/${target.id}"
    }

    fun build(target: DeepLinkTarget): String = CUSTOM + path(target)
    fun buildHttps(target: DeepLinkTarget): String = WEB + path(target)

    /** The link put into outgoing share text. */
    fun shareLink(target: DeepLinkTarget): String = if (SHARE_HTTPS) buildHttps(target) else build(target)

    fun parse(link: String?): DeepLinkTarget? {
        val rest = link?.let {
            when {
                it.startsWith(CUSTOM) -> it.removePrefix(CUSTOM)
                it.startsWith(WEB) -> it.removePrefix(WEB)
                else -> null
            }
        } ?: return null
        val parts = rest.split('/')
        if (parts.size != 2) return null
        val id = parts[1]
        return when (parts[0]) {
            "race" -> RaceIdentity.parse(id)?.let(DeepLinkTarget::Race)
            "driver" -> id.takeIf(PROFILE_ID::matches)?.let(DeepLinkTarget::Driver)
            "team" -> id.takeIf(PROFILE_ID::matches)?.let(DeepLinkTarget::Team)
            "community" -> RaceIdentity.parse(id)?.let(DeepLinkTarget::Community)
            "list" -> id.takeIf(FAN_LIST_ID::matches)?.let(DeepLinkTarget::FanList)
            "season" -> id.takeIf(YEAR::matches)?.toInt()?.takeIf { it in SEASONS }?.let(DeepLinkTarget::Season)
            else -> null
        }
    }

    /** Only an explicit VIEW intent carrying a link counts; widget/launcher intents never do. */
    fun fromIntentParts(action: String?, data: String?): DeepLinkTarget? =
        if (action == Intent.ACTION_VIEW) parse(data) else null

    fun fromIntent(intent: Intent?): DeepLinkTarget? = fromIntentParts(intent?.action, intent?.dataString)

    /** Existing nav route for a target; active-vs-historical race routing lives in [raceRoute]. A season has no route: it is a Races-tab selection. */
    fun route(target: DeepLinkTarget, activeSeason: Int): String? = when (target) {
        is DeepLinkTarget.Race -> raceRoute(target.identity, activeSeason)
        is DeepLinkTarget.Driver -> ProfileRoutes.DRIVER.replace("{id}", target.id)
        is DeepLinkTarget.Team -> ProfileRoutes.CONSTRUCTOR.replace("{id}", target.id)
        is DeepLinkTarget.Season -> null
        is DeepLinkTarget.Community -> "community_race/${target.identity.id}"
        is DeepLinkTarget.FanList -> "$FAN_LIST_DETAIL_ROUTE/${target.id}"
    }

    /** [name] is the visible race/profile name; blank falls back to a generic label, never "null". */
    fun shareText(target: DeepLinkTarget, name: String): String {
        val title = name.trim()
        val headline = when (target) {
            is DeepLinkTarget.Race -> "${title.ifEmpty { "Round ${target.identity.round}" }} — RaceDash ${target.identity.season} Round ${target.identity.round}"
            is DeepLinkTarget.Driver -> "${title.ifEmpty { "Driver" }} — RaceDash driver profile"
            is DeepLinkTarget.Team -> "${title.ifEmpty { "Team" }} — RaceDash team profile"
            is DeepLinkTarget.Season -> "${target.year} Season — RaceDash season overview"
            is DeepLinkTarget.FanList -> "RaceDash Community race list"
            is DeepLinkTarget.Community -> with(target.identity) {
                if (title.isEmpty()) "RaceDash Community — $season Round $round" else "$title — RaceDash Community $season Round $round"
            }
        }
        return "$headline\n${shareLink(target)}"
    }
}

/** Single place deciding active-season vs historical race routing (used by in-app and deep-link navigation). */
internal fun raceRoute(identity: RaceIdentity, activeSeason: Int): String =
    if (identity.season == activeSeason) "race_detail/${identity.round}" else "catalog_race/${identity.id}"
