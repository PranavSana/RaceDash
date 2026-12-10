package com.sana.racedash.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.Result
import com.sana.racedash.ui.components.*

@Composable
internal fun CommunityCollectionScreen(
    editorial: CommunityEditorial?,
    archive: Result<CommunityArchive>,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onRace: (String) -> Unit
) {
    val tracking = LocalTracking.current
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Column(Modifier.fillMaxSize()) {
        RDTopBar(editorial?.title ?: "Collections", onBack)
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("community-collection-list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp)
            ) {
                when (archive) {
                    Result.Loading -> item("collection-loading") { CommunityArchiveLoading() }
                    is Result.Error -> item("collection-error") { CommunityError(archive.message, onRetry) }
                    is Result.Success -> {
                        val collection = archive.data.collections.firstOrNull { it.editorial == editorial }
                        if (collection == null) {
                            item("collection-empty") { RDState("Collection unavailable", "Go back to Discover to browse the archive.", art = StateArtwork.ARCHIVE) }
                        } else {
                            item("collection-intro", contentType = "intro") {
                                Column(Modifier.padding(bottom = 20.dp)) {
                                    collection.editorial.cover?.let { cover ->
                                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                                            val height = if (wide) minOf(maxWidth / 2, 240.dp) else 180.dp
                                            RDPhoto(cover.res, cover.focus, Modifier.fillMaxWidth().height(height))
                                        }
                                        Spacer(Modifier.height(16.dp))
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        CommunityHeading(collection.editorial.title, style = MaterialTheme.typography.displayMedium)
                                        Text(collection.editorial.description, color = RD.secondary, style = MaterialTheme.typography.bodyLarge)
                                        Text(collection.summary, color = RD.secondary, style = MaterialTheme.typography.labelLarge)
                                        tracking?.snapshot?.let { ProgressMeter(it.progress(collection.races.map { race -> race.id })) }
                                        if (collection.editorial.revealsOutcome) {
                                            Text("This collection reveals race outcomes.", color = RD.secondary,
                                                style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                            val visible = if (collection.editorial.revealsOutcome) {
                                collection.races.filterNot { tracking?.obscured(it.id, protectUnknown = false) == true }
                            } else collection.races
                            if (visible.size < collection.races.size) item("spoiler-notice") {
                                Caption("Spoiler protection hides some races in this collection.", maxLines = Int.MAX_VALUE)
                            }
                            items(visible, key = { it.id }, contentType = { "race-ticket" }) { race ->
                                val note = collection.note(race).takeUnless { tracking?.obscured(race.id, protectUnknown = false) == true }
                                RaceTicket(race, note, watched = tracking?.snapshot?.byRace?.containsKey(race.id) == true) { onRace(race.id) }
                            }
                            item("collection-end") { HorizontalDivider(color = RD.hair) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CommunityArchiveLoading() {
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Loading race archive…", style = MaterialTheme.typography.titleMedium, color = RD.secondary)
        val frame = Modifier.fillMaxWidth().height(192.dp)
        if (rememberMotionEnabled()) ShimmerBox(frame, RD.Shape)
        else Box(frame.background(MaterialTheme.colorScheme.surfaceVariant, RD.Shape))
    }
}
