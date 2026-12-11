package com.sana.racedash

import android.Manifest
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Renders the production Glance composition to real RemoteViews, never a parallel mock layout. */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class WidgetCollectionRenderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun installedProvidersExposeAllFourteenSpans() {
        val providers = AppWidgetManager.getInstance(context).installedProviders.filter { it.provider.packageName == context.packageName }
        assertEquals(14, providers.size)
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

    @Test fun heldWidgetsReplaceResultsAndRetiredDriversKeepPriorStats() = runBlocking {
        val published = previewSnapshot()
        val resultWidgets = listOf(WidgetKind.LAST_SESSION, WidgetKind.WDC_COMPACT, WidgetKind.WCC_COMPACT,
            WidgetKind.DRIVERS_STANDINGS, WidgetKind.TEAMS_STANDINGS, WidgetKind.FAVOURITE_DRIVER,
            WidgetKind.FAVOURITE_TEAM, WidgetKind.DRIVER_TIMELINE, WidgetKind.TEAM_MINI)
        for (kind in resultWidgets) {
            render(kind, published, 360, 224, 1f, ThemeMode.GREY, "held_${kind.key}", resultsHeld = true) { texts ->
                assertTrue(texts.joinToString(), texts.any { it.equals("Results held", ignoreCase = true) })
                assertFalse(texts.joinToString(), texts.any { "Leclerc" in it || "120.5" in it || "225" in it })
            }
        }
        val next = WidgetSnapshot(season = 2027, gridDriverIds = setOf("qa-driver"))
        render(WidgetKind.FAVOURITE_DRIVER, next, 360, 224, 1f, ThemeMode.GREY, "retired-driver",
            previous = published, selection = "leclerc") { texts ->
            assertTrue(texts.joinToString(), texts.any { "Not on the 2027 grid" in it })
            assertTrue(texts.joinToString(), texts.any { "120.5" in it })
        }
    }

    @Test fun boundStandingsStayHeldAcrossHostRestartAndRevealAgain() = runBlocking {
        assertTrue("Load the 2026 emulator fixture before binding the widget", WidgetData.refresh(context))
        val leader = WidgetData.read(context).drivers.first()
        val points = requireNotNull(leader.points)
        val host = AppWidgetHost(context, 0x524448)
        val manager = AppWidgetManager.getInstance(context)
        val kind = WidgetKind.WDC_COMPACT
        val settings = SettingsPreferences(context)
        val race = "2026-23-gp"
        val id = host.allocateAppWidgetId()
        lateinit var view: AppWidgetHostView
        fun listen() {
            instrumentation.runOnMainSync {
                host.startListening()
                view = host.createView(context, id, requireNotNull(manager.getAppWidgetInfo(id)))
            }
        }
        fun text(): List<String> {
            var labels = emptyList<String>()
            instrumentation.runOnMainSync { labels = textViews(view).map { it.text.toString() } }
            return labels
        }
        suspend fun waitFor(stage: String, label: String) {
            val found = withTimeoutOrNull(15_000) {
                while (text().none { it.contains(label, ignoreCase = true) }) delay(100)
                true
            }
            assertTrue("$stage: expected $label, rendered ${text()}", found == true)
        }
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.BIND_APPWIDGET)
        try {
            val provider = ComponentName(context, context.packageName + ".widget." + kind.providerName)
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, provider, Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 220)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 220)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
            }))
            listen()
            WidgetRefresh.updateAll(context)
            waitFor("before hold", points)
            settings.holdResults(race, System.currentTimeMillis() + 300_000)
            WidgetRefresh.updateAll(context)
            waitFor("after hold", "Results held")
            assertTrue(text().none { it == leader.code || it == points })
            instrumentation.runOnMainSync { host.stopListening() }
            listen()
            waitFor("after host restart", "Results held")
            settings.revealResults(race)
            WidgetRefresh.updateAll(context)
            waitFor("after reveal", points)
            assertTrue(text().none { it.equals("Results held", ignoreCase = true) })
        } finally {
            settings.revealResults(race)
            instrumentation.runOnMainSync { host.stopListening() }
            host.deleteAppWidgetId(id)
            host.deleteHost()
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    private suspend fun render(kind: WidgetKind, data: WidgetSnapshot, width: Int, height: Int, scale: Float, theme: ThemeMode,
                               file: String, configured: Boolean = true, resultsHeld: Boolean = false,
                               previous: WidgetSnapshot? = null, selection: String? = null,
                               checkText: (List<String>) -> Unit = {}) {
        val config = android.content.res.Configuration(context.resources.configuration).apply { fontScale = scale }
        val renderContext = context.createConfigurationContext(config)
        val selected = selection ?: if (!configured) null else when (kind.selection) {
            WidgetSelection.DRIVER -> data.drivers.firstOrNull()?.id
            WidgetSelection.TEAM -> data.teams.firstOrNull()?.id
            WidgetSelection.CHAMPION -> data.champions.firstOrNull()?.id
            WidgetSelection.RACE -> data.races.lastOrNull()?.id?.toString()
            else -> null
        }
        val result = GlanceRemoteViews().compose(renderContext, DpSize(width.dp, height.dp)) {
            CollectionContent(renderContext, kind, data, selected, WidgetColors(theme), scale, preview = true,
                resultsHeld = resultsHeld, previous = previous)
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
            assertTrue("$file text", textViews(view).any { it.text.isNotBlank() })
            val clipped = clippedText(parent, 0, h)
            File(context.getExternalFilesDir(null), "widget-clipping-$file.txt").writeText(clipped.joinToString("\n"))
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            parent.draw(Canvas(bitmap))
            val folder = File(context.getExternalFilesDir(null), "widget-qa").apply { mkdirs() }
            File(folder, "$file.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            assertTrue("$file clipped: $clipped", clipped.isEmpty())
            checkText(textViews(view).map { it.text.toString() })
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
            timelines = mapOf("leclerc" to listOf(WidgetTimelinePoint(1, "15.5", true), WidgetTimelinePoint(2, null, true),
                WidgetTimelinePoint(3, "42.5", true), WidgetTimelinePoint(4, null, false))),
            champions = listOf(WidgetChampion("preview_champion", "Preview Champion", 3, 41, 65, 32, "Preview · illustrative career records")))
    }
}
