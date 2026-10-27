package com.sana.racedash

import androidx.annotation.DrawableRes

/** Optical weight inside the existing Teams frames; artwork remains aspect-fit and untinted. */
data class TeamLogoPresentation(
    @param:DrawableRes val lightLogo: Int,
    @param:DrawableRes val darkLogo: Int = lightLogo,
    val scale: Float = 1f,
    val horizontalBias: Float = 1f,
) {
    @DrawableRes fun artwork(dark: Boolean): Int = if (dark) darkLogo else lightLogo

    companion object {
        // Thin lockups/crests use the full frame; dense symbols need less area for similar prominence.
        val current = mapOf(
            "mercedes" to TeamLogoPresentation(R.drawable.team_logo_mercedes_color, R.drawable.team_logo_mercedes_dark),
            "ferrari" to TeamLogoPresentation(R.drawable.team_logo_ferrari_color),
            "red_bull_racing" to TeamLogoPresentation(R.drawable.team_logo_red_bull_racing_color, scale = .88f),
            "mclaren" to TeamLogoPresentation(R.drawable.team_logo_mclaren_color, scale = .88f),
            "rb" to TeamLogoPresentation(R.drawable.team_logo_rb_color, scale = .75f),
            "alpine" to TeamLogoPresentation(R.drawable.team_logo_alpine_color, scale = .92f),
            "haas" to TeamLogoPresentation(R.drawable.team_logo_haas_color, scale = .84f),
            "audi" to TeamLogoPresentation(R.drawable.team_logo_audi_color, R.drawable.team_logo_audi_dark),
            "williams" to TeamLogoPresentation(R.drawable.team_logo_williams_color, scale = .74f),
            "aston_martin" to TeamLogoPresentation(R.drawable.team_logo_aston_martin_color, R.drawable.team_logo_aston_martin_dark),
            "cadillac" to TeamLogoPresentation(R.drawable.team_logo_cadillac_color, R.drawable.team_logo_cadillac_dark),
        )
    }
}
