package com.sana.racedash.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.FanRace
import com.sana.racedash.data.OPENF1_FIRST_SEASON
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.data.legacyOutline
import com.sana.racedash.ui.components.RD
import com.sana.racedash.ui.components.RDCircuit
import com.sana.racedash.ui.components.RDEraPlateOrPlaceholder
import java.time.LocalDate

internal fun FanRace.trackingRace(): TrackingRace? {
    val raceDate = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
    return TrackingRace(RaceIdentity(season, round), name, raceDate, circuit, "", outlineKey)
}

internal val FanRace.outlineKey: String?
    get() = catalogOutline(season, circuit)

internal val TrackingRace.artworkKey: String?
    get() = outlineKey ?: catalogOutline(identity.season, circuit)

private fun catalogOutline(season: Int, circuit: String): String? =
    if (season < OPENF1_FIRST_SEASON) legacyOutline(circuit, season) else circuit.takeIf(String::isNotBlank)

/** The artwork is decorative because the surrounding ticket names the race. */
@Composable
internal fun CommunityCircuitPanel(outline: String?, season: Int?, modifier: Modifier = Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant, RD.Shape).clearAndSetSemantics {}, Alignment.Center) {
        if (outline == null) RDEraPlateOrPlaceholder(season) { CircuitPlaceholder() }
        else RDCircuit(outline, Modifier.fillMaxSize(), placeholder = { CircuitPlaceholder() },
            unavailable = { RDEraPlateOrPlaceholder(season) { CircuitPlaceholder() } })
    }
}

@Composable
private fun CircuitPlaceholder() {
    Icon(Icons.Outlined.Flag, contentDescription = null, Modifier.size(22.dp), tint = RD.tertiary)
}
