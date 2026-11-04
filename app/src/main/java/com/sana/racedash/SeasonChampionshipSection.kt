package com.sana.racedash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.ChampionshipStanding
import com.sana.racedash.data.SeasonChampionship
import com.sana.racedash.ui.components.Caption
import com.sana.racedash.ui.components.RD
import com.sana.racedash.ui.components.RDDisplay
import com.sana.racedash.ui.components.RDLabel

/** Contributes to the season's single scroll, including the expanded full classification. */
internal fun LazyListScope.seasonChampionshipItems(
    championship: SeasonChampionship,
    selectedTab: Int,
    expanded: Boolean,
    onTabChange: (Int) -> Unit,
    onExpandedChange: (Boolean) -> Unit,
    onDriverStanding: (ChampionshipStanding) -> Unit = {},
    onConstructorStanding: (ChampionshipStanding) -> Unit = {}
) {
    val drivers = selectedTab == 0
    val category = if (drivers) "drivers" else "constructors"
    val rows = if (drivers) championship.drivers else championship.constructors
    item(key = "championship-summary", contentType = "championship-summary") {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp)) {
            val driver = if (championship.completed) championship.driverChampion else championship.drivers.firstOrNull { it.position == 1 }
            val constructor = if (championship.completed) championship.constructorChampion else championship.constructors.firstOrNull { it.position == 1 }
            if (driver != null) {
                RDLabel(if (championship.completed) "Drivers' World Champion" else "Drivers' Championship leader")
                RDDisplay(driver.name, Modifier.padding(top = 6.dp).testTag("driver-champion"), size = 28)
                Caption(listOfNotNull(driver.team, "${driver.points} pts", driver.wins?.let { "$it wins" }).joinToString(" · "), Modifier.padding(top = 6.dp), maxLines = Int.MAX_VALUE)
            } else {
                Text("Championship not started", color = RD.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                Caption("Standings appear after the first completed Grand Prix.", Modifier.padding(top = 6.dp), maxLines = Int.MAX_VALUE)
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp), color = RD.hair)
            if (!championship.constructorsContested) {
                ConstructorsNotContested()
            } else if (constructor != null) {
                RDLabel(if (championship.completed) "Constructors' World Champion" else "Constructors' Championship leader")
                Text(constructor.name, Modifier.padding(top = 5.dp).testTag("constructor-champion"), color = RD.ink, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium)
                Caption("${constructor.points} pts" + (constructor.wins?.let { " · $it wins" } ?: ""), Modifier.padding(top = 3.dp), maxLines = Int.MAX_VALUE)
            }
        }
    }
    if (championship.drivers.isEmpty() && championship.constructors.isEmpty()) return
    item(key = "championship-tabs", contentType = "championship-tabs") {
        Column {
            HorizontalDivider(color = RD.hair)
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                RDLabel("Championship standings", Modifier.semantics { heading() })
                if (!championship.completed) Caption(championship.snapshotRound?.let { "After round $it" } ?: "Season to date", Modifier.padding(top = 3.dp), maxLines = Int.MAX_VALUE)
            }
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                listOf("Drivers", "Constructors").forEachIndexed { index, title ->
                    Column(Modifier.weight(1f).selectable(selectedTab == index, role = Role.Tab, onClick = { onTabChange(index) })) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(title, color = if (selectedTab == index) RD.ink else RD.secondary, fontSize = 13.sp, fontWeight = if (selectedTab == index) FontWeight.SemiBold else FontWeight.Normal)
                        }
                        HorizontalDivider(thickness = if (selectedTab == index) 2.dp else 1.dp, color = if (selectedTab == index) RD.ink else RD.hair)
                    }
                }
            }
        }
    }
    if (!drivers && !championship.constructorsContested) {
        item(key = "constructors-not-contested", contentType = "championship-message") {
            Column(Modifier.padding(vertical = 16.dp).testTag("constructors-not-contested")) { ConstructorsNotContested() }
        }
    } else {
        items(if (expanded) rows else rows.take(5), key = { "standing-$category-${it.id}" }, contentType = { "championship-standing" }) { standing ->
            ChampionshipStandingRow(standing, category, championship.completed && standing.position == 1) {
                if (drivers) onDriverStanding(standing) else onConstructorStanding(standing)
            }
        }
        if (rows.size > 5) item(key = "championship-expansion-$category", contentType = "championship-expansion") {
            TextButton(onClick = { onExpandedChange(!expanded) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { stateDescription = if (expanded) "Expanded" else "Top five" }) {
                Text(if (expanded) "Show less" else "Show all $category", color = RD.ink, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ConstructorsNotContested() {
    Text("Constructors' Championship not contested", color = RD.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    Caption("Introduced in 1958", Modifier.padding(top = 3.dp), maxLines = Int.MAX_VALUE)
}

@Composable
private fun ChampionshipStandingRow(standing: ChampionshipStanding, category: String, champion: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("standing-$category-${standing.id}")
        .clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) {}) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth / LocalDensity.current.fontScale < 300.dp
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                StandingRank(standing.position)
                Column(Modifier.weight(1f)) {
                    Text(standing.name, Modifier.testTag("standing-name-$category-${standing.id}"), color = RD.ink, fontSize = 14.sp, fontWeight = if (standing.position == 1) FontWeight.SemiBold else FontWeight.Medium)
                    standing.team?.let { Caption(it, Modifier.padding(top = 2.dp).testTag("standing-team-$category-${standing.id}"), maxLines = Int.MAX_VALUE) }
                    if (champion) RDLabel("World Champion", Modifier.padding(top = 3.dp))
                    if (compact) Text("${standing.points} pts", Modifier.padding(top = 6.dp).testTag("standing-points-$category-${standing.id}"), color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                if (!compact) Text("${standing.points} pts", Modifier.padding(start = 12.dp).testTag("standing-points-$category-${standing.id}"), color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        HorizontalDivider(color = RD.hair)
    }
}
