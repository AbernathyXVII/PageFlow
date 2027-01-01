package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.widgets.TimeZonesWidget
import com.gabriele.notionlocal.data.widgets.WidgetKind
import com.gabriele.notionlocal.data.widgets.WidgetRef
import com.gabriele.notionlocal.data.widgets.WidgetStore
import com.gabriele.notionlocal.ui.screen.WidgetBlockContent
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * **I fusi orari in una pagina larga** (dal 02/12/2026, chiesto dall'utente): al massimo tre orologi per riga, con lo
 * stesso spazio a sinistra, fra l'uno e l'altro e a destra, e l'elenco in due colonne. Come il widget della home del
 * PC: 6 orologi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h2400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimeZonesWideTest {

    /** I widget che questo test aggiunge allo store, che è uno per tutta la JVM: tolti dopo, così non disturbano gli altri test. */
    private val before = mutableSetOf<String>()

    @Before
    fun rememberWidgets() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        com.gabriele.notionlocal.data.settings.AppSettings.init(context)
        com.gabriele.notionlocal.data.widgets.WidgetStore.init(context)
        before += com.gabriele.notionlocal.data.widgets.WidgetStore.state.widgets.map { it.id }
    }

    @After
    fun removeOwnWidgets() {
        com.gabriele.notionlocal.data.widgets.WidgetStore.state.widgets.filter { it.id !in before }
            .forEach { com.gabriele.notionlocal.data.widgets.WidgetStore.remove(it.id) }
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun clocksSitCloseInOneRowAndTheListHasTwoColumns() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppSettings.init(context)
        WidgetStore.init(context)
        val widget = WidgetStore.addToPage(WidgetKind.TIME_ZONES)
        WidgetStore.updateClock(widget.id, (widget as TimeZonesWidget).clocks.first().id) { it.copy(zoneId = "America/Los_Angeles") }
        listOf("America/New_York", "Asia/Shanghai", "Asia/Seoul", "Australia/Canberra", "Pacific/Auckland").forEach { WidgetStore.addClock(widget.id, it) }
        listOf("Pacific/Honolulu", "America/Denver", "Europe/London", "Asia/Dubai", "Asia/Bangkok", "Pacific/Fiji").forEach { WidgetStore.addToZoneList(widget.id, it) }
        val block = BlockEntity(pageId = "home", type = BlockType.WIDGET, attrsJson = BlockAttrs.encode(BlockAttrs(widget = WidgetRef(widget.id))))
        compose.setContent {
            NotionLocalTheme { WidgetBlockContent(block = block, onLongPress = null, modifier = Modifier.width(620.dp)) }
        }
        compose.waitForIdle()

        fun bounds(text: String) = compose.onAllNodesWithText(text).onFirst().getBoundsInRoot()
        val clocks = listOf("Los Angeles", "New York", "Shanghai", "Seoul", "Canberra", "Auckland").map { bounds(it) }
        // Tre per riga (chiesto dall'utente): due righe da tre, una sotto l'altra…
        val (first, second) = clocks.take(3) to clocks.drop(3)
        assertTrue("prima riga: ${first.map { it.top }}", first.all { abs(it.top.value - first[0].top.value) < 1f })
        assertTrue("seconda riga: ${second.map { it.top }}", second.all { abs(it.top.value - second[0].top.value) < 1f })
        assertTrue("la seconda sotto la prima", second[0].top.value > first[0].bottom.value)
        // …con lo stesso spazio a sinistra, fra l'uno e l'altro e a destra (chiesto dall'utente): l'orologio è largo
        // 120, e il contenuto della scheda va da 12 a 620 - 12 (i margini della scheda e della colonna).
        listOf(first, second).forEach { row ->
            val centers = row.map { (it.left.value + it.right.value) / 2 }
            val steps = centers.zipWithNext { a, b -> b - a }
            steps.forEach { assertEquals(steps[0], it, 1.5f) }
            val gap = steps[0] - 120f
            val left = centers.first() - 60f - 12f
            val right = (620f - 12f) - (centers.last() + 60f)
            assertEquals("a sinistra come fra due orologi", gap, left, 2f)
            assertEquals("a destra come fra due orologi", gap, right, 2f)
        }
        // Le colonne allineate fra le due righe.
        assertEquals(first[0].left.value + first[0].right.value, second[0].left.value + second[0].right.value, 3f)

        // L'elenco da ovest a est in due colonne: Honolulu, Denver, London a sinistra; Dubai, Bangkok, Fiji a destra.
        val honolulu = bounds("Honolulu")
        val dubai = bounds("Dubai")
        assertEquals("Dubai in cima alla seconda colonna", honolulu.top.value, dubai.top.value, 1f)
        assertTrue("Dubai a destra di Honolulu", dubai.left.value > honolulu.right.value)

        // La foto, per guardarla a occhio (non è un confronto): app/build/widget-screenshots/time-zones-wide.png.
        val root = compose.activity.window.decorView.rootView
        val bitmap = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        val height = (dubai.bottom.value + 120).toInt().coerceAtMost(bitmap.height)
        val cropped = android.graphics.Bitmap.createBitmap(bitmap, 0, 0, minOf(640, bitmap.width), height)
        val dir = File("build/widget-screenshots").apply { mkdirs() }
        File(dir, "time-zones-wide.png").outputStream().use { cropped.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * **La ✓ sui fusi già nell'elenco anche sul telefono** (01/01/2027, chiesta dall'utente sul PC): la scelta del fuso è
     * la stessa, nel pannello che sale dal basso.
     */
    @Test
    fun thePickerTicksTheZonesAlreadyInTheList() {
        val widget = WidgetStore.addToPage(WidgetKind.TIME_ZONES)
        listOf("Pacific/Niue", "Pacific/Honolulu").forEach { WidgetStore.addToZoneList(widget.id, it) }
        val block = BlockEntity(pageId = "home", type = BlockType.WIDGET, attrsJson = BlockAttrs.encode(BlockAttrs(widget = WidgetRef(widget.id))))
        compose.setContent {
            NotionLocalTheme { WidgetBlockContent(block = block, onLongPress = null, modifier = Modifier.width(620.dp)) }
        }
        compose.onNodeWithText("Add to the list").performClick()
        compose.waitForIdle()
        val ticked = compose.onAllNodes(hasContentDescription("Already in the list") and hasAnyAncestor(isDialog()), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals("una ✓ per Niue e una per Honolulu", 2, ticked.size)
    }
}
