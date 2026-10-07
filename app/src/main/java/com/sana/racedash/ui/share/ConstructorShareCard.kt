package com.sana.racedash.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.sana.racedash.Team
import com.sana.racedash.data.ConstructorStanding
import java.time.LocalDate

@Composable
fun ConstructorShareCard(team: Team, standing: ConstructorStanding?) {
    ShareFrame(
        accent = team.color,
        kicker = "Constructors' championship · ${LocalDate.now().year}",
        hero = standing?.let { "P${it.position}" } ?: "—",
        title = team.shortName,
        subtitle = team.powerUnit
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            ShareStat("Points", standing?.points ?: "0")
            ShareStat("Wins", standing?.wins ?: "0")
            if (team.championships > 0) ShareStat("Titles", "${team.championships}")
        }
    }
}
