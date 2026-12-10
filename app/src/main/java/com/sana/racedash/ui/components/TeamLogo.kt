package com.sana.racedash.ui.components

import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.sana.racedash.ConstructorBrand
import com.sana.racedash.TeamLogoPresentation

/** Tight asset bounds and end-aligned drawing share a visible right edge, including tall lockups. */
@Composable
fun TeamLogo(brand: ConstructorBrand, modifier: Modifier = Modifier) {
    val presentation = TeamLogoPresentation.current[brand.id]
    val alignment = BiasAlignment(presentation?.horizontalBias ?: 1f, 0f)
    Box(modifier, contentAlignment = alignment) {
        if (presentation != null) {
            // Align the fitted artwork as well as its box; centering the Image reintroduces inward drift.
            Image(painterResource(presentation.artwork(RD.dark)), null,
                Modifier.fillMaxSize(presentation.scale), contentScale = ContentScale.Fit, alignment = alignment)
        } else if ((if (RD.dark) brand.darkLogo else brand.lightLogo) != 0) {
            ConstructorLogo(brand, Modifier.fillMaxSize(), decorative = true)
        } else {
            RDPhoto(TeamCarbonPlate, Alignment.Center, Modifier.fillMaxSize(), placeholderColor = Color(0xFF151619))
            Text(brand.shortCode, Modifier.align(Alignment.Center),
                color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                maxLines = 1)
        }
    }
}
