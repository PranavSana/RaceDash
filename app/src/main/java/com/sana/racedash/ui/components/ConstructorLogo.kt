package com.sana.racedash.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.sana.racedash.ConstructorBrand

/** Publisher-provided variants preserve the original mark, transparency and proportions. */
@Composable
fun ConstructorLogo(brand: ConstructorBrand, modifier: Modifier = Modifier, decorative: Boolean = false, dark: Boolean = RD.dark) {
    val description = if (decorative) null else "${brand.displayName} constructor logo"
    val resource = if (dark) brand.darkLogo else brand.lightLogo
    if (resource != 0) {
        Image(painterResource(resource), description, modifier, contentScale = ContentScale.Fit)
    } else {
        Box(modifier.then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier), contentAlignment = Alignment.Center) {
            Text(brand.shortCode, style = MaterialTheme.typography.titleMedium, color = RD.secondary)
        }
    }
}
