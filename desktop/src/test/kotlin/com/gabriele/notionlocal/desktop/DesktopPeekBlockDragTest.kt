package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.settings.OpenMode
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.navigation.AppNavHost
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Blocchi trascinati dal Side peek nella pagina sotto** (09/12/2026, chiesto dall'utente: «permettimi di
 * spostare pagine, database e blocchi in generale da una pagina aperta in Side peek a quella originale»):
 * preso per i sei puntini nel pannello e lasciato sulla pagina a sinistra, il blocco ci va, al posto della
 * linea blu, con le righe che ha dentro; il collegamento a una sottopagina porta con sé la sottopagina.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopPeekBlockDragTest {
    private val dir: File = Files.createTempDirectory("pageflow-peekblockdrag").toFile()
    private val context = DesktopContext(dir)
    private lateinit var repo: PageRepository

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        AppSettings.sidebarPinned = false
        AppSettings.lastVisitedRoute = null
        AppSettings.pcTabs = null
        AppSettings.openPagesAs = OpenMode.SIDE_PEEK
        repo = PageRepository(AppDatabase.getInstance(context))
        repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        repo.createPage(PageEntity(id = "side", title = "Side"))
        repo.createPage(PageEntity(id = "sub", title = "Sottopagina"))
        repo.saveBlock(BlockEntity(id = "link", pageId = PageEntity.ROOT_PAGE_ID, type = BlockType.PAGE_LINK, linkedPageId = "side", orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "uno", pageId = PageEntity.ROOT_PAGE_ID, type = BlockType.TOGGLE, textJson = """[{"text":"UNO"}]""", isExpanded = false, orderIndex = 1))
        repo.saveBlock(BlockEntity(id = "due", pageId = PageEntity.ROOT_PAGE_ID, type = BlockType.TOGGLE, textJson = """[{"text":"DUE"}]""", isExpanded = false, orderIndex = 2))
        repo.saveBlock(BlockEntity(id = "box", pageId = "side", type = BlockType.TOGGLE, textJson = """[{"text":"SCATOLA"}]""", isExpanded = true, orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "inner", pageId = "side", parentBlockId = "box", textJson = """[{"text":"DENTRO"}]""", orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "rest", pageId = "side", type = BlockType.TOGGLE, textJson = """[{"text":"RESTO"}]""", orderIndex = 1))
        repo.saveBlock(BlockEntity(id = "sublink", pageId = "side", type = BlockType.PAGE_LINK, linkedPageId = "sub", orderIndex = 2))
    }

    @After
    fun tearDown() {
        AppSettings.openPagesAs = OpenMode.CENTER_PEEK
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private fun block(id: String): BlockEntity = runBlocking { AppDatabase.getInstance(context).blockDao().getById(id) }!!

    @Test
    fun blocksDraggedOutOfTheSidePeekLandInThePageUnderIt() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 1200, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme { Surface(modifier = Modifier.fillMaxSize()) { AppNavHost(factory = factory) } }
                }
            }
        }
        var time = 0L
        fun frames(count: Int) = repeat(count) {
            onWindowThread { scene.render(time) }
            time += 100_000_000L
            Thread.sleep(30)
        }
        fun mouse(type: PointerEventType, at: Offset, pressed: Boolean) = onWindowThread {
            scene.sendPointerEvent(
                type, at, type = PointerType.Mouse,
                buttons = if (pressed) PointerButtons(isPrimaryPressed = true) else PointerButtons(),
                button = if (type == PointerEventType.Move) null else PointerButton.Primary
            )
        }
        fun shot(name: String): Bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }.also {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(Image.makeFromBitmap(it).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        fun texts(): List<Pair<String, Rect>> = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
                val text = node.config.getOrNull(SemanticsProperties.EditableText)?.text
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")
                text?.let { it.trim() to node.boundsInRoot }
            }
        }
        fun at(text: String, right: Boolean): Rect = texts().filter { it.first == text && (it.second.left > 600f) == right }.minByOrNull { it.second.top }?.second
            ?: throw AssertionError("manca \"$text\" (${if (right) "nel peek" else "sotto"}): ${texts()}")
        /** Preso per i sei puntini nel peek e lasciato in [to], a piccoli passi; la foto prima di lasciare. */
        fun drag(line: Rect, to: Offset, name: String): Bitmap {
            mouse(PointerEventType.Move, Offset(line.left + 20f, line.center.y), pressed = false)
            frames(3)
            val dots = texts().filter { it.first == "Block options" && it.second.left > 600f }.minByOrNull { kotlin.math.abs(it.second.center.y - line.center.y) }?.second
            assertNotNull("i sei puntini nel peek: ${texts()}", dots)
            val from = dots!!.center
            mouse(PointerEventType.Move, from, pressed = false)
            mouse(PointerEventType.Press, from, pressed = true)
            frames(1)
            for (i in 1..30) {
                mouse(PointerEventType.Move, from + (to - from) * (i / 30f), pressed = true)
                frames(1)
            }
            val before = shot(name)
            mouse(PointerEventType.Release, to, pressed = false)
            frames(15)
            return before
        }
        /** I punti blu della linea di dove cadrà il blocco, fra [xs]. */
        fun blue(bitmap: Bitmap, xs: IntRange): Int = (0 until bitmap.height).sumOf { y ->
            xs.count { x -> bitmap.getColor(x, y).let { c -> ((c shr 16) and 0xFF) < 80 && (c and 0xFF) > 180 && ((c shr 8) and 0xFF) in 100..160 } }
        }
        try {
            frames(25)
            mouse(PointerEventType.Move, Offset(128f, PEEK_LINK_Y), pressed = false)
            mouse(PointerEventType.Press, Offset(128f, PEEK_LINK_Y), pressed = true)
            mouse(PointerEventType.Release, Offset(128f, PEEK_LINK_Y), pressed = false)
            frames(25)
            shot("peek_block_drag_open")

            // "SCATOLA", col suo "DENTRO", portata sulla metà bassa di "DUE" a sinistra, dal margine dei puntini: va sotto.
            val due = at("DUE", right = false)
            val during = drag(at("SCATOLA", right = true), Offset(due.left - 40f, due.bottom - 3f), "peek_block_drag_line")
            assertTrue("la linea blu nella pagina sotto", blue(during, 0 until 590) > 20)
            assertEquals("nella pagina sotto", PageEntity.ROOT_PAGE_ID, block("box").pageId)
            assertEquals("dopo DUE", listOf("link", "uno", "due", "box"), runBlocking { repo.getBlocksOnce(PageEntity.ROOT_PAGE_ID) }.filter { it.parentBlockId == null }.map { it.id })
            assertEquals("la riga di dentro con lui", PageEntity.ROOT_PAGE_ID, block("inner").pageId)
            assertEquals("ancora dentro il toggle", "box", block("inner").parentBlockId)
            assertEquals("nel peek si chiude il buco", 0, block("rest").orderIndex)

            // Il collegamento alla sottopagina, sulla metà alta di "UNO": va sopra, con la sua pagina.
            val uno = at("UNO", right = false)
            drag(at("Sottopagina", right = true), Offset(uno.left + 60f, uno.top + 3f), "peek_block_drag_link")
            assertEquals("il collegamento nella pagina sotto", PageEntity.ROOT_PAGE_ID, block("sublink").pageId)
            assertEquals("prima di UNO", listOf("link", "sublink", "uno", "due", "box"), runBlocking { repo.getBlocksOnce(PageEntity.ROOT_PAGE_ID) }.filter { it.parentBlockId == null }.map { it.id })
            assertEquals("nel peek resta RESTO", listOf("rest"), runBlocking { repo.getBlocksOnce("side") }.map { it.id })
            shot("peek_block_drag_done")
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /** Un collegamento non va dentro la pagina che apre, né in una che sta dentro di lei: la pagina finirebbe dentro se stessa. */
    @Test
    fun aPageLinkDoesNotGoInsideItsOwnPage() = runBlocking {
        repo.createPage(PageEntity(id = "deep", title = "Deep"))
        repo.saveBlock(BlockEntity(id = "back", pageId = "sub", type = BlockType.PAGE_LINK, linkedPageId = "deep", orderIndex = 0))
        assertFalse("dentro la sottopagina stessa", repo.moveBlockToPage("sublink", "sub"))
        assertFalse("dentro una pagina della sottopagina", repo.moveBlockToPage("sublink", "deep"))
        assertEquals("resta dov'era", "side", block("sublink").pageId)
        assertTrue("altrove sì", repo.moveBlockToPage("sublink", PageEntity.ROOT_PAGE_ID))
    }

    /**
     * Le foto di Annulla delle due pagine non sanno del blocco passato da una all'altra: rimesse, lo
     * cancellerebbero. La pagina aperta le scorda.
     */
    @Test
    fun thePageForgetsItsUndoWhenABlockLeavesIt() {
        val factory = ViewModelFactory(context)
        val viewModel = onWindowThread { factory.create(PageEditorViewModel::class, CreationExtras.Empty).also { it.load("side") } }
        Thread.sleep(500)
        onWindowThread { viewModel.changeToBullet("rest") }
        Thread.sleep(500)
        assertTrue("c'è un Annulla", viewModel.canUndo.value)
        runBlocking { repo.moveBlockToPage("box", PageEntity.ROOT_PAGE_ID) }
        Thread.sleep(500)
        assertFalse("scordato", viewModel.canUndo.value)
        onWindowThread { viewModel.undo() }
        Thread.sleep(500)
        assertEquals("il blocco resta dov'è", PageEntity.ROOT_PAGE_ID, block("box").pageId)
    }

    private companion object {
        const val PEEK_LINK_Y = 189f
    }
}
