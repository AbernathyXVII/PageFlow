package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.widgets.WidgetKind
import com.gabriele.notionlocal.data.widgets.WidgetRef
import com.gabriele.notionlocal.data.widgets.WidgetStore
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.WidgetBlockContent
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Il clic destro su una barra di Life progress in una pagina** (03/12/2026, trovato dall'utente: "edit delle barre
 * funziona solo su telefono"): apre il menu della barra (Colore, Modifica, Elimina), non quello del blocco; fuori dalle
 * barre il clic destro apre ancora il menu del blocco.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopWidgetRightClickTest {
    private val dir: File = Files.createTempDirectory("pageflow-widget-click").toFile()
    private val context = DesktopContext(dir)
    private var added: String? = null

    @After
    fun tearDown() {
        added?.let { WidgetStore.remove(it) }
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun aRightClickOnABarOpensItsMenu() {
        AppSettings.init(context)
        WidgetStore.init(context)
        val widget = WidgetStore.addToPage(WidgetKind.LIFE_PROGRESS)
        added = widget.id
        val block = BlockEntity(pageId = "page", type = BlockType.WIDGET, attrsJson = BlockAttrs.encode(BlockAttrs(widget = WidgetRef(widget.id))))
        var blockMenus = 0
        val scene = onWindowThread {
            ImageComposeScene(width = 700, height = 500, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            WidgetBlockContent(block = block, onLongPress = { blockMenus++ }, modifier = Modifier.width(600.dp))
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
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.let { it to node.boundsInRoot }
            }
        }
        fun rightClick(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isSecondaryPressed = true), button = PointerButton.Secondary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Secondary)
            }
            frames(10)
        }
        try {
            frames(20)
            val year = nodes().firstOrNull { it.first.startsWith("Year:") }?.second ?: throw AssertionError("manca la barra Year: ${nodes().map { it.first }}")
            rightClick(year.center)
            val menu = nodes().map { it.first }
            assertTrue("il menu della barra: $menu", "Edit" in menu && "Color" in menu)
            assertEquals("non il menu del blocco", 0, blockMenus)
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /**
     * **Lo zoom di un widget** (03/12/2026, chiesto dall'utente: gli stemmi dello Sport troppo piccoli): "+" in "Zoom"
     * nei tre puntini ingrandisce quello che c'è dentro, non il nome del widget in cima.
     */
    @Test
    fun zoomMakesTheInsideBigger() {
        AppSettings.init(context)
        WidgetStore.init(context)
        val widget = WidgetStore.addToPage(WidgetKind.LIFE_PROGRESS)
        added = widget.id
        val block = BlockEntity(pageId = "page", type = BlockType.WIDGET, attrsJson = BlockAttrs.encode(BlockAttrs(widget = WidgetRef(widget.id))))
        val scene = onWindowThread {
            ImageComposeScene(width = 700, height = 700, density = Density(1f)) {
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
        fun node(label: String) = nodes().lastOrNull { it.first.startsWith(label) }?.second ?: throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")
        fun click(label: String) {
            val at = node(label).center
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(10)
        }
        try {
            frames(20)
            val barBefore = node("Year:")
            val titleBefore = node("Life progress")
            click("Widget options")
            assertTrue("lo zoom nel menu: ${nodes().map { it.first }}", nodes().any { it.first == "100%" })
            click("Zoom in")
            click("Zoom in")
            assertEquals(1.25f, WidgetStore.state.zooms[widget.id])
            frames(10)
            val barAfter = node("Year:")
            val titleAfter = node("Life progress")
            assertTrue("il contenuto più grande: $barBefore → $barAfter", barAfter.height > barBefore.height * 1.15f)
            assertEquals("il nome in cima uguale", titleBefore.height, titleAfter.height, 0.5f)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
