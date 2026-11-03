package com.sana.racedash.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.components.*
import kotlin.math.roundToInt

/** Shared average display and discrete half-star selector; the slider supplies keyboard/TalkBack adjustment. */
@Composable
fun RatingStars(value: Double, modifier: Modifier = Modifier, onSelect: ((Int) -> Unit)? = null, enabled: Boolean = true) {
    val haptics = rememberRDHaptics()
    Column(modifier) {
        Row(
            if (onSelect == null) Modifier.clearAndSetSemantics { contentDescription = "${starsLabel(value)} out of 5" } else Modifier,
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            repeat(5) { index ->
                val fraction by animateFloatAsState((value - index).coerceIn(0.0, 1.0).toFloat(), tween(180), label = "rating")
                val full = (index + 1) * 2
                val target = if ((value * 2).roundToInt() == full) full - 1 else full
                Box(Modifier.size(if (onSelect == null) 20.dp else 48.dp)
                    .then(if (onSelect != null) Modifier.clickable(enabled = enabled, role = Role.Button,
                        onClickLabel = "Rate ${starsLabel(target / 2.0)} out of 5") { haptics.tick(); onSelect(target) }
                        .semantics {
                            contentDescription = "${index + 1} star control"
                            selected = value >= index + 1
                            stateDescription = if (value == 0.0) "No rating selected" else "Current rating ${starsLabel(value)} out of 5"
                        } else Modifier), Alignment.Center) {
                    val iconSize = if (onSelect == null) 20.dp else 32.dp
                    Icon(Icons.Outlined.StarBorder, null, Modifier.size(iconSize), tint = RD.secondary)
                    Icon(Icons.Filled.Star, null, Modifier.size(iconSize).drawWithContent {
                        clipRect(right = size.width * fraction) { this@drawWithContent.drawContent() }
                    }, tint = MaterialTheme.colorScheme.primary)
                }
            }
            if (onSelect == null) Text(starsLabel(value), Modifier.padding(start = 4.dp), color = RD.ink)
        }
        if (onSelect != null) {
            Text(if (value == 0.0) "Choose a rating" else "${starsLabel(value)} out of 5", color = RD.ink)
            Slider(
                value = value.toFloat().coerceIn(.5f, 5f),
                onValueChange = { next ->
                    val steps = ratingHalfSteps(next.toDouble())
                    if (steps != (value * 2).roundToInt()) { haptics.tick(); onSelect(steps) }
                }, valueRange = .5f..5f, steps = 8, enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                    contentDescription = "Race rating"
                    stateDescription = if (value == 0.0) "No rating selected" else "${starsLabel(value)} out of 5"
                },
                colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
            )
            Caption("Tap a selected star for a half star.", maxLines = Int.MAX_VALUE)
        }
    }
}

internal fun ratingHalfSteps(stars: Double) = (stars * 2).roundToInt().coerceIn(1, 10)
