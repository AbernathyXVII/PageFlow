package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * **I fusi orari in una pagina larga** (dal 02/12/2026, chiesto dall'utente): gli orologi accostati, a 12 punti l'uno
 * dall'altro e al massimo tre per riga, e l'elenco in due colonne. Come il widget della home del PC: 6 orologi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h2400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimeZonesWideTest {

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
            NotionLocalTheme { WidgetBlockContent(block = block, onLongPress = null, modifier = Modifier.width(900.dp)) }
        }
        compose.waitForIdle()

        fun bounds(text: String) = compose.onAllNodesWithText(text).onFirst().getBoundsInRoot()
        val clocks = listOf("Los Angeles", "New York", "Shanghai", "Seoul", "Canberra", "Auckland").map { bounds(it) }
        // Tre per riga (chiesto dall'utente): due righe da tre, una sotto l'altra…
        val (first, second) = clocks.take(3) to clocks.drop(3)
        assertTrue("prima riga: ${first.map { it.top }}", first.all { abs(it.top.value - first[0].top.value) < 1f })
        assertTrue("seconda riga: ${second.map { it.top }}", second.all { abs(it.top.value - second[0].top.value) < 1f })
        assertTrue("la seconda sotto la prima", second[0].top.value > first[0].bottom.value)
        // …e accostati: i centri a 132 punti (120 l'orologio, 12 lo spazio), le colonne allineate.
        listOf(first, second).forEach { row ->
            val centers = row.map { (it.left.value + it.right.value) / 2 }
            centers.zipWithNext { a, b -> assertEquals(132f, b - a, 1.5f) }
        }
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
        val cropped = android.graphics.Bitmap.createBitmap(bitmap, 0, 0, minOf(920, bitmap.width), height)
        val dir = File("build/widget-screenshots").apply { mkdirs() }
        File(dir, "time-zones-wide.png").outputStream().use { cropped.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
