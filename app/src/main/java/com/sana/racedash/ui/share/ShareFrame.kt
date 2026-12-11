package com.sana.racedash.ui.share

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.R

/** Export canvas: 4:5 portrait, 340x425dp. [SharePreviewDialog] exports it at a fixed 1080x1350 px. */
internal val ShareCardWidth = 340.dp
internal val ShareCardHeight = 425.dp

/**
 * The one RaceDash share-card canvas: always dark (so the exported image never depends on the app theme), a calm colour wash
 * from [accent] (capped so white text stays readable on bright team colours), content, then the wordmark footer.
 */
@Composable
internal fun ShareCardBase(
    accent: Color, modifier: Modifier = Modifier, accentRight: Color? = null,
    showAppLabel: Boolean = true, backdrop: Painter? = null, content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(6.dp)
    fun wash(color: Color) = Brush.verticalGradient(listOf(color.copy(alpha = 0.5f), color.copy(alpha = 0.16f), Color.Transparent))
    Box(modifier.width(ShareCardWidth).height(ShareCardHeight).clip(shape).border(1.dp, Color.White.copy(alpha = 0.12f), shape).background(Color.Black)) {
        if (backdrop != null) {
            Image(backdrop, null, Modifier.matchParentSize(), alignment = Alignment.BottomCenter,
                contentScale = ContentScale.Crop)
        }
        // A second accent splits the wash left/right (head to head); otherwise one wash across the top.
        if (backdrop != null) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to accent.copy(alpha = 0.5f),
                0.19f to accent.copy(alpha = 0.16f),
                0.30f to Color.Black.copy(alpha = 0.96f),
                0.42f to Color.Black.copy(alpha = 0.96f),
                0.52f to Color.Black.copy(alpha = 0.80f),
                0.70f to Color.Transparent
            )))
        } else if (accentRight == null) Box(Modifier.fillMaxWidth().height(190.dp).background(wash(accent)))
        else Row(Modifier.fillMaxWidth().height(190.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(wash(accent)))
            Box(Modifier.weight(1f).fillMaxHeight().background(wash(accentRight)))
        }
        if (backdrop != null) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f)
            )))
        }
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            content()
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo_racedash), contentDescription = "RaceDash", contentScale = ContentScale.Fit, modifier = Modifier.height(14.dp))
                if (showAppLabel) Text("Open in app", fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Hero layout (one big value) used by the single-subject cards. */
@Composable
fun ShareFrame(
    accent: Color,
    kicker: String,
    hero: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    showAppLabel: Boolean = true,
    backdrop: Painter? = null,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    ShareCardBase(accent, modifier, showAppLabel = showAppLabel, backdrop = backdrop) {
        Text(kicker.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        Text(hero, fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, lineHeight = 68.sp)
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
        Spacer(Modifier.height(12.dp))
        content()
    }
}

/** Header for the list-style cards: small caps kicker, a title, an optional line, then a hairline. */
@Composable
internal fun ColumnScope.ShareHeader(kicker: String, title: String, subtitle: String? = null) {
    Text(kicker.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 30.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    subtitle?.let { Text(it, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
    Spacer(Modifier.height(14.dp))
    HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
}

/** One quiet stat: small label over a 16sp value. */
@Composable
fun ShareStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    labelColor: Color = Color.White.copy(alpha = 0.55f)
) {
    Column(modifier.padding(vertical = if (compact) 2.dp else 4.dp)) {
        Text(label.uppercase(), fontSize = 12.sp, color = labelColor, maxLines = 1,
            lineHeight = if (compact) 14.sp else TextUnit.Unspecified)
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
            lineHeight = if (compact) 19.sp else TextUnit.Unspecified, overflow = TextOverflow.Ellipsis)
    }
}
