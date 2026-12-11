package com.sana.racedash.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.sana.racedash.R

enum class EraPlate(@DrawableRes val res: Int, val focus: Alignment) {
    E1950S(R.drawable.era_plate_1950s, BiasAbsoluteAlignment(0.15f, 0.25f)),
    E1960S(R.drawable.era_plate_1960s, Alignment.Center),
    E1970S(R.drawable.era_plate_1970s, BiasAbsoluteAlignment(0f, 0.55f)),
    E1980S(R.drawable.era_plate_1980s, BiasAbsoluteAlignment(-0.35f, 0.75f)),
    E1990S(R.drawable.era_plate_1990s, BiasAbsoluteAlignment(0.35f, 0.2f)),
    E2000S(R.drawable.era_plate_2000s, BiasAbsoluteAlignment(0f, 0.1f)),
    E2010S(R.drawable.era_plate_2010s, BiasAbsoluteAlignment(-0.2f, 0.75f)),
    E2020S(R.drawable.era_plate_2020s, BiasAbsoluteAlignment(0.25f, 0.45f));

    companion object {
        fun forSeason(season: Int) = entries[(season.coerceIn(1950, 2029) - 1950) / 10]
    }
}

internal enum class CollectionCover(@DrawableRes val res: Int, val focus: Alignment) {
    CLASSICS(R.drawable.collection_cover_classic_races, Alignment.Center),
    FIRST_WINS(R.drawable.collection_cover_first_wins, BiasAbsoluteAlignment(-0.2f, 0.3f)),
    TITLE_DECIDERS(R.drawable.collection_cover_title_deciders, BiasAbsoluteAlignment(0f, -0.1f))
}

enum class StateArtwork(@DrawableRes val ink: Int, @DrawableRes val accent: Int? = null) {
    ARCHIVE(R.drawable.empty_archive_ink),
    DIARY(R.drawable.empty_diary_ink, R.drawable.empty_diary_accent),
    FOLLOWING(R.drawable.empty_following_ink, R.drawable.empty_following_accent),
    LISTS(R.drawable.empty_lists_ink, R.drawable.empty_lists_accent),
    OFFLINE(R.drawable.empty_offline_ink, R.drawable.empty_offline_accent),
    SIGNED_OUT(R.drawable.empty_signed_out_ink, R.drawable.empty_signed_out_accent),
    WATCH_LATER(R.drawable.empty_watch_later_ink, R.drawable.empty_watch_later_accent)
}

internal val LocalEraPlatesEnabled = staticCompositionLocalOf { true }
internal val EraPlateMinWidth = 120.dp

@DrawableRes
internal val TeamCarbonPlate: Int = R.drawable.team_plate_carbon

// The off-screen export captures a single Compose frame, so the bitmap must already be decoded.
@Composable
internal fun seasonBackdropPainter(): Painter = painterResource(R.drawable.season_backdrop_core)

@Composable
internal fun RDPhoto(
    @DrawableRes res: Int,
    focus: Alignment,
    modifier: Modifier,
    shape: Shape = RD.Shape,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant
) {
    val placeholder = ColorPainter(placeholderColor)
    AsyncImage(
        model = res,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = focus,
        placeholder = placeholder,
        error = placeholder,
        modifier = modifier.clip(shape).border(1.dp, RD.hair, shape).clearAndSetSemantics {}
    )
}

@Composable
internal fun RDEraPlate(season: Int, modifier: Modifier, shape: Shape = RD.Shape) {
    val plate = EraPlate.forSeason(season)
    RDPhoto(plate.res, plate.focus, modifier, shape)
}

@Composable
internal fun RDEraPlateOrPlaceholder(season: Int?, placeholder: @Composable () -> Unit) {
    if (season == null || !LocalEraPlatesEnabled.current) {
        placeholder()
        return
    }
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        // The caller owns the slot. Keep the original geometry of small flag placeholders.
        if (maxWidth >= EraPlateMinWidth && constraints.hasBoundedHeight) {
            RDEraPlate(season, Modifier.fillMaxSize())
        } else {
            placeholder()
        }
    }
}

@Composable
internal fun RDStateIllustration(art: StateArtwork, modifier: Modifier = Modifier) {
    if (LocalDensity.current.fontScale >= 1.5f) return
    RDLineArt(art.ink, art.accent, modifier.size(112.dp).testTag("rd-state-artwork"))
}

@Composable
private fun RDLineArt(@DrawableRes ink: Int, @DrawableRes accent: Int?, modifier: Modifier) {
    Box(modifier.clearAndSetSemantics {}) {
        ArtworkLayer(ink, Modifier.matchParentSize(), RD.secondary)
        accent?.let { ArtworkLayer(it, Modifier.matchParentSize()) }
    }
}

@Composable
internal fun RDSpoilerIllustration() {
    Box(Modifier.size(144.dp, 96.dp).clearAndSetSemantics {}) {
        ArtworkLayer(R.drawable.spoiler_shield_fill, Modifier.matchParentSize(), MaterialTheme.colorScheme.surfaceVariant)
        ArtworkLayer(R.drawable.spoiler_shield_line, Modifier.matchParentSize(), RD.secondary)
        ArtworkLayer(R.drawable.spoiler_shield_accent, Modifier.matchParentSize())
    }
}

@Composable
internal fun RDDriverFallback(
    code: String,
    teamColor: Color,
    modifier: Modifier,
    classic: Boolean = false,
    smallTextSize: TextUnit = 13.sp,
    smallTextColor: Color = RD.ink,
    smallTextWeight: FontWeight? = null
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth, maxHeight)
        val fontScale = LocalDensity.current.fontScale
        // The identifier must still fit in a fixed-size portrait at large font sizes.
        val labelLimit = size.value / (code.length.coerceAtLeast(3) * 0.88f * fontScale)
        if (size < 48.dp) {
            val surface = teamColor.copy(alpha = 0.18f).compositeOver(MaterialTheme.colorScheme.surface)
            val ink = if (contrastRatio(smallTextColor, surface) >= 4.5f) smallTextColor else RD.ink
            Text(code, color = ink, fontSize = minOf(smallTextSize.value, labelLimit).sp, fontWeight = smallTextWeight,
                maxLines = 1, softWrap = false)
        } else {
            val fill = if (classic) R.drawable.helmet_classic_fill else R.drawable.helmet_modern_fill
            val line = if (classic) R.drawable.helmet_classic_line else R.drawable.helmet_modern_line
            Box(Modifier.size(size), Alignment.Center) {
                val helmet = Modifier.fillMaxSize(0.95f).clearAndSetSemantics {}
                ArtworkLayer(fill, helmet, teamColor)
                ArtworkLayer(line, helmet, helmetLineColor(teamColor, RD.ink))
                if (code.isNotBlank() && !(size < 64.dp && fontScale > 1.3f)) {
                    val style = MaterialTheme.typography.labelSmall
                    Text(
                        code,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = size * 0.08f)
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp),
                        color = RD.ink,
                        style = style.copy(fontSize = minOf(style.fontSize.value, labelLimit).sp),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun helmetLineColor(shell: Color, ink: Color): Color {
    if (contrastRatio(shell, ink) >= 3f) return ink
    return if (shell.luminance() >= 0.179f) Color.Black else Color.White
}

private fun contrastRatio(first: Color, second: Color): Float {
    val a = first.luminance()
    val b = second.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

@Composable
private fun ArtworkLayer(@DrawableRes res: Int, modifier: Modifier, tint: Color? = null) {
    Image(painterResource(res), null, modifier, colorFilter = tint?.let { ColorFilter.tint(it) })
}
