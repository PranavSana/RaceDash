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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.R

/**
 * Shared look for every share card: always dark (it is exported as an image), a colour wash from [accent],
 * a small kicker, a big hero value, then free content and the RaceDash wordmark. Same 4:5 shape everywhere.
 */
@Composable
fun ShareFrame(
    accent: Color,
    kicker: String,
    hero: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier.width(340.dp).height(425.dp).clip(shape).border(1.dp, Color.White.copy(alpha = 0.12f), shape).background(Color.Black)
    ) {
        Box(Modifier.fillMaxWidth().height(250.dp).background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.25f), Color.Transparent))))
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Text(kicker.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
            Spacer(Modifier.height(16.dp))
            Text(hero, fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, lineHeight = 68.sp)
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
            Spacer(Modifier.height(12.dp))
            content()
            Spacer(Modifier.weight(1f))
            Image(painterResource(R.drawable.logo_racedash), contentDescription = "RaceDash", contentScale = ContentScale.Fit, modifier = Modifier.height(18.dp))
        }
    }
}

/** One quiet stat: small label over a 16sp value. */
@Composable
fun ShareStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 4.dp)) {
        Text(label.uppercase(), fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f))
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
    }
}
