package com.sana.racedash.ui.awards

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.ConstructorBrand
import com.sana.racedash.data.SeasonAward
import com.sana.racedash.ui.components.*

@Composable
fun SeasonAwardsScreen(season: Int, awards: List<SeasonAward>, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Season awards", onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                RDDisplay(season.toString(), size = 44)
                Caption("Worked out from published results and timing", Modifier.padding(top = 4.dp, bottom = 8.dp), maxLines = 2)
            }
            if (awards.isEmpty()) item { RDState("No awards yet", "They appear once the first race results are in.") }
            items(awards, key = { it.title }) { award ->
                RDCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (award.team.isNotBlank()) TeamLogo(ConstructorBrand.resolve(award.team), Modifier.size(40.dp))
                        Column(Modifier.weight(1f)) {
                            RDLabel(award.title)
                            Text(award.name, Modifier.padding(top = 5.dp), color = RD.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Caption(award.detail, Modifier.padding(top = 2.dp), maxLines = 3)
                        }
                        Text(award.value, color = RD.ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
}
