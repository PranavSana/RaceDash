package com.sana.racedash.data

import java.time.LocalDate

/**
 * Ordered image candidates for a driver. OpenF1's `headshot_url` often points at stale or placeholder art
 * (old team kit, grey silhouette), so we first try F1.com's current-season render for the driver's current
 * team (same asset id), then last season's, then OpenF1's own URL with its "serve a silhouette when missing"
 * fallback removed so a missing photo is a 404 and the UI shows its own badge instead.
 */
object HeadshotUrls {
    private val teamSlugs = mapOf(
        "mclaren" to "mclaren", "mercedes" to "mercedes", "ferrari" to "ferrari", "red bull" to "redbullracing",
        "williams" to "williams", "racing bulls" to "racingbulls", "aston martin" to "astonmartin",
        "haas" to "haasf1team", "alpine" to "alpine", "audi" to "audi", "cadillac" to "cadillac"
    )
    private val assetId = Regex("/([a-z]{6}\\d\\d)\\.png")

    fun candidates(teamName: String, openF1Url: String, year: Int = LocalDate.now().year): List<String> {
        val id = assetId.find(openF1Url)?.groupValues?.get(1)
        val slug = teamSlugs.entries.firstOrNull { teamName.contains(it.key, ignoreCase = true) }?.value
        val out = mutableListOf<String>()
        if (id != null && slug != null) {
            listOf(year, year - 1).forEach { y ->
                out += "https://media.formula1.com/image/upload/c_lfill,w_440/q_auto/v1740000000/common/f1/$y/$slug/$id/$y$slug${id}right.webp"
            }
        }
        if (openF1Url.isNotBlank()) {
            out += openF1Url.replace(Regex("d_driver_fallback_image\\.png/"), "").replace("/1col/", "/3col/")
        }
        return out
    }
}
