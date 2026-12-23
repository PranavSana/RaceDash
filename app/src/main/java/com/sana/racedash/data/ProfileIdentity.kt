package com.sana.racedash.data

import java.text.Normalizer
import java.util.Locale

/** Exact identity aliases, never the broad brand/lineage matching used for artwork. */
class ProfileIdentityResolver(drivers: List<ProfileIdentity>, constructors: List<ProfileIdentity>) {
    private val driverNames = drivers.associateBy { driverKey(it.name) }
    private val constructorNames = constructors.flatMap { listOf(profileKey(it.name) to it, profileKey(it.id) to it) }.toMap()
    fun driver(name: String): ProfileIdentity {
        require(name.isNotBlank()) { "Driver identity requires a full name" }
        val key = driverKey(name)
        return driverNames[key] ?: ProfileIdentity("modern-${driverName(name).replace(' ', '-')}", driverDisplayName(name))
    }
    fun constructor(name: String): ProfileIdentity {
        require(name.isNotBlank()) { "Constructor identity requires a name" }
        val key = profileKey(name)
        val ref = constructorAliases[key]
        return constructorNames[profileKey(ref ?: name)] ?: ProfileIdentity(ref ?: normalizedProfileName(name).replace(' ', '_'), name.trim())
    }
    private fun driverKey(name: String) = driverName(name).replace(" ", "")
    private fun driverName(name: String): String = when (profileKey(name)) {
        "alexalbon" -> "alexander albon"
        "kimiantonelli", "andreakimiantonelli" -> "andrea kimi antonelli"
        "olliebearman" -> "oliver bearman"
        "zhouguanyu", "guanyuzhou" -> "guanyu zhou"
        else -> normalizedProfileName(name).takeIf { it.isNotEmpty() && it.length <= 57 }
            ?: java.util.UUID.nameUUIDFromBytes(name.trim().lowercase(Locale.ROOT).toByteArray()).toString()
    }
    private companion object {
        val constructorAliases = mapOf(
            "visacashappracingbullsformulaoneteam" to "rb", "audirevolutf1team" to "audi",
            "bwtalpineformulaoneteam" to "alpine", "mclarenmastercardf1team" to "mclaren",
            "astonmartinaramcoformulaoneteam" to "aston_martin", "cadillacformula1team" to "cadillac",
            "mercedesamgpetronasformulaoneteam" to "mercedes", "atlassianwilliamsf1team" to "williams",
            "scuderiaferrarihp" to "ferrari",
            "oracleredbullracing" to "red_bull", "visacashappracingbulls" to "rb",
            "bwtalpinef1team" to "alpine", "tgrhaasf1team" to "haas",
            "redbullracing" to "red_bull", "redbull" to "red_bull", "mclarenf1team" to "mclaren",
            "haasf1team" to "haas", "haas" to "haas", "alfaromeo" to "alfa",
            "kicksauber" to "sauber", "stakef1teamkicksauber" to "sauber", "stakef1team" to "sauber",
            "racingbulls" to "rb", "visacashapprb" to "rb", "rbf1team" to "rb", "rb" to "rb",
            "audif1team" to "audi", "cadillacf1team" to "cadillac", "astonmartinf1team" to "aston_martin"
        )
    }
}

internal fun normalizedProfileName(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()
internal fun profileKey(name: String) = normalizedProfileName(name).replace(" ", "")


// OpenF1 sometimes omits diacritics. Display corrections do not create or authorize identities.
internal fun driverDisplayName(raw: String): String = when (profileKey(raw)) {
    "rafaelcamara" -> "Rafael Câmara"
    "ryohirakawa" -> "Ryo Hirakawa"
    else -> raw.trim().split(' ').let { words ->
        // The feeds shout surnames ("Lando NORRIS"); a lone word may be a driver code, so it is left alone.
        if (words.size < 2) raw.trim() else words.joinToString(" ") { word ->
            when {
                word.length < 2 || '.' in word || word.any(Char::isLowerCase) -> word
                word == "DE" -> "de"
                else -> word.lowercase(Locale.ROOT).replace(Regex("(^|[-'’])\\p{L}")) { it.value.uppercase(Locale.ROOT) }
            }
        }
    }
}
