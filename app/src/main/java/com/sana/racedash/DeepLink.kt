package com.sana.racedash

import android.content.Intent
import com.sana.racedash.data.RaceIdentity

/** Everything an external link can point at. IDs are always the app's stable canonical identities. */
sealed interface DeepLinkTarget {
    data class Race(val identity: RaceIdentity) : DeepLinkTarget
    data class Driver(val id: String) : DeepLinkTarget
    data class Team(val id: String) : DeepLinkTarget
}

/**
 * One place that builds, parses, routes and shares external links (`racedash://<kind>/<canonicalId>`).
 * Parsing is strict on purpose — anything that is not exactly this form is rejected, never guessed.
 */
object DeepLink {
    private const val PREFIX = "racedash://"
    // Career-profile IDs (e.g. max_verstappen, red_bull, modern-oliver-bearman): never needs URL-encoding.
    private val PROFILE_ID = Regex("[a-z0-9][a-z0-9_-]{0,63}")

    fun build(target: DeepLinkTarget): String = PREFIX + when (target) {
        is DeepLinkTarget.Race -> "race/${target.identity.id}"
        is DeepLinkTarget.Driver -> "driver/${target.id}"
        is DeepLinkTarget.Team -> "team/${target.id}"
    }

    fun parse(link: String?): DeepLinkTarget? {
        val parts = link?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.split('/') ?: return null
        if (parts.size != 2) return null
        val id = parts[1]
        return when (parts[0]) {
            "race" -> RaceIdentity.parse(id)?.let(DeepLinkTarget::Race)
            "driver" -> id.takeIf(PROFILE_ID::matches)?.let(DeepLinkTarget::Driver)
            "team" -> id.takeIf(PROFILE_ID::matches)?.let(DeepLinkTarget::Team)
            else -> null
        }
    }

    /** Only an explicit VIEW intent carrying a link counts; widget/launcher intents never do. */
    fun fromIntentParts(action: String?, data: String?): DeepLinkTarget? =
        if (action == Intent.ACTION_VIEW) parse(data) else null

    fun fromIntent(intent: Intent?): DeepLinkTarget? = fromIntentParts(intent?.action, intent?.dataString)

    /** Existing nav route for a target; active-vs-historical race routing lives in [raceRoute]. */
    fun route(target: DeepLinkTarget, activeSeason: Int): String = when (target) {
        is DeepLinkTarget.Race -> raceRoute(target.identity, activeSeason)
        is DeepLinkTarget.Driver -> ProfileRoutes.DRIVER.replace("{id}", target.id)
        is DeepLinkTarget.Team -> ProfileRoutes.CONSTRUCTOR.replace("{id}", target.id)
    }

    /** [name] is the visible race/profile name; blank falls back to a generic label, never "null". */
    fun shareText(target: DeepLinkTarget, name: String): String {
        val title = name.trim()
        val headline = when (target) {
            is DeepLinkTarget.Race -> "${title.ifEmpty { "Round ${target.identity.round}" }} — RaceDash ${target.identity.season} Round ${target.identity.round}"
            is DeepLinkTarget.Driver -> "${title.ifEmpty { "Driver" }} — RaceDash driver profile"
            is DeepLinkTarget.Team -> "${title.ifEmpty { "Team" }} — RaceDash team profile"
        }
        return "$headline\n${build(target)}"
    }
}

/** Single place deciding active-season vs historical race routing (used by in-app and deep-link navigation). */
internal fun raceRoute(identity: RaceIdentity, activeSeason: Int): String =
    if (identity.season == activeSeason) "race_detail/${identity.round}" else "catalog_race/${identity.id}"
