package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.widgets.WidgetKind
import com.gabriele.notionlocal.data.widgets.WidgetRef
import com.gabriele.notionlocal.data.widgets.WidgetStore
import com.gabriele.notionlocal.data.widgets.cityName
import com.gabriele.notionlocal.data.widgets.gmtLabel
import com.gabriele.notionlocal.data.widgets.selectableZoneIds
import com.gabriele.notionlocal.data.widgets.sortedWestToEast
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.BesideArea
import com.gabriele.notionlocal.ui.screen.WidgetBlockContent
import com.gabriele.notionlocal.ui.screen.panelSizeBeside
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId

/**
 * **La scelta di un fuso orario sul PC** (01/01/2027, chiesto dall'utente): il riquadro si apre accanto al widget,
 * senza coprirlo, così si vede cosa c'è già; una riga fra i fusi con un'ora diversa; i fusi già nell'elenco hanno la ✓.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopTimeZonePickerTest {
    private val dir: File = Files.createTempDirectory("pageflow-zone-picker").toFile()
    private val context = DesktopContext(dir)
    private var added: String? = null

    @After
    fun tearDown() {
        added?.let { WidgetStore.remove(it) }
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun thePickerOpensBesideTheWidgetAndTicksTheZonesInTheList() {
        AppSettings.init(context)
        WidgetStore.init(context)
        val widget = WidgetStore.addToPage(WidgetKind.TIME_ZONES)
        added = widget.id
        // Due fusi fra i primi della scelta (che va da ovest a est), così le loro righe si vedono senza scorrere.
        val first = sortedWestToEast(selectableZoneIds(), Instant.now()).take(6)
        val inList = listOf(first[1], first[4])
        inList.forEach { WidgetStore.addToZoneList(widget.id, it) }
        val block = BlockEntity(pageId = "page", type = BlockType.WIDGET, attrsJson = BlockAttrs.encode(BlockAttrs(widget = WidgetRef(widget.id))))
        val scene = onWindowThread {
            ImageComposeScene(width = 1200, height = 800, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            WidgetBlockContent(block = block, onLongPress = {}, modifier = Modifier.width(600.dp))
                        }
                    }
                }
            }
        }
        var time = 0L
        fun frames(count: Int) = repeat(count) {
            onWindowThread { scene.render(time) }
            time += 100_000_000L
            Thread.sleep(30)
        }
        fun nodes(): List<Pair<String, Rect>> = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
                (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(""))?.let { it to node.boundsInRoot }
            }
        }
        fun node(label: String) = nodes().lastOrNull { it.first == label }?.second ?: throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")
        try {
            frames(20)
            val add = node("Add to the list").center
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, add, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, add, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, add, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(10)
            onWindowThread { Bitmap.makeFromImage(scene.render(time)) }.also {
                File("build/desktop-screenshots", "timezone-picker.png").apply { parentFile.mkdirs() }
                    .writeBytes(Image.makeFromBitmap(it).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            }
            // Il titolo ha 16 di margine dal bordo del riquadro; la scheda del widget finisce a 600 (largo 600, nella pagina
            // senza margini ai lati).
            val title = node("Choose a time zone")
            assertTrue("il riquadro a destra della scheda del widget: $title", title.left - 16 >= 600f)

            val ticks = nodes().filter { it.first == "Already in the list" }.map { it.second }
            assertEquals("una ✓ per ogni fuso dell'elenco", inList.size, ticks.size)
            // La ✓ sta sulla riga della città più vicina in altezza, fra quelle del riquadro (i nomi nel widget sono a sinistra).
            val cities = nodes().filter { (text, r) -> r.left > 600f && text in first.map { cityName(it) } }
            val ticked = ticks.map { tick -> cities.minByOrNull { (_, r) -> kotlin.math.abs(r.center.y - tick.center.y) }?.first }.toSet()
            assertEquals("le ✓ sulle righe dei fusi dell'elenco", inList.map { cityName(it) }.toSet(), ticked)

            // Fra due fusi con un'ora diversa c'è una riga alta 1: lì le città sono più distanti di 1 (fra i primi sei
            // c'è sempre un cambio, GMT-11 → GMT-10, anche con l'ora legale).
            val now = Instant.now()
            val changes = first.zipWithNext { a, b -> gmtLabel(ZoneId.of(a), now) != gmtLabel(ZoneId.of(b), now) }
            assertTrue("un cambio d'ora fra i primi sei", changes.any { it } && !changes.all { it })
            val steps = first.map { id -> cities.single { it.first == cityName(id) }.second.top }.zipWithNext { a, b -> b - a }
            val row = steps.min()
            steps.forEachIndexed { i, step ->
                assertEquals("fra ${cityName(first[i])} e ${cityName(first[i + 1])}: $steps", row + if (changes[i]) 1f else 0f, step, 0.5f)
            }
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /** Dove va il riquadro (320×784) in una finestra 1200×800, con la zona del widget in posti diversi. */
    @Test
    fun thePanelGoesWhereTheWidgetIsNot() {
        val window = IntSize(1200, 800)
        val full = IntSize(320, 784)
        val min = IntSize(260, 320)
        val clicked = object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset(-1, -1)
        }
        fun place(area: IntRect): Pair<IntSize, IntOffset> {
            val size = panelSizeBeside(area, window, full, min, 8)
            return size to BesideArea(area, 8, clicked).calculatePosition(IntRect(0, 0, 0, 0), window, LayoutDirection.Ltr, size)
        }
        // A destra c'è posto: grande come sempre, a destra.
        assertEquals(IntSize(320, 784) to IntOffset(608, 8), place(IntRect(0, 0, 600, 500)))
        // A destra no, a sinistra solo 284: più stretto, a sinistra.
        assertEquals(IntSize(284, 784) to IntOffset(8, 8), place(IntRect(300, 100, 1100, 500)))
        // Ai lati niente: sotto, basso quanto lo spazio che c'è.
        assertEquals(IntSize(320, 384) to IntOffset(50, 408), place(IntRect(50, 100, 1150, 400)))
        // Da nessuna parte: come sempre, accanto al clic.
        assertEquals(IntSize(320, 784) to IntOffset(-1, -1), place(IntRect(0, 0, 1200, 800)))
    }
}
