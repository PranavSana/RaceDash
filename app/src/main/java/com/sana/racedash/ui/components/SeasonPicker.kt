package com.sana.racedash.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Years come from the canonical catalog index; the UI only groups them for browsing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeasonPicker(seasons: List<Int>, selected: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
            val columns = when { LocalDensity.current.fontScale > 1.3f -> 2; maxWidth < 360.dp -> 3; else -> 4 }
            LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { RDDisplay("Choose season", size = 28); Caption("Selected season $selected", Modifier.padding(top = 8.dp)) }
                seasons.distinct().sortedDescending().groupBy { it / 10 * 10 }.forEach { (decade, years) ->
                    item(key = "decade-$decade") { RDLabel("${decade}s", Modifier.padding(top = 12.dp).semantics { heading() }, uppercase = false) }
                    years.chunked(columns).forEach { row ->
                        item(key = "years-${row.first()}") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { year ->
                                    val isSelected = selected == year
                                    PillButton(year.toString(), { onSelect(year); onDismiss() }, Modifier.weight(1f).semantics { this.selected = isSelected },
                                        primary = selected == year, horizontalPadding = 8.dp, selected = selected == year)
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
