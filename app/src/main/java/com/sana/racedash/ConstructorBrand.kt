package com.sana.racedash

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import java.util.Locale

/** Shared identity for feed names, navigation IDs and constructor artwork. */
data class ConstructorBrand(
    val id: String,
    val displayName: String,
    val shortCode: String,
    val color: Color,
    @param:DrawableRes val lightLogo: Int = 0,
    @param:DrawableRes val darkLogo: Int = 0,
    val aliases: Set<String> = emptySet()
) {
    companion object {
        val current = listOf(
            ConstructorBrand("mclaren", "McLaren", "MCL", Color(0xFFFF8000), R.drawable.constructor_mclaren_black, R.drawable.constructor_mclaren_white),
            ConstructorBrand("mercedes", "Mercedes", "MER", Color(0xFF27F4D2), R.drawable.constructor_mercedes_black, R.drawable.constructor_mercedes_white),
            ConstructorBrand("ferrari", "Ferrari", "FER", Color(0xFFE8002D), R.drawable.constructor_ferrari_black, R.drawable.constructor_ferrari_white),
            ConstructorBrand("red_bull_racing", "Red Bull", "RBR", Color(0xFF3671C6), R.drawable.constructor_red_bull_racing_black, R.drawable.constructor_red_bull_racing_white, setOf("red_bull", "redbull", "redbullracing")),
            ConstructorBrand("aston_martin", "Aston Martin", "AST", Color(0xFF358C75), R.drawable.constructor_aston_martin_black, R.drawable.constructor_aston_martin_white, setOf("astonmartin")),
            ConstructorBrand("alpine", "Alpine", "ALP", Color(0xFF0093CC), R.drawable.constructor_alpine_black, R.drawable.constructor_alpine_white),
            ConstructorBrand("williams", "Williams", "WIL", Color(0xFF64C4FF), R.drawable.constructor_williams_black, R.drawable.constructor_williams_white),
            ConstructorBrand("haas", "Haas", "HAA", Color(0xFFB6BABD), R.drawable.constructor_haas_black, R.drawable.constructor_haas_white, setOf("haasf1team")),
            ConstructorBrand("rb", "Racing Bulls", "VCB", Color(0xFF6692FF), R.drawable.constructor_rb_black, R.drawable.constructor_rb_white, setOf("racing_bulls", "racingbulls", "rb f1 team", "visa cash app rb", "vcarb")),
            ConstructorBrand("audi", "Audi", "AUD", Color(0xFFF50537), R.drawable.constructor_audi_black, R.drawable.constructor_audi_white),
            ConstructorBrand("cadillac", "Cadillac", "CAD", Color(0xFFB9BCC0), R.drawable.constructor_cadillac_black, R.drawable.constructor_cadillac_white)
        )
        // Historical identities stay distinct from their successors.
        private val historical = listOf(
            ConstructorBrand("kick_sauber", "Sauber", "SAU", Color(0xFF52E252), aliases = setOf("sauber", "stake f1 team", "kick sauber")),
            ConstructorBrand("alphatauri", "AlphaTauri", "AT", Color(0xFF6692FF), aliases = setOf("alpha tauri")),
            ConstructorBrand("toro_rosso", "Toro Rosso", "TOR", Color(0xFF3671C6)),
            ConstructorBrand("alfa", "Alfa Romeo", "ALF", Color(0xFFB12039), aliases = setOf("alfa_romeo")),
            ConstructorBrand("renault", "Renault", "REN", Color(0xFFFFD800)),
            ConstructorBrand("racing_point", "Racing Point", "RAP", Color(0xFFF596C8)),
            ConstructorBrand("force_india", "Force India", "FOR", Color(0xFFF596C8))
        )
        private fun normalize(value: String) = value.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), " ").trim()
        private val lookup = (current + historical).flatMap { brand ->
            (brand.aliases + brand.id + brand.displayName).map { normalize(it) to brand }
        }.toMap()

        fun resolve(value: String): ConstructorBrand {
            val key = normalize(value)
            lookup[key]?.let { return it }
            // Whole words avoid misidentifying arbitrary names containing "rb".
            lookup.entries.firstOrNull { (alias, _) -> alias.length > 2 && " $key ".contains(" $alias ") }
                ?.let { return it.value }
            return ConstructorBrand(key.replace(' ', '_').ifEmpty { "unknown" }, value.trim().ifEmpty { "Unknown constructor" }, "—", Color(0xFF9BA1A6))
        }
    }
}
