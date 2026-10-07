package com.sana.racedash.ui.share

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import com.sana.racedash.Driver
import com.sana.racedash.data.DriverStanding
import java.time.LocalDate

@Composable
fun DriverStandingShareCard(driver: Driver, standing: DriverStanding?) {
    ShareFrame(
        accent = driver.teamColor,
        kicker = "Drivers' championship · ${LocalDate.now().year}",
        hero = standing?.let { "P${it.position}" } ?: "—",
        title = "${driver.firstName} ${driver.lastName}",
        subtitle = "${driver.code} · ${driver.team}"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            ShareStat("Points", standing?.points ?: "0")
            ShareStat("Wins", standing?.wins ?: "0")
        }
    }
}
