package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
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
import com.gabriele.notionlocal.data.entity.RichTextSpan
import com.gabriele.notionlocal.data.entity.plainText
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.navigation.AppShortcuts
import com.gabriele.notionlocal.ui.screen.FindMatch
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.findMatches
import com.gabriele.notionlocal.ui.screen.nextAfterReplace
import com.gabriele.notionlocal.ui.screen.readingOrder
import com.gabriele.notionlocal.ui.screen.replaceRanges
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **"Find in page" e "Replace"** (01/12/2026, chiesto dall'utente fra le funzioni che mancavano): le parole trovate
 * nell'ordine in cui si leggono, avanti e indietro, "Replace all" che tiene la formattazione, e Annulla.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopFindInPageTest {
    private val dir: File = Files.createTempDirectory("pageflow-find").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        db = AppDatabase.getInstance(context)
        val repo = PageRepository(db)
        repo.createPage(PageEntity(id = "p", title = "Pagina"))
        val lines = listOf(
            """[{"text":"Il gatto dorme"}]""",
            """[{"text":"Un altro "},{"text":"Gatto","bold":true},{"text":" nero"}]""",
            """[{"text":"Niente qui"}]"""
        )
        lines.forEachIndexed { i, json -> repo.saveBlock(BlockEntity(id = "r$i", pageId = "p", type = BlockType.PARAGRAPH, textJson = json, orderIndex = i)) }
        // Un toggle con dentro una riga: si legge dopo il toggle, prima della riga che lo segue.
        repo.saveBlock(BlockEntity(id = "t", pageId = "p", type = BlockType.TOGGLE, textJson = """[{"text":"Toggle"}]""", orderIndex = 3))
        repo.saveBlock(BlockEntity(id = "tc", pageId = "p", parentBlockId = "t", type = BlockType.PARAGRAPH, textJson = """[{"text":"un gatto piccolo"}]""", orderIndex = 0))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private val json = Json { ignoreUnknownKeys = true }
    private fun spans(id: String) = runBlocking { json.decodeFromString<List<RichTextSpan>>(db.blockDao().getBlocksForPageOnce("p").single { it.id == id }.textJson) }

    @Test
    fun matchesInReadingOrderAndReplaceKeepsTheFormatting() = runBlocking {
        val blocks = db.blockDao().getBlocksForPageOnce("p")
        val textOf = { b: BlockEntity -> json.decodeFromString<List<RichTextSpan>>(b.textJson).plainText() }
        val found = findMatches(blocks, "GATTO", textOf)
        assertEquals(listOf(FindMatch("r0", 3, 8), FindMatch("r1", 9, 14), FindMatch("tc", 3, 8)), found)
        assertEquals(listOf("r0", "r1", "r2", "t", "tc"), readingOrder(blocks))
        // "Gatto" in grassetto resta in grassetto, cambiato in "Cane".
        val replaced = replaceRanges(spans("r1"), listOf(9 until 14), "Cane")
        assertEquals("Un altro Cane nero", replaced.plainText())
        assertTrue(replaced.single { it.text == "Cane" }.bold)
        // Sostituita la prima con un testo che contiene ancora "gatto": si va alla prossima, non di nuovo a lei.
        // "Il gatto dorme" → "Il gattone dorme": "gatto" c'è ancora lì, ma la prossima è quella della riga dopo.
        val after = listOf(FindMatch("r0", 3, 8), FindMatch("r1", 9, 14), FindMatch("tc", 3, 8))
        assertEquals(1, nextAfterReplace(after, FindMatch("r0", 3, 8), "gattone".length, readingOrder(blocks)))
    }

    @Test
    fun ctrlFFindsAndReplaceAllCanBeUndone() {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 800, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                            )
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
        fun labels(): List<String> = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")
            }
        }
        fun type(text: String) {
            for (ch in text) {
                onWindowThread {
                    val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, ch)
                    scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = ch.code, nativeEvent = awt))
                }
                frames(1)
            }
        }
        fun key(k: Key, shift: Boolean = false, ctrl: Boolean = false) {
            onWindowThread {
                val down = KeyEvent(k, KeyEventType.KeyDown, isShiftPressed = shift, isCtrlPressed = ctrl)
                // Come la finestra del PC: prima le sue scorciatoie (vedi `Main.kt`), poi il campo col cursore.
                if (!AppShortcuts.windowKey(down)) scene.sendKeyEvent(down)
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isShiftPressed = shift, isCtrlPressed = ctrl))
            }
            frames(5)
        }
        fun texts() = runBlocking {
            db.blockDao().getBlocksForPageOnce("p").associate { it.id to json.decodeFromString<List<RichTextSpan>>(it.textJson).plainText() }
        }
        fun waitFor(what: String, check: () -> Boolean) {
            val end = System.currentTimeMillis() + 8_000
            while (System.currentTimeMillis() < end && !check()) frames(2)
            assertTrue(what, check())
        }
        try {
            frames(40)
            key(Key.F, ctrl = true)
            type("gatto")
            waitFor("1/3: ${labels()}") { "1/3" in labels() }
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "find_in_page.png").writeBytes(
                org.jetbrains.skia.Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            key(Key.Enter)
            waitFor("2/3: ${labels()}") { "2/3" in labels() }
            key(Key.Enter, shift = true)
            waitFor("di nuovo 1/3: ${labels()}") { "1/3" in labels() }

            // Ctrl+H apre "Replace": "Cane" dappertutto, e "Gatto" in grassetto resta in grassetto.
            key(Key.H, ctrl = true)
            val replaceAll = onWindowThread {
                scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .first { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } == "Replace all" }.boundsInRoot
            }
            // Il campo di "Replace with" è a sinistra del pulsante "Replace", sulla stessa riga.
            val field = Offset(replaceAll.left - 300f, replaceAll.center.y)
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, field, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, field, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, field, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(5)
            type("cane")
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, replaceAll.center, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, replaceAll.center, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, replaceAll.center, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            waitFor("sostituite: ${texts()}") { texts()["r1"] == "Un altro cane nero" }
            assertEquals("Il cane dorme", texts()["r0"])
            assertEquals("un cane piccolo", texts()["tc"])
            assertTrue("il grassetto resta: ${spans("r1")}", spans("r1").single { it.text == "cane" }.bold)
            waitFor("niente più gatti: ${labels()}") { "No results" in labels() }

            // Annulla: tutto com'era, in un passo solo.
            onWindowThread { viewModel.undo() }
            waitFor("annullate: ${texts()}") { texts()["r1"] == "Un altro Gatto nero" }
            assertEquals("Il gatto dorme", texts()["r0"])
            assertEquals("un gatto piccolo", texts()["tc"])
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
