package com.sana.racedash.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.sana.racedash.ConstructorBrand
import com.sana.racedash.R

/** Trimmed publisher artwork shares a centered, inset frame without tinting or stretching. */
@Composable
fun TeamLogo(brand: ConstructorBrand, modifier: Modifier = Modifier) {
    val resource = when (brand.id) {
        "mercedes" -> if (RD.dark) R.drawable.team_logo_mercedes_dark else R.drawable.team_logo_mercedes_color
        "ferrari" -> R.drawable.team_logo_ferrari_color
        "mclaren" -> R.drawable.team_logo_mclaren_color
        "red_bull_racing" -> R.drawable.team_logo_red_bull_racing_color
        "rb" -> R.drawable.team_logo_rb_color
        "alpine" -> R.drawable.team_logo_alpine_color
        "haas" -> R.drawable.team_logo_haas_color
        "williams" -> R.drawable.team_logo_williams_color
        "aston_martin" -> if (RD.dark) R.drawable.team_logo_aston_martin_dark else R.drawable.team_logo_aston_martin_color
        "audi" -> if (RD.dark) R.drawable.team_logo_audi_dark else R.drawable.team_logo_audi_color
        "cadillac" -> if (RD.dark) R.drawable.team_logo_cadillac_dark else R.drawable.team_logo_cadillac_color
        else -> 0
    }
    Box(modifier.padding(4.dp), contentAlignment = Alignment.Center) {
        if (resource != 0) {
            // The adjacent team name supplies the accessible label.
            Image(painterResource(resource), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            ConstructorLogo(brand, Modifier.fillMaxSize(), decorative = true)
        }
    }
}
