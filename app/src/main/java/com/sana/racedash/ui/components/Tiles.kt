package com.sana.racedash.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.sana.racedash.ui.theme.Hairline

private val TileShape = RoundedCornerShape(20.dp)

/**
 * Editorial driver tile: team-colour wash, large headshot, position + movement top-left,
 * name and points bottom-left over a black fade. Used on Home (fixed size) and the Drivers grid (fills width).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriverTile(
    position: Int,
    movement: Int,
    firstName: String,
    lastName: String,
    points: String,
    code: String,
    teamColor: Color,
    headshots: List<String>,
    showDetails: Boolean,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val tap = rememberHapticClick(onClick = onClick)
    Box(
        modifier.clip(TileShape).border(1.dp, Hairline, TileShape)
            .background(Brush.verticalGradient(listOf(teamColor.copy(alpha = 0.85f), teamColor.copy(alpha = 0.25f), Color(0xFF111111))))
            .combinedClickable(onLongClick = onLongClick, onClick = tap)
    ) {
        val badge: @Composable () -> Unit = {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text(if (showDetails) code else "?", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.25f))
            }
        }
        if (showDetails && headshots.isNotEmpty()) {
            HeadshotImage(headshots, code, Modifier.fillMaxSize().padding(top = 28.dp), fallback = badge)
        } else badge()
        // black fade so text stays legible on any photo
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.45f).align(Alignment.BottomCenter)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
        Column(Modifier.align(Alignment.TopStart).padding(12.dp)) {
            Text("$position", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            if (showDetails) MoveChip(movement)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(firstName, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
            Text(if (showDetails) lastName else "??????", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (showDetails) "$points pts" else "— pts", fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
        }
    }
}

/** Editorial team tile: team-colour wash, the 2026 car, position/points. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TeamTile(
    teamId: String,
    name: String,
    position: Int?,
    movement: Int,
    points: String,
    teamColor: Color,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val tap = rememberHapticClick(onClick = onClick)
    Box(
        modifier.clip(TileShape).border(1.dp, Hairline, TileShape)
            .background(Brush.linearGradient(listOf(teamColor.copy(alpha = 0.8f), teamColor.copy(alpha = 0.2f), Color(0xFF111111))))
            .combinedClickable(onLongClick = onLongClick, onClick = tap)
    ) {
        TeamCarImage(teamId, Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.82f).fillMaxHeight(0.62f).padding(end = 8.dp))
        Column(Modifier.align(Alignment.TopStart).padding(16.dp)) {
            Text(position?.toString() ?: "—", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            MoveChip(movement)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$points pts", fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
        }
    }
}
