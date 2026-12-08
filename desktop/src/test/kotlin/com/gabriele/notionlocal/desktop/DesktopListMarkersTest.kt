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
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.FULL_LINE_OFF
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.heldListType
import com.gabriele.notionlocal.data.entity.listMarker
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.runPrefixes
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

/**
 * **Gli elenchi** (25/11/2026, trovati e chiesti dall'utente): Invio all'inizio di una riga sotto un
 * "6." non fa un "7." sopra di lei; "7." scritto davanti a del testo fa la voce e il testo resta; il segno
 * scelto col tasto destro vale per tutto l'elenco a quel rientro, anche dentro un toggle.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopListMarkersTest {
    private val dir: File = Files.createTempDirectory("pageflow-markers").toFile()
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
        repo.createPage(PageEntity(id = "m", title = "M"))
        listOf(
            BlockEntity(id = "n1", pageId = "m", type = BlockType.NUMBERED_LIST_ITEM, textJson = """[{"text":"Uno"}]"""),
            BlockEntity(id = "n2", pageId = "m", type = BlockType.NUMBERED_LIST_ITEM, textJson = """[{"text":"Due"}]"""),
            BlockEntity(id = "p", pageId = "m", type = BlockType.PARAGRAPH, textJson = """[{"text":"Testo"}]"""),
            BlockEntity(id = "t", pageId = "m", type = BlockType.TOGGLE, textJson = """[{"text":"Toggle"}]""", isExpanded = true)
        ).forEachIndexed { i, block -> repo.saveBlock(block.copy(orderIndex = i)) }
        listOf(
            BlockEntity(id = "b1", pageId = "m", type = BlockType.BULLET_LIST_ITEM, textJson = """[{"text":"Primo"}]"""),
            BlockEntity(id = "b2", pageId = "m", type = BlockType.BULLET_LIST_ITEM, textJson = """[{"text":"Secondo"}]""")
        ).forEachIndexed { i, block -> repo.saveBlock(block.copy(parentBlockId = "t", orderIndex = i)) }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun blocks(): List<BlockEntity> = runBlocking { db.blockDao().getBlocksForPageOnce("m") }
    private fun top(): List<BlockEntity> = blocks().filter { it.parentBlockId == null }.sortedBy { it.orderIndex }
    private fun text(block: BlockEntity): String = Regex("\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(block.textJson).joinToString("") { it.groupValues[1] }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private class Page(val scene: ImageComposeScene, val viewModel: PageEditorViewModel)

    private fun page(): Page {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "m", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
        return Page(scene, viewModel)
    }

    private var time = 0L
    private fun frames(scene: ImageComposeScene, count: Int) = repeat(count) {
        onWindowThread { scene.render(time) }
        time += 100_000_000L
        Thread.sleep(30)
    }

    private fun key(scene: ImageComposeScene, k: Key) {
        onWindowThread {
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp))
        }
        frames(scene, 6)
    }

    private fun type(scene: ImageComposeScene, char: Char) {
        onWindowThread {
            val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, char)
            scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = awt))
        }
        frames(scene, 6)
    }

    private fun click(scene: ImageComposeScene, at: Offset) {
        onWindowThread {
            scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
            scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
        }
        frames(scene, 5)
    }

    /** Le fasce di righe con del testo chiaro, dall'alto. */
    private fun bands(scene: ImageComposeScene, name: String): List<IntRange> {
        val shot = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
        File("build/desktop-screenshots").mkdirs()
        File("build/desktop-screenshots", "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(shot).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        fun bright(c: Int) = ((c shr 16) and 0xFF) > 150 && ((c shr 8) and 0xFF) > 150 && (c and 0xFF) > 150
        val rows = (60 until shot.height).filter { y -> (40 until 800).any { x -> bright(shot.getColor(x, y)) } }
        val result = ArrayList<IntRange>()
        for (y in rows) {
            val last = result.lastOrNull()
            if (last != null && y <= last.last + 3) result[result.lastIndex] = last.first..y else result += y..y
        }
        return result
    }

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!check() && System.currentTimeMillis() < end) Thread.sleep(30)
        assertTrue(what, check())
    }

    @Test
    fun enterAtTheStartOfALineUnderAListMakesAPlainLine() {
        val page = page()
        try {
            frames(page.scene, 40)
            val rows = bands(page.scene, "markers_start")
            // L'icona, il titolo, 1. Uno, 2. Due, Testo, Toggle, Primo, Secondo.
            assertEquals("righe: $rows", 8, rows.size)
            click(page.scene, Offset(400f, (rows[4].first + rows[4].last) / 2f))
            key(page.scene, Key.MoveHome)
            key(page.scene, Key.Enter)
            frames(page.scene, 10)
            waitFor("una riga in più: ${top().map { it.type to text(it) }}") { top().size == 5 }
            assertEquals(
                listOf(BlockType.NUMBERED_LIST_ITEM to "Uno", BlockType.NUMBERED_LIST_ITEM to "Due", BlockType.PARAGRAPH to "", BlockType.PARAGRAPH to "Testo"),
                top().take(4).map { it.type to text(it) }
            )
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    /**
     * L'istante prima che il database scriva la riga nuova (8/12/2026, video dell'utente: sotto un
     * "60." la riga vuota nata con Invio all'inizio del testo mostrava "61.", e sotto un pallino un pallino).
     */
    @Test
    fun theNewLineAboveATextUnderAListShowsNoMarkerBeforeItIsSaved() {
        runBlocking { PageRepository(db).saveBlock(BlockEntity(id = "d", pageId = "m", type = BlockType.PARAGRAPH, textJson = """[{"text":"Dopo"}]""", parentBlockId = "t", orderIndex = 2)) }
        val page = page()
        try {
            frames(page.scene, 40)
            fun markers(run: List<BlockEntity>, after: List<String>, caretLine: Int): List<String> = onWindowThread {
                page.viewModel.updateRun(run.map { it.id }, after, run.map { text(it) }, caretLine)
                runPrefixes(after, run, emptyMap(), page.viewModel).map { it.marker.trim() }
            }
            // Le stesse righe, il cursore dice dov'era l'Invio: in fondo a "Due" la voce dopo, "3.";
            // all'inizio di "Testo" una riga di testo, senza "3.".
            val run = top().take(3)
            assertEquals(listOf("1.", "2.", "3.", ""), markers(run, listOf("Uno", "Due", "", "Testo"), 2))
            assertEquals(listOf("1.", "2.", "", ""), markers(run, listOf("Uno", "Due", "", "Testo"), 3))
            // Lo stesso sotto un elenco puntato: niente pallino.
            val bullets = blocks().filter { it.parentBlockId == "t" }.sortedBy { it.orderIndex }
            assertEquals(listOf(true, true, false, false), markers(bullets, listOf("Primo", "Secondo", "", "Dopo"), 3).map { it.isNotEmpty() })
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    @Test
    fun aNumberAndADotBeforeTextMakeTheItem() {
        val page = page()
        try {
            frames(page.scene, 40)
            val rows = bands(page.scene, "markers_shortcut")
            click(page.scene, Offset(400f, (rows[4].first + rows[4].last) / 2f))
            key(page.scene, Key.MoveHome)
            type(page.scene, '7')
            type(page.scene, '.')
            frames(page.scene, 10)
            waitFor("la riga è una voce: ${top().map { it.type to text(it) }}") { top()[2].type == BlockType.NUMBERED_LIST_ITEM }
            assertEquals("Testo", text(top()[2]))
            assertEquals(7, top()[2].numberStartsAt)
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    /** Sotto "Uno" una riga scritta con Maiusc+Invio ("h"): Uno, h, Due, Testo, Toggle. */
    private fun withHeldLine() = runBlocking {
        val repo = PageRepository(db)
        val held = BlockEntity(id = "h", pageId = "m", type = BlockType.PARAGRAPH, textJson = """[{"text":"a capo"}]""", attrsJson = """{"listIndent":"NUMBERED_LIST_ITEM"}""")
        listOf("n1", "h", "n2", "p", "t").forEachIndexed { i, id ->
            repo.saveBlock((if (id == "h") held else blocks().single { it.id == id }).copy(orderIndex = i))
        }
    }

    private fun order() = top().map { it.id }

    // 08/12/2026, regola dell'utente: le righe di Maiusc+Invio sono della voce, e Tab e le frecce le portano con lei.
    @Test
    fun tabAndArrowsCarryTheShiftEnterLines() {
        withHeldLine()
        val page = page()
        try {
            frames(page.scene, 40)
            fun indents() = top().associate { it.id to it.indentLevel }
            onWindowThread { page.viewModel.indentBlock(top()[0]) }
            waitFor("Tab: ${indents()}") { indents()["n1"] == 1 && indents()["h"] == 1 }
            assertEquals(0, indents()["n2"])
            onWindowThread { page.viewModel.outdentBlock(top()[0]) }
            waitFor("Maiusc+Tab: ${indents()}") { indents()["n1"] == 0 && indents()["h"] == 0 }
            // Voce e riga scelte insieme: un passo solo, non due per la riga.
            onWindowThread { page.viewModel.indentBlocks(listOf("n1", "h"), inward = true) }
            waitFor("Tab su tutte e due: ${indents()}") { indents()["n1"] == 1 && indents()["h"] == 1 }
            frames(page.scene, 10)
            assertEquals(1, indents()["h"])
            onWindowThread { page.viewModel.indentBlocks(listOf("n1", "h"), inward = false) }
            waitFor("indietro: ${indents()}") { indents()["n1"] == 0 && indents()["h"] == 0 }
            // Maiusc+Tab all'inizio della riga a capo riporta indietro la sua voce, con lei.
            onWindowThread { page.viewModel.indentBlock(top()[0]) }
            waitFor("ancora Tab: ${indents()}") { indents()["n1"] == 1 && indents()["h"] == 1 }
            onWindowThread { page.viewModel.outdentLine(top().single { it.id == "h" }) }
            waitFor("Maiusc+Tab dalla riga: ${indents()}") { indents()["n1"] == 0 && indents()["h"] == 0 }

            onWindowThread { page.viewModel.moveBlockDown(top()[0]) }
            waitFor("giù: ${order()}") { order() == listOf("n2", "n1", "h", "p", "t") }
            onWindowThread { page.viewModel.moveBlockUp(top()[1]) }
            waitFor("su: ${order()}") { order() == listOf("n1", "h", "n2", "p", "t") }
            // Due scavalca la voce intera, non solo la sua riga a capo.
            onWindowThread { page.viewModel.moveBlockUp(top()[2]) }
            waitFor("Due su: ${order()}") { order() == listOf("n2", "n1", "h", "p", "t") }
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    @Test
    fun dragDeleteDuplicateAndColorCarryTheShiftEnterLines() {
        withHeldLine()
        val page = page()
        try {
            frames(page.scene, 40)
            onWindowThread { page.viewModel.moveBlockNextTo(top()[0], "p", after = true) }
            waitFor("trascinata sotto Testo: ${order()}") { order() == listOf("n2", "p", "n1", "h", "t") }
            // Lasciata sulla sua riga a capo resta dov'è.
            onWindowThread { page.viewModel.moveBlockNextTo(top()[2], "h", after = true) }
            frames(page.scene, 10)
            assertEquals(listOf("n2", "p", "n1", "h", "t"), order())

            onWindowThread { page.viewModel.colorBlocks(listOf("n1"), background = false, hex = "#E03E3E") }
            waitFor("colore") { top().filter { it.id in setOf("n1", "h") }.all { "#E03E3E" in it.textJson } }

            onWindowThread { page.viewModel.duplicateBlock("n1", PageImageStore(context)) }
            waitFor("copia: ${top().map { text(it) }}") { top().size == 7 }
            assertEquals(listOf("Due", "Testo", "Uno", "a capo", "Uno", "a capo", "Toggle"), top().map { text(it) })
            assertEquals("la copia della riga tiene il posto", BlockType.NUMBERED_LIST_ITEM, top()[5].heldListType)

            onWindowThread { page.viewModel.deleteBlock(top().single { it.id == "n1" }) }
            waitFor("eliminata: ${order()}") { "n1" !in order() && "h" !in order() }
            assertEquals(listOf("Due", "Testo", "Uno", "a capo", "Toggle"), top().map { text(it) })
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    // 08/12/2026, trovato dall'utente: tre clic su una riga sceglievano righe sopra e sotto, un po' a caso
    // (con "Page line", accanto alle voci rientrate). Ora il blocco solo, con le sue righe di Maiusc+Invio.
    @Test
    fun threeClicksChooseOneBlock() {
        val uno = "Uno lungo ".repeat(18).trim()
        val due = "Due lungo ".repeat(18).trim()
        runBlocking {
            val repo = PageRepository(db)
            repo.setPageFullLine("m", FULL_LINE_OFF)
            fun put(id: String, type: BlockType, text: String, order: Int, attrs: String = "{}") =
                BlockEntity(id = id, pageId = "m", type = type, textJson = """[{"text":"$text"}]""", attrsJson = attrs, orderIndex = order)
            listOf(
                put("n1", BlockType.BULLET_LIST_ITEM, uno, 0),
                put("n2", BlockType.BULLET_LIST_ITEM, due, 1),
                put("h", BlockType.PARAGRAPH, "a capo", 2, """{"listIndent":"BULLET_LIST_ITEM"}"""),
                put("p", BlockType.PARAGRAPH, "Primo secondo terzo quarto", 3),
                put("q", BlockType.PARAGRAPH, "Dopo il testo", 4)
            ).forEach { repo.saveBlock(it) }
            repo.saveBlock(blocks().single { it.id == "t" }.copy(orderIndex = 5))
        }
        val page = page()
        try {
            frames(page.scene, 40)
            val rows = bands(page.scene, "three_clicks")
            // L'icona, il titolo, Uno (due righe), Due (due righe), a capo, Primo secondo…, Dopo il testo.
            var t = 1_000L
            val seen = (2..8).map { row ->
                val at = Offset(90f, (rows[row].first + rows[row].last) / 2f)
                onWindowThread {
                    t += 2_000
                    page.scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse, timeMillis = t)
                    repeat(3) {
                        t += 80
                        page.scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, timeMillis = t, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                        t += 40
                        page.scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, timeMillis = t, buttons = PointerButtons(), button = PointerButton.Primary)
                    }
                }
                frames(page.scene, 10)
                bands(page.scene, "three_clicks_$row")
                onWindowThread { page.viewModel.selectedRichText()?.joinToString("") { it.text } }
            }
            val dueAndLine = "$due\na capo"
            assertEquals("righe: $rows", listOf(uno, uno, dueAndLine, dueAndLine, dueAndLine, "Primo secondo terzo quarto", "Dopo il testo"), seen)
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    // 08/12/2026, trovato dall'utente: scrivendo in un elenco lungo e salendo con la rotella, la pagina tornava giù da sola.
    @Test
    fun pageStaysWhereTheWheelLeftIt() {
        runBlocking {
            val repo = PageRepository(db)
            (0 until 140).forEach { i ->
                repo.saveBlock(BlockEntity(id = "v$i", pageId = "m", type = BlockType.BULLET_LIST_ITEM, textJson = """[{"text":"Voce $i ${"lunga ".repeat((i % 9) * 2)}"}]""", orderIndex = 3 + i))
            }
            repo.saveBlock(blocks().single { it.id == "t" }.copy(orderIndex = 200))
        }
        val page = page()
        fun wheel(notches: Int) = repeat(kotlin.math.abs(notches)) {
            onWindowThread { page.scene.sendPointerEvent(PointerEventType.Scroll, Offset(400f, 300f), scrollDelta = Offset(0f, if (notches > 0) 1f else -1f), type = PointerType.Mouse) }
            frames(page.scene, 2)
        }
        fun picture(name: String): List<Int> {
            val shot = onWindowThread { Bitmap.makeFromImage(page.scene.render(time)) }
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(shot).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            return (60 until 650).flatMap { y -> (400 until 800 step 3).map { x -> shot.getColor(x, y) } }
        }
        try {
            frames(page.scene, 40)
            wheel(25)
            frames(page.scene, 100)
            // Si scrive in una voce in basso, poi si sale.
            click(page.scene, Offset(200f, 600f))
            type(page.scene, 'x')
            frames(page.scene, 10)
            picture("wheel_typed")
            wheel(-6)
            frames(page.scene, 4)
            val after = picture("wheel_up")
            frames(page.scene, 150)
            assertTrue("la pagina è tornata giù da sola (vedi wheel_up e wheel_later)", after == picture("wheel_later"))
            // Una voce che si vede diventa numerata (dal suo menu, il cursore resta giù): la pagina resta lì.
            onWindowThread { page.viewModel.updateBlockType(blocks().single { it.id == "v40" }, BlockType.NUMBERED_LIST_ITEM) }
            waitFor("numerata") { blocks().single { it.id == "v40" }.type == BlockType.NUMBERED_LIST_ITEM }
            frames(page.scene, 60)
            assertTrue("la pagina è tornata giù dopo Turn into (vedi wheel_up e wheel_turned)", after == picture("wheel_turned"))
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    // 08/12/2026, chiesto dall'utente: anche Turn into porta le righe a capo con la voce.
    @Test
    fun turnIntoCarriesTheShiftEnterLines() {
        withHeldLine()
        val page = page()
        try {
            frames(page.scene, 40)
            fun n1() = top().single { it.id == "n1" }
            // Un altro elenco: la riga resta sua, e tiene il posto del pallino.
            onWindowThread { page.viewModel.updateBlockType(n1(), BlockType.BULLET_LIST_ITEM) }
            waitFor("pallino: ${top().map { it.id to it.heldListType }}") {
                n1().type == BlockType.BULLET_LIST_ITEM && top().single { it.id == "h" }.heldListType == BlockType.BULLET_LIST_ITEM
            }
            // Una citazione: un blocco solo, con le due righe.
            onWindowThread { page.viewModel.updateBlockType(n1(), BlockType.QUOTE) }
            waitFor("citazione: ${order()}") { "h" !in order() && n1().type == BlockType.QUOTE }
            assertEquals("Uno\na capo", page.viewModel.plainTextOf(n1()))
            assertEquals(listOf("n1", "n2", "p", "t"), order())
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    @Test
    fun turnIntoManyCarriesTheShiftEnterLines() {
        withHeldLine()
        val page = page()
        try {
            frames(page.scene, 40)
            // Scelte le due voci (la riga a capo no): la riga cambia con la sua, e non tiene più il posto.
            onWindowThread { page.viewModel.updateBlockTypes(top().filter { it.id in setOf("n1", "n2") }, BlockType.CHECKBOX) }
            waitFor("caselle: ${top().map { it.id to it.type }}") { top().take(3).all { it.type == BlockType.CHECKBOX } }
            assertEquals(null, top().single { it.id == "h" }.heldListType)
            assertEquals(listOf("n1", "h", "n2", "p", "t"), order())
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    @Test
    fun copyAndCutOfChosenBlocksTakeTheShiftEnterLines() {
        withHeldLine()
        val page = page()
        try {
            frames(page.scene, 40)
            val copied = runBlocking(Dispatchers.Main) { page.viewModel.pageCopyLines(setOf("n1")) }
            assertEquals(listOf("Uno", "a capo"), copied.map { line -> line.spans.joinToString("") { it.text } })
            onWindowThread { page.viewModel.deletePageContent(setOf("n1")) }
            waitFor("tagliata: ${order()}") { order() == listOf("n2", "p", "t") }
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    // 08/12/2026, trovato dall'utente: con righe di Maiusc+Invio sotto "1." il segno scelto restava solo al primo numero.
    @Test
    fun linesFromShiftEnterDoNotStopTheChosenSymbol() {
        withHeldLine()
        val page = page()
        try {
            frames(page.scene, 40)
            onWindowThread { page.viewModel.setListMarker("n1", 2) }
            waitFor("dalla prima voce: ${blocks().map { it.id to it.listMarker }}") {
                blocks().filter { it.id in setOf("n1", "h", "n2") }.all { it.listMarker == 2 }
            }
            onWindowThread { page.viewModel.setListMarker("n2", 3) }
            waitFor("dalla seconda voce: ${blocks().map { it.id to it.listMarker }}") {
                blocks().filter { it.id in setOf("n1", "h", "n2") }.all { it.listMarker == 3 }
            }
            assertEquals("il paragrafo resta com'è", null, blocks().single { it.id == "p" }.listMarker)
        } finally {
            onWindowThread { page.scene.close() }
        }
    }

    @Test
    fun theChosenSymbolGoesToTheWholeList() {
        val page = page()
        try {
            frames(page.scene, 40)
            onWindowThread { page.viewModel.setListMarker("n1", 2) }
            onWindowThread { page.viewModel.setListMarker("b2", 3) }
            waitFor("il segno scelto su tutto l'elenco") {
                val byId = blocks().associateBy { it.id }
                byId["n1"]?.listMarker == 2 && byId["n2"]?.listMarker == 2 && byId["b1"]?.listMarker == 3 && byId["b2"]?.listMarker == 3
            }
            assertEquals("il paragrafo resta com'è", null, blocks().single { it.id == "p" }.listMarker)
            frames(page.scene, 10)
            bands(page.scene, "markers_chosen")
            // Dentro il toggle i pallini sono testi a sé: si leggono.
            val shown = onWindowThread {
                page.scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .mapNotNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }
            }
            assertEquals("i quadratini vuoti nel toggle: $shown", 2, shown.count { it == "▫" })
            // Invio in fondo a "Due": la voce nuova ha lo stesso segno.
            val rows = bands(page.scene, "markers_chosen_rows")
            click(page.scene, Offset(400f, (rows[3].first + rows[3].last) / 2f))
            key(page.scene, Key.MoveEnd)
            key(page.scene, Key.Enter)
            frames(page.scene, 10)
            waitFor("la voce nuova: ${top().map { it.type to it.listMarker }}") { top().size == 5 && top()[2].type == BlockType.NUMBERED_LIST_ITEM }
            assertEquals(2, top()[2].listMarker)

            // Il tasto destro sul numero della prima voce apre il menu coi segni.
            val marker = Offset(58f, (rows[2].first + rows[2].last) / 2f)
            onWindowThread {
                page.scene.sendPointerEvent(PointerEventType.Move, marker, type = PointerType.Mouse)
                page.scene.sendPointerEvent(PointerEventType.Press, marker, type = PointerType.Mouse, buttons = PointerButtons(isSecondaryPressed = true), button = PointerButton.Secondary)
                page.scene.sendPointerEvent(PointerEventType.Release, marker, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Secondary)
            }
            frames(page.scene, 15)
            bands(page.scene, "markers_menu")
            val menu = onWindowThread {
                page.scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .mapNotNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }
            }
            assertTrue("il menu coi segni: $menu", "Automatic" in menu && "i)" in menu && "First." in menu)
        } finally {
            onWindowThread { page.scene.close() }
        }
    }
}
