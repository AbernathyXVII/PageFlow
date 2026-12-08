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
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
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
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

/**
 * **Tab e Maiusc+Tab sul PC** (17/11/2026, chiesto dall'utente: "fanno solo
 * uno spazietto piccolo"): in una riga normale Tab mette un Tab vero, largo
 * fino al prossimo punto di tabulazione (dopo "A" e dopo "AB" le lettere si
 * allineano), e Maiusc+Tab toglie quello subito prima del cursore; in una voce
 * di un elenco, col cursore all'inizio, spostano il blocco a destra e a
 * sinistra; a metà della voce Tab è un Tab nel testo.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopTabKeyTest {
    private val dir: File = Files.createTempDirectory("pageflow-tab").toFile()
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
        repo.createPage(PageEntity(id = "tab", title = "T"))
        val blocks = listOf(
            BlockEntity(id = "p1", pageId = "tab", type = BlockType.PARAGRAPH, textJson = """[{"text":"A"}]"""),
            BlockEntity(id = "p2", pageId = "tab", type = BlockType.PARAGRAPH, textJson = """[{"text":"AB"}]"""),
            BlockEntity(id = "b1", pageId = "tab", type = BlockType.BULLET_LIST_ITEM, textJson = """[{"text":"Primo"}]"""),
            BlockEntity(id = "b2", pageId = "tab", type = BlockType.BULLET_LIST_ITEM, textJson = """[{"text":"Secondo"}]""")
        )
        blocks.forEachIndexed { i, block -> repo.saveBlock(block.copy(orderIndex = i)) }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun block(id: String): BlockEntity = runBlocking { db.blockDao().getBlocksForPageOnce("tab").single { it.id == id } }

    private fun text(id: String): String =
        Regex("\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(block(id).textJson).joinToString("") { it.groupValues[1] }.replace("\\t", "\t")

    private fun typed(scene: ImageComposeScene, char: Char) {
        val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, char)
        scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = awt))
    }

    @Test
    fun tabInTheTextAndInTheLists() {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "tab", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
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
        fun shot(name: String): Bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }.also {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(it).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        fun key(k: Key, shift: Boolean = false) {
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isShiftPressed = shift))
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isShiftPressed = shift))
            }
            frames(6)
        }
        fun type(c: Char) {
            onWindowThread { typed(scene, c) }
            frames(6)
        }
        fun click(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(5)
        }
        fun bright(c: Int) = ((c shr 16) and 0xFF) > 150 && ((c shr 8) and 0xFF) > 150 && (c and 0xFF) > 150
        /** Le fasce di righe con del testo, dall'alto. */
        fun bands(bitmap: Bitmap): List<IntRange> {
            val rows = (60 until bitmap.height).filter { y -> (40 until 800).any { x -> bright(bitmap.getColor(x, y)) } }
            val result = ArrayList<IntRange>()
            for (y in rows) {
                val last = result.lastOrNull()
                if (last != null && y <= last.last + 3) result[result.lastIndex] = last.first..y else result += y..y
            }
            return result
        }
        try {
            frames(40)
            val start = bands(shot("tab_start"))
            // L'icona della pagina, il titolo, "A", "AB", "Primo", "Secondo".
            assertEquals("righe: $start", 6, start.size)
            fun center(band: IntRange) = (band.first + band.last) / 2f

            // "A": Tab e una X; "AB": Tab e una Y.
            click(Offset(400f, center(start[2])))
            key(Key.MoveEnd)
            key(Key.Tab)
            type('X')
            click(Offset(400f, center(start[3])))
            key(Key.MoveEnd)
            key(Key.Tab)
            type('Y')
            frames(10)
            assertEquals("A\tX", text("p1"))
            assertEquals("AB\tY", text("p2"))
            // X e Y cominciano allo stesso punto di tabulazione, ben oltre lo spazio di prima.
            val tabbed = shot("tab_aligned")
            val lines = bands(tabbed)
            fun afterGap(band: IntRange): Pair<Int, Int> {
                val columns = (40 until 800).filter { x -> band.any { y -> bright(tabbed.getColor(x, y)) } }
                var best = 0 to 0
                for (k in 1 until columns.size) if (columns[k] - columns[k - 1] > best.second) best = columns[k] to columns[k] - columns[k - 1]
                return best
            }
            val (xAt, xGap) = afterGap(lines[2])
            val (yAt, yGap) = afterGap(lines[3])
            assertTrue("X dopo un Tab largo ($xGap) e Y allineata ($xAt, $yAt)", xGap > 20 && yGap > 10 && abs(xAt - yAt) <= 2)

            // Maiusc+Tab col cursore subito dopo il Tab: lo toglie.
            key(Key.DirectionLeft)
            key(Key.Tab, shift = true)
            frames(10)
            assertEquals("ABY", text("p2"))
            // Dopo una lettera non toglie niente.
            key(Key.Tab, shift = true)
            frames(5)
            assertEquals("ABY", text("p2"))

            // All'inizio di "Secondo": Tab sposta la voce a destra, Maiusc+Tab la riporta.
            click(Offset(400f, center(lines[5])))
            key(Key.MoveHome)
            key(Key.Tab)
            frames(10)
            assertEquals("voce spostata a destra", 1, block("b2").indentLevel)
            assertEquals("Secondo", text("b2"))
            key(Key.Tab, shift = true)
            frames(10)
            assertEquals("voce riportata a sinistra", 0, block("b2").indentLevel)
            // A metà della voce: un Tab nel testo, la voce resta dov'è.
            key(Key.DirectionRight)
            key(Key.DirectionRight)
            key(Key.Tab)
            frames(10)
            assertEquals("Se\tcondo", text("b2"))
            assertEquals(0, block("b2").indentLevel)
            shot("tab_list")
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /**
     * **Tab su più blocchi** (26/11/2026, chiesto dall'utente: "Vorrei essere in grado di indentare più blocchi se
     * ne seleziono più di uno"): col testo selezionato su più righe Tab le sposta tutte a destra e Maiusc+Tab le
     * riporta; lo stesso coi blocchi scelti con Ctrl+clic, che restano scelti.
     */
    @Test
    fun tabMovesAllTheChosenLines() {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "tab", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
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
        fun picture(): Bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
        fun key(k: Key, shift: Boolean = false) {
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isShiftPressed = shift))
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isShiftPressed = shift))
            }
            frames(6)
        }
        fun click(at: Offset, ctrl: Boolean = false) {
            val modifiers = PointerKeyboardModifiers(isCtrlPressed = ctrl)
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse, keyboardModifiers = modifiers)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), keyboardModifiers = modifiers, button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), keyboardModifiers = modifiers, button = PointerButton.Primary)
            }
            frames(5)
        }
        fun bright(c: Int) = ((c shr 16) and 0xFF) > 150 && ((c shr 8) and 0xFF) > 150 && (c and 0xFF) > 150
        fun bands(bitmap: Bitmap): List<IntRange> {
            val rows = (60 until bitmap.height).filter { y -> (40 until 800).any { x -> bright(bitmap.getColor(x, y)) } }
            val result = ArrayList<IntRange>()
            for (y in rows) {
                val last = result.lastOrNull()
                if (last != null && y <= last.last + 3) result[result.lastIndex] = last.first..y else result += y..y
            }
            return result
        }
        fun levels() = listOf("p1", "p2", "b1", "b2").map { block(it).indentLevel }
        fun waitLevels(what: String, wanted: List<Int>) {
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && levels() != wanted) Thread.sleep(50)
            frames(6)
            assertEquals(what, wanted, levels())
        }
        try {
            frames(40)
            val lines = bands(picture())
            assertEquals("righe: $lines", 6, lines.size)
            fun center(band: IntRange) = (band.first + band.last) / 2f

            // Il testo selezionato da "A" alla prima lettera di "AB" (le righe di testo stanno in un campo, le voci
            // dell'elenco in un altro): Tab le sposta tutte e due, non le voci; nel testo non va nessun Tab.
            click(Offset(400f, center(lines[2])))
            key(Key.MoveHome)
            key(Key.MoveEnd, shift = true)
            key(Key.DirectionRight, shift = true)
            key(Key.DirectionRight, shift = true)
            key(Key.Tab)
            waitLevels("Tab sulle due righe selezionate", listOf(1, 1, 0, 0))
            assertEquals("il testo resta com'era", listOf("A", "AB", "Primo", "Secondo"), listOf("p1", "p2", "b1", "b2").map(::text))
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "tab_many.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(picture()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            key(Key.Tab, shift = true)
            waitLevels("Maiusc+Tab le riporta", listOf(0, 0, 0, 0))

            // Maiusc+giù fino ai blocchi interi, da "A" a "Primo" (testo ed elenco insieme): Tab li sposta tutti e tre.
            val again = bands(picture())
            click(Offset(400f, center(again[2])))
            key(Key.MoveHome)
            key(Key.DirectionDown, shift = true)
            key(Key.DirectionDown, shift = true)
            key(Key.DirectionDown, shift = true)
            key(Key.Tab)
            waitLevels("Tab sui tre blocchi scelti", listOf(1, 1, 1, 0))
            key(Key.Tab, shift = true)
            waitLevels("Maiusc+Tab li riporta", listOf(0, 0, 0, 0))
            key(Key.Escape)

            // I blocchi scelti con Ctrl+clic ("AB" e "Secondo"): Tab due volte, poi Maiusc+Tab.
            val now = bands(picture())
            click(Offset(100f, center(now[3])), ctrl = true)
            click(Offset(100f, center(now[5])), ctrl = true)
            key(Key.Tab)
            waitLevels("Tab sui blocchi scelti", listOf(0, 1, 0, 1))
            key(Key.Tab)
            waitLevels("restano scelti: un altro Tab", listOf(0, 2, 0, 2))
            key(Key.Tab, shift = true)
            waitLevels("Maiusc+Tab", listOf(0, 1, 0, 1))
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /**
     * **Il testo che era un elenco torna a sinistra** (08/12/2026, trovato dall'utente: voci rientrate fatte testo
     * "rimangono appese lì con uno spazietto"): Maiusc+Tab all'inizio della riga la riporta indietro, come una voce;
     * più avanti nella riga non la sposta.
     */
    @Test
    fun shiftTabBringsBackTextThatWasAList() {
        runBlocking {
            val repo = PageRepository(db)
            listOf("b1", "b2").forEach { repo.saveBlock(block(it).copy(indentLevel = 1)) }
        }
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "tab", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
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
        fun key(k: Key, shift: Boolean = false) {
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isShiftPressed = shift))
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isShiftPressed = shift))
            }
            frames(6)
        }
        fun click(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(5)
        }
        fun bright(c: Int) = ((c shr 16) and 0xFF) > 150 && ((c shr 8) and 0xFF) > 150 && (c and 0xFF) > 150
        fun bands(): List<IntRange> {
            val bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
            val rows = (60 until bitmap.height).filter { y -> (40 until 800).any { x -> bright(bitmap.getColor(x, y)) } }
            val result = ArrayList<IntRange>()
            for (y in rows) {
                val last = result.lastOrNull()
                if (last != null && y <= last.last + 3) result[result.lastIndex] = last.first..y else result += y..y
            }
            return result
        }
        fun levels() = listOf("b1", "b2").map { block(it).indentLevel }
        fun waitFor(what: String, check: () -> Boolean) {
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && !check()) Thread.sleep(50)
            frames(6)
            assertTrue(what, check())
        }
        try {
            frames(40)
            onWindowThread { viewModel.updateBlockTypes(listOf(block("b1"), block("b2")), BlockType.PARAGRAPH) }
            waitFor("fatte testo") { listOf("b1", "b2").all { block(it).type == BlockType.PARAGRAPH } }
            assertEquals("restano rientrate", listOf(1, 1), levels())
            val lines = bands()
            // L'icona della pagina, il titolo, "A", "AB", "Primo", "Secondo".
            assertEquals("righe: $lines", 6, lines.size)
            fun center(band: IntRange) = (band.first + band.last) / 2f

            // In fondo a "Secondo" Maiusc+Tab non la sposta.
            click(Offset(400f, center(lines[5])))
            key(Key.MoveEnd)
            key(Key.Tab, shift = true)
            frames(10)
            assertEquals(listOf(1, 1), levels())
            // All'inizio sì, solo lei, e il testo resta.
            key(Key.MoveHome)
            key(Key.Tab, shift = true)
            waitFor("Secondo a sinistra: ${levels()}") { levels() == listOf(1, 0) }
            assertEquals("Secondo", text("b2"))
            click(Offset(400f, center(bands()[4])))
            key(Key.MoveHome)
            key(Key.Tab, shift = true)
            waitFor("Primo a sinistra: ${levels()}") { levels() == listOf(0, 0) }
            assertEquals("Primo", text("b1"))
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
