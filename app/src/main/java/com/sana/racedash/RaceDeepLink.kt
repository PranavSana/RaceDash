package com.sana.racedash

import android.content.Intent
import com.sana.racedash.data.RaceIdentity

/**
 * Canonical race links: `racedash://race/<RaceIdentity.id>`, e.g. `racedash://race/2026-05-gp`.
 * Parsing is strict on purpose — anything that is not exactly this form is rejected, never guessed.
 * Verified HTTPS App Links can later reuse [parseRaceLink] by mapping their path onto the same ID.
 */
object RaceDeepLink {
    private const val PREFIX = "racedash://race/"

    fun build(identity: RaceIdentity): String = PREFIX + identity.id

    fun parse(link: String?): RaceIdentity? =
        link?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.let(RaceIdentity::parse)

    /** Only an explicit VIEW intent carrying a race link counts; widget/launcher intents never do. */
    fun fromIntentParts(action: String?, data: String?): RaceIdentity? =
        if (action == Intent.ACTION_VIEW) parse(data) else null

    fun fromIntent(intent: Intent?): RaceIdentity? = fromIntentParts(intent?.action, intent?.dataString)

    fun shareText(identity: RaceIdentity, raceName: String): String {
        val name = raceName.trim().ifEmpty { "Round ${identity.round}" }
        return "$name — RaceDash ${identity.season} Round ${identity.round}\n${build(identity)}"
    }
}

/** Single place deciding active-season vs historical race routing (used by in-app and deep-link navigation). */
internal fun raceRoute(identity: RaceIdentity, activeSeason: Int): String =
    if (identity.season == activeSeason) "race_detail/${identity.round}" else "catalog_race/${identity.id}"
