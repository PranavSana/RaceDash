package com.sana.racedash.ui.awards

import com.sana.racedash.ui.components.RDHaptic
import com.sana.racedash.ui.components.rememberHapticClick
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.SeasonAward
import com.sana.racedash.data.SeasonAwardsData
import com.sana.racedash.getTeamColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeasonAwardsScreen(awards: SeasonAwardsData, onBack: () -> Unit) {
    val allAwards = listOfNotNull(
        awards.closestFinish, awards.bestSingleWeekend, awards.bestSingleRaceClimb,
        awards.biggestPointsSwing, awards.mostOvertakes, awards.speedKing,
        awards.mostRecordedOvertakes, awards.fastestPitCrew, awards.mostLapsLed, awards.mostLapsDriven
    )

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = rememberHapticClick(RDHaptic.Tick, onBack)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                title = { Text("Season Awards", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (allAwards.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
            ) {
                Text(
                    "Not enough race data yet this season to calculate awards.",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
            ) {
                items(allAwards) { award -> SeasonAwardCard(award) }
            }
        }
    }
}

@Composable
private fun SeasonAwardCard(award: SeasonAward) {
    val teamColor = getTeamColor(award.team)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(teamColor.copy(alpha = 0.12f), Color.Transparent)))
                .padding(18.dp)
        ) {
            Text(
                text = award.title.uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = teamColor,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(8.dp))
            Row {
                Text(text = award.flagEmoji, fontSize = 20.sp)
                Spacer(Modifier.width(8.dp))
                Text(text = award.raceName, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
            Spacer(Modifier.height(6.dp))
            Text(text = award.driverName, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(text = award.statLine, fontSize = 14.sp, color = teamColor, fontWeight = FontWeight.SemiBold)
        }
    }
}
