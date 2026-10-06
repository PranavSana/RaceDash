package com.sana.racedash.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

@Composable
fun rememberShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerTranslate"
    )
    val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    val highlight = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    return Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(translateAnim - 300f, 0f),
        end = Offset(translateAnim, 0f)
    )
}

@Composable
fun ShimmerBox(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp)) {
    val brush = rememberShimmerBrush()
    Box(
        modifier = modifier
            .background(brush = brush, shape = shape)
    )
}

@Composable
fun DashboardSkeleton() {
    Column(modifier = Modifier.padding(16.dp)) {
        // Race pager card placeholder
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            shape = RoundedCornerShape(20.dp)
        )
        Spacer(Modifier.height(16.dp))
        // Season progress bar placeholder
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
            shape = RoundedCornerShape(4.dp)
        )
        Spacer(Modifier.height(16.dp))
        // Championship battle card placeholder
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp),
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(16.dp))
        // 3 standing rows placeholder
        repeat(3) {
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                ShimmerBox(modifier = Modifier.size(40.dp), shape = CircleShape)
                Spacer(Modifier.width(12.dp))
                Column {
                    ShimmerBox(modifier = Modifier.width(140.dp).height(14.dp))
                    Spacer(Modifier.height(8.dp))
                    ShimmerBox(modifier = Modifier.width(80.dp).height(10.dp))
                }
            }
        }
    }
}
