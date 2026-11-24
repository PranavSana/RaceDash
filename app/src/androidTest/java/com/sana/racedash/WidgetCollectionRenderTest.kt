package com.sana.racedash

import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.widget.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Renders the production Glance composition to real RemoteViews, never a parallel mock layout. */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class WidgetCollectionRenderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun installedProvidersExposeAllSeventeenSpans() {
        val providers = AppWidgetManager.getInstance(context).installedProviders.filter { it.provider.packageName == context.packageName }
        assertEquals(17, providers.size)
        WidgetKind.entries.forEach { kind ->
            val provider = providers.single { it.provider.className.endsWith(".${kind.providerName}") }
            assertEquals(kind.title, provider.loadLabel(context.packageManager))
            assertEquals(kind.spanX, provider.targetCellWidth)
            assertEquals(kind.spanY, provider.targetCellHeight)
            assertTrue(kind.title, provider.previewImage != 0)
        }
    }

    @Test fun canonicalArtworkAndDistinctCircuitShapesAreAvailable() {
        for (id in listOf("modern-andrea-kimi-antonelli", "max_verstappen", "leclerc", "hamilton")) {
            assertTrue(id, WidgetArtwork.portrait(context, id) != 0)
        }
        for (id in listOf("ferrari", "mercedes", "mclaren", "red_bull")) {
            assertTrue(id, WidgetArtwork.logo(context, id) != 0)
        }
        assertEquals(0, WidgetArtwork.portrait(context, "missing-driver"))
        assertEquals(0, WidgetArtwork.logo(context, "missing-constructor"))
        val ink = WidgetColors(ThemeMode.LIGHT).ink
        val vegas = requireNotNull(WidgetArtwork.circuit(context, "Las Vegas", ink))
        val monaco = requireNotNull(WidgetArtwork.circuit(context, "Circuit de Monaco", ink))
        assertFalse(vegas.sameAs(monaco))
        assertSame(monaco, WidgetArtwork.circuit(context, "Monte Carlo", ink))
        assertNull(WidgetArtwork.circuit(context, "Unknown venue", ink))
    }

    @Test fun renderAllKindsAtDefaultLargeTextLightAndConstrainedBounds() = runBlocking {
        val data = previewSnapshot()
        for (kind in WidgetKind.entries) {
            val width = if (kind.spanX == 2) 170 else 360
            val height = if (kind.spanY == 1) 80 else 190
            render(kind, data, width, if (kind.spanY == 1) 104 else height, 1f, ThemeMode.LIGHT, "preview_${kind.key}")
            render(kind, data, width, if (kind.spanY == 1) 104 else 224, 1f, ThemeMode.GREY, "launcher_size_${kind.key}")
            render(kind, data, width, height, 1.5f, ThemeMode.LIGHT, "large_light_${kind.key}")
            render(kind, WidgetSnapshot(champions = data.champions), width, height, 1f, ThemeMode.AMOLED, "missing_${kind.key}", false)
            render(kind, data, if (kind.spanX == 2) 140 else 280, if (kind.spanY == 1) 65 else 150,
                1.5f, ThemeMode.GREY, "constrained_${kind.key}")
        }
    }

    @Test fun defaultSizeDisplaysTheWholePodiumAndFiveLeadingResults() = runBlocking {
        val data = previewSnapshot()
        val names = data.drivers.map { it.name }
        render(WidgetKind.LAST_RACE_PODIUM, data, 290, 115, 1f, ThemeMode.LIGHT, "real_size_podium",
            expected = names.take(3).toSet())
        render(WidgetKind.LAST_RACE_TOP_RESULTS, data, 290, 115, 1f, ThemeMode.GREY, "real_size_top_results",
            expected = names.toSet())
    }

    private suspend fun render(kind: WidgetKind, data: WidgetSnapshot, width: Int, height: Int, scale: Float, theme: ThemeMode,
                               file: String, configured: Boolean = true, expected: Set<String> = emptySet()) {
        val config = android.content.res.Configuration(context.resources.configuration).apply { fontScale = scale }
        val renderContext = context.createConfigurationContext(config)
        val selected = if (!configured) null else when (kind.selection) {
            WidgetSelection.DRIVER -> data.drivers.firstOrNull()?.id
            WidgetSelection.TEAM -> data.teams.firstOrNull()?.id
            WidgetSelection.CHAMPION -> data.champions.firstOrNull()?.id
            WidgetSelection.RACE -> data.races.lastOrNull()?.id?.toString()
            else -> null
        }
        val result = GlanceRemoteViews().compose(renderContext, DpSize(width.dp, height.dp)) {
            CollectionContent(renderContext, kind, data, selected, WidgetColors(theme), scale, preview = true)
        }
        instrumentation.runOnMainSync {
            val density = renderContext.resources.displayMetrics.density
            val w = (width * density).toInt()
            val h = (height * density).toInt()
            val parent = FrameLayout(renderContext)
            val view = result.remoteViews.apply(renderContext, parent)
            parent.addView(view, ViewGroup.LayoutParams(w, h))
            parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            parent.layout(0, 0, w, h)
            val texts = textViews(view).map { it.text.toString() }.toSet()
            assertTrue("$file text", texts.any { it.isNotBlank() })
            assertTrue("$file missing ${expected - texts}", texts.containsAll(expected))
            val clipped = clippedText(parent, 0, h)
            File(context.getExternalFilesDir(null), "widget-clipping-$file.txt").writeText(clipped.joinToString("\n"))
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            parent.draw(Canvas(bitmap))
            val folder = File(context.getExternalFilesDir(null), "widget-qa").apply { mkdirs() }
            File(folder, "$file.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            assertTrue("$file clipped: $clipped", clipped.isEmpty())
        }
    }

    private fun clippedText(view: View, top: Int, clipBottom: Int): List<String> {
        val bottom = minOf(clipBottom, top + view.height)
        return when (view) {
            is TextView -> if (view.text.isNotBlank() && (view.layout?.height ?: 0) + view.paddingTop + view.paddingBottom > bottom - top + 2)
                listOf("${view.text}: need=${view.layout?.height} available=${bottom - top}") else emptyList()
            is ViewGroup -> (0 until view.childCount).flatMap { child ->
                val v = view.getChildAt(child)
                clippedText(v, top + v.top, bottom)
            }
            else -> emptyList()
        }
    }

    private fun textViews(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { textViews(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun previewSnapshot(): WidgetSnapshot {
        val now = System.currentTimeMillis()
        val teams = listOf("Ferrari", "Example Racing", "Sample Motorsport", "Preview Works", "Example GP")
        val drivers = teams.mapIndexed { index, team -> WidgetStanding(if (index == 0) "leclerc" else "preview_$index", if (index == 0) "Charles Leclerc" else "Preview Driver ${index + 1}", if (index == 0) "LEC" else "D${index + 1}", team,
            index + 1, listOf("120.5", "104", "91", "82", "67")[index], "2") }
        val constructors = teams.mapIndexed { index, name -> WidgetStanding(if (index == 0) "ferrari" else "team_$index", name, "T${index + 1}", name,
            index + 1, listOf("225", "196.5", "178", "160", "129")[index], "3", listOf("D${index + 1}", "D${index + 6}")) }
        val races = (1..4).map { round ->
            val start = now + (round - 2) * 7 * 86_400_000L
            WidgetRace(round, round, if (round == 4) "Monaco Grand Prix" else "Las Vegas Grand Prix", if (round == 4) "Monaco" else "Las Vegas", if (round == 4) "Monte Carlo" else "Las Vegas", start,
                if (round <= 2) SessionStatus.COMPLETED else SessionStatus.SCHEDULED,
                listOf("Practice 1", "Practice 2", "Practice 3", "Qualifying", "Race").mapIndexed { index, session ->
                    WidgetSession(session, start - (4 - index) * 12 * 3_600_000L, 60,
                        if (round <= 2) SessionStatus.COMPLETED else SessionStatus.SCHEDULED)
                })
        }
        return WidgetSnapshot(updatedAt = now, drivers = drivers, teams = constructors, races = races,
            lastSession = WidgetSessionResult(2, "Preview GP", "Qualifying", now - 86_400_000,
                drivers.mapIndexed { i, d -> WidgetResult(i + 1, d.name, d.code, d.team, "1:23.456") }),
            lastRace = WidgetLastRace(2, 2, "Las Vegas Grand Prix", now - 86_400_000,
                drivers.mapIndexed { i, d -> WidgetResult(i + 1, d.name, d.code, d.team, "+1.000") }),
            timelines = mapOf("leclerc" to listOf(WidgetTimelinePoint(1, "15.5", true), WidgetTimelinePoint(2, null, true),
                WidgetTimelinePoint(3, "42.5", true), WidgetTimelinePoint(4, null, false))),
            champions = listOf(WidgetChampion("preview_champion", "Preview Champion", 3, 41, 65, 32, "Preview · illustrative career records")))
    }
}
