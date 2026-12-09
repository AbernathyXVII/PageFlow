package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.BlockActionsHost
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.tableCellStep
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
import com.gabriele.notionlocal.data.entity.attrs
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Le tabelle semplici** (24/11/2026, chiesto dall'utente): le celle di una riga sono alte uguali anche andando a
 * capo in una; Esc lascia la cella scelta e le frecce si muovono fra le celle come in Excel, Invio torna a
 * scriverci; sul PC il bordo fra due colonne si trascina col mouse.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopSimpleTableTest {
    private val dir: File = Files.createTempDirectory("pageflow-table").toFile()
    private val context = DesktopContext(dir)

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private class Page(val scene: ImageComposeScene, val frames: (Int) -> Unit, val cells: () -> List<Pair<String, Rect>>, val viewModel: PageEditorViewModel)

    /** Una pagina con una tabella [rows]×[cols] coi testi [texts] (riga per riga), aperta sul PC. */
    private fun table(rows: Int, cols: Int, texts: List<String>, body: Page.() -> Unit) {
        AppSettings.init(context)
        val db = AppDatabase.getInstance(context)
        runBlocking {
            val repo = PageRepository(db)
            repo.createPage(PageEntity(id = "tab", title = "T"))
            repo.saveBlock(BlockEntity(id = "t", pageId = "tab", type = BlockType.TABLE, tableRows = rows, tableCols = cols, orderIndex = 0))
            texts.forEachIndexed { i, text -> repo.setTableCellText("t", i / cols, i % cols, text) }
        }
        val factory = ViewModelFactory(context)
        val viewModel = onWindowThread { factory.create(PageEditorViewModel::class, CreationExtras.Empty) }
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 600, density = Density(1f)) {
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
        val frames: (Int) -> Unit = { count ->
            repeat(count) {
                onWindowThread { scene.render(time) }
                time += 50_000_000L
                Thread.sleep(20)
            }
        }
        // Le celle, in ordine: i campi di testo sotto il titolo della pagina.
        val cells = {
            onWindowThread {
                scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .mapNotNull { node -> node.config.getOrNull(SemanticsProperties.EditableText)?.text?.let { it to node.boundsInRoot } }
                    .filter { (_, r) -> r.top > 150f && r.height < 200f }
                    .sortedWith(compareBy({ it.second.top.toInt() / 10 }, { it.second.left }))
            }
        }
        try {
            frames(40)
            Page(scene, frames, cells, viewModel).body()
        } finally {
            onWindowThread { scene.close() }
        }
    }

    private fun Page.click(at: Offset) = runBlocking(Dispatchers.Main) {
        scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
        scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
        scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
    }

    private fun Page.key(k: Key) {
        runBlocking(Dispatchers.Main) {
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp))
        }
        frames(4)
    }

    private fun Page.shot(name: String) = runBlocking(Dispatchers.Main) { Bitmap.makeFromImage(scene.render(0)) }.also {
        File("build/desktop-screenshots").mkdirs()
        File("build/desktop-screenshots", "table_$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(it).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun stored(): Map<Pair<Int, Int>, String> = runBlocking {
        PageRepository(AppDatabase.getInstance(context)).getTableCells("t").first().associate { (it.rowIndex to it.colIndex) to it.text }
    }

    @Test
    fun theCellsOfARowAreAsTallAsTheTallest() = table(1, 3, listOf("uno", "due", "a\nb\nc")) {
        shot("rows")
        val heights = cells().map { it.second.height }
        assertEquals("tre celle: ${cells().map { it.first }}", 3, heights.size)
        assertTrue("alte uguali: $heights", heights.max() - heights.min() < 1f)
        assertTrue("alte quanto tre righe: $heights", heights.first() > cells().first().second.width / 20f)
    }

    private fun Page.type(char: Char) {
        runBlocking(Dispatchers.Main) {
            val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, char)
            scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = awt))
        }
        frames(4)
    }

    private fun Page.shiftTab() {
        runBlocking(Dispatchers.Main) {
            scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown, isShiftPressed = true))
            scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyUp, isShiftPressed = true))
        }
        frames(4)
    }

    private fun Page.hasText(label: String): Boolean = runBlocking(Dispatchers.Main) {
        scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
            .any { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } == label }
    }

    /**
     * **Esc, poi le frecce come in Excel** (24/11/2026); dal 09/12/2026 (chiesto dall'utente) con la cella scelta
     * Invio va giù e Tab a destra, Maiusc+Tab a sinistra, all'ultima riga o colonna niente; si torna a scrivere con F2.
     */
    @Test
    fun escapeThenTheArrowsMoveLikeExcel() = table(2, 2, listOf("A1", "B1", "A2", "B2")) {
        click(cells()[0].second.center)
        frames(6)
        assertTrue("niente più barra sotto la tabella", listOf("+ Row", "+ Column", "− Row", "− Column").none { hasText(it) })
        key(Key.Escape)
        key(Key.DirectionRight)
        key(Key.DirectionDown)
        shot("excel_picked")
        key(Key.Enter)
        key(Key.Tab)
        shiftTab()
        key(Key.Tab)
        key(Key.F2)
        type('x')
        frames(10)
        shot("excel_typed")
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end && stored()[1 to 1]?.contains('x') != true) Thread.sleep(50)
        val now = stored()
        assertEquals("la x in fondo alla cella in basso a destra: $now", "B2x", now[1 to 1])
        assertEquals("le altre come prima", listOf("A1", "B1", "A2"), listOf(now[0 to 0], now[0 to 1], now[1 to 0]))
    }

    /**
     * **Scrivendo in una cella, Invio, Tab, Maiusc+Tab e le frecce vanno alle celle accanto** (09/12/2026, chiesto
     * dall'utente): si arriva col cursore in fondo; all'ultima riga niente; le frecce destra e sinistra si muovono
     * fra le lettere finché il cursore non è al bordo del testo.
     */
    @Test
    fun whileWritingTheKeysMoveBetweenCells() = table(3, 3, listOf("A1", "B1", "C1", "A2", "B2", "C2", "A3", "B3", "C3")) {
        click(cells()[0].second.center)
        frames(6)
        key(Key.Tab)
        type('x')
        key(Key.Enter)
        type('y')
        shiftTab()
        type('z')
        key(Key.DirectionDown)
        type('w')
        key(Key.DirectionDown)
        type('v')
        key(Key.DirectionRight)
        type('u')
        key(Key.DirectionLeft)
        type('t')
        frames(10)
        shot("writing_moves")
        val expected = mapOf(0 to 1 to "B1x", 1 to 1 to "B2y", 1 to 0 to "A2z", 2 to 0 to "A3wv", 2 to 1 to "B3tu")
        waitFor("ogni lettera nella sua cella: ${stored()}") { expected.all { (cell, text) -> stored()[cell] == text } }
        assertEquals("le altre come prima", listOf("A1", "C1", "C2", "C3"), listOf(stored()[0 to 0], stored()[0 to 2], stored()[1 to 2], stored()[2 to 2]))
    }

    /** Dove porta ogni tasto scrivendo in una cella: le frecce su e giù solo dalla prima e dall'ultima riga del testo. */
    @Test
    fun whereTheKeysGoWhileWriting() {
        val twoLines = "uno\ndue"
        fun at(caret: Int) = TextFieldValue(twoLines, TextRange(caret))
        assertEquals(1 to 0, tableCellStep(Key.Enter, false, at(2), null))
        assertNull("Maiusc+Invio va a capo", tableCellStep(Key.Enter, true, at(2), null))
        assertEquals(0 to 1, tableCellStep(Key.Tab, false, at(2), null))
        assertEquals(0 to -1, tableCellStep(Key.Tab, true, at(2), null))
        assertEquals("su dalla prima riga", -1 to 0, tableCellStep(Key.DirectionUp, false, at(2), null))
        assertNull("su dalla seconda riga resta nel testo", tableCellStep(Key.DirectionUp, false, at(6), null))
        assertNull("giù dalla prima riga resta nel testo", tableCellStep(Key.DirectionDown, false, at(2), null))
        assertEquals("giù dall'ultima riga", 1 to 0, tableCellStep(Key.DirectionDown, false, at(6), null))
        assertEquals("sinistra dall'inizio", 0 to -1, tableCellStep(Key.DirectionLeft, false, at(0), null))
        assertNull(tableCellStep(Key.DirectionLeft, false, at(2), null))
        assertEquals("destra dalla fine", 0 to 1, tableCellStep(Key.DirectionRight, false, at(twoLines.length), null))
        assertNull("con del testo scelto le frecce restano del testo", tableCellStep(Key.DirectionRight, false, TextFieldValue(twoLines, TextRange(0, twoLines.length)), null))
    }

    /** **"Add row" e "Add column" nei sei puntini della tabella, sopra a tutto** (09/12/2026, chiesto dall'utente). */
    @Test
    fun theSixDotsAddARowAndAColumn() {
        AppSettings.init(context)
        val db = AppDatabase.getInstance(context)
        runBlocking {
            val repo = PageRepository(db)
            repo.createPage(PageEntity(id = "tab", title = "T"))
            repo.saveBlock(BlockEntity(id = "t", pageId = "tab", type = BlockType.TABLE, tableRows = 2, tableCols = 2, orderIndex = 0))
        }
        val factory = ViewModelFactory(context)
        val viewModel = onWindowThread { factory.create(PageEditorViewModel::class, CreationExtras.Empty) }
        viewModel.load("tab")
        var open by mutableStateOf(true)
        val scene = onWindowThread {
            ImageComposeScene(width = 600, height = 900, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context) {
                    NotionLocalTheme {
                        val blocks by viewModel.blocks.collectAsState()
                        if (open && blocks.isNotEmpty()) {
                            BlockActionsHost(
                                blockId = "t", blocks = blocks, viewModel = viewModel, factory = factory,
                                imageStore = PageImageStore(context), onTurnInto = { _, _ -> }, onNavigateToDatabase = {},
                                onDismiss = { open = false }
                            )
                        }
                    }
                }
            }
        }
        var time = 0L
        val page = Page(scene, { n -> repeat(n) { onWindowThread { scene.render(time) }; time += 50_000_000L; Thread.sleep(20) } }, { emptyList() }, viewModel)
        try {
            with(page) {
                frames(30)
                shot("six_dots")
                assertTrue("Add row sopra Add above", menuItem("Add row").top < menuItem("Add above").top)
                assertTrue("Add column sotto Add row", menuItem("Add column").top > menuItem("Add row").top)
                click(menuItem("Add row").center)
                waitFor("una riga in più: ${size()}") { size() == 3 to 2 }
                onWindowThread { open = true }
                frames(20)
                click(menuItem("Add column").center)
                waitFor("una colonna in più: ${size()}") { size() == 3 to 3 }
                assertTrue("il menu si chiude", !open)
            }
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /** Col mouse: dal bordo destro della colonna [column] (della prima riga), di [dx] punti. */
    private fun Page.dragEdge(column: Int, dx: Float) {
        val box = cells()[column].second
        val from = Offset(box.right + 6f, box.center.y)
        val to = Offset(from.x + dx, from.y)
        runBlocking(Dispatchers.Main) {
            scene.sendPointerEvent(PointerEventType.Move, from, type = PointerType.Mouse)
            scene.sendPointerEvent(PointerEventType.Press, from, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
        }
        frames(2)
        for (step in 1..10) {
            runBlocking(Dispatchers.Main) {
                scene.sendPointerEvent(PointerEventType.Move, Offset(from.x + dx * step / 10f, from.y), type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true))
            }
            frames(1)
        }
        runBlocking(Dispatchers.Main) {
            scene.sendPointerEvent(PointerEventType.Release, to, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
        }
        frames(10)
    }

    private fun savedWidths(): String {
        val end = System.currentTimeMillis() + 5_000
        fun attrs() = runBlocking { AppDatabase.getInstance(context).blockDao().getById("t") }!!.attrsJson
        while (System.currentTimeMillis() < end && "tableColWidthsDp" !in attrs()) Thread.sleep(50)
        return attrs()
    }

    private fun Page.ctrl(k: Key) {
        runBlocking(Dispatchers.Main) {
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isCtrlPressed = true))
            scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isCtrlPressed = true))
        }
        frames(6)
    }

    private fun cellStyles(): Map<String, String>? = runBlocking {
        AppDatabase.getInstance(context).blockDao().getById("t")!!.attrs.tableCellStyles
    }

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end && !check()) Thread.sleep(50)
        assertTrue(what, check())
    }

    /**
     * **Ctrl+B, Ctrl+I e Ctrl+U sulle celle scelte** (26/11/2026, chiesto dall'utente): sulla cella intera, e di
     * nuovo Ctrl+B lo toglie, come in Word.
     */
    @Test
    fun ctrlBoldItalicUnderlineOnThePickedCells() = table(2, 2, listOf("A1", "B1", "A2", "B2")) {
        click(cells()[0].second.center)
        frames(6)
        key(Key.Escape)
        runBlocking(Dispatchers.Main) {
            scene.sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown, isShiftPressed = true))
            scene.sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyUp, isShiftPressed = true))
        }
        frames(4)
        ctrl(Key.B)
        waitFor("grassetto sulla prima riga: ${cellStyles()}") { cellStyles() == mapOf("0:0" to "B", "0:1" to "B") }
        ctrl(Key.I)
        ctrl(Key.U)
        waitFor("anche corsivo e sottolineato: ${cellStyles()}") { cellStyles() == mapOf("0:0" to "BIU", "0:1" to "BIU") }
        frames(6)
        shot("styled")
        ctrl(Key.B)
        waitFor("di nuovo Ctrl+B toglie il grassetto: ${cellStyles()}") { cellStyles() == mapOf("0:0" to "IU", "0:1" to "IU") }
        assertEquals("il testo non cambia", listOf("A1", "B1", "A2", "B2"), cells().map { it.first })
    }

    private fun Page.rightClick(at: Offset) = runBlocking(Dispatchers.Main) {
        scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
        scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isSecondaryPressed = true), button = PointerButton.Secondary)
        scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Secondary)
    }

    private fun Page.menuItem(label: String): Rect = runBlocking(Dispatchers.Main) {
        scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
            .firstOrNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } == label }?.boundsInRoot
    } ?: throw AssertionError("manca \"$label\" nel menu")

    private fun size(): Pair<Int, Int> = runBlocking { AppDatabase.getInstance(context).blockDao().getById("t")!!.let { it.tableRows to it.tableCols } }

    /**
     * **"Delete row" e "Delete column" col clic destro su una cella** (26/11/2026, chiesto dall'utente, che volendo
     * togliere una colonna aveva cancellato la tabella intera): le celle dopo si spostano, e Ctrl+Z rimette anche il
     * loro testo; Ctrl+Y le toglie di nuovo.
     */
    @Test
    fun rightClickDeletesARowAndAColumnAndUndoBringsThemBack() = table(3, 3, listOf("A1", "B1", "C1", "A2", "B2", "C2", "A3", "B3", "C3")) {
        rightClick(cells()[4].second.center)
        frames(8)
        shot("cell_menu")
        click(menuItem("Delete row").center)
        frames(4)
        waitFor("la riga di mezzo se ne va: ${size()} ${stored()}") { size() == 2 to 3 && stored()[1 to 1] == "B3" }
        frames(10)
        assertEquals("sullo schermo le righe salite", listOf("A1", "B1", "C1", "A3", "B3", "C3"), cells().map { it.first })

        rightClick(cells()[1].second.center)
        frames(8)
        click(menuItem("Delete column").center)
        frames(4)
        waitFor("la colonna di mezzo se ne va: ${size()} ${stored()}") { size() == 2 to 2 && stored()[0 to 1] == "C1" }
        frames(10)
        assertEquals("sullo schermo le colonne a sinistra", listOf("A1", "C1", "A3", "C3"), cells().map { it.first })
        assertEquals("nessuna cella di troppo nel database", setOf(0 to 0, 0 to 1, 1 to 0, 1 to 1), stored().keys)
        shot("deleted")

        // Ctrl+Z e Ctrl+Y dalla tastiera (09/12/2026, chiesto dall'utente): il menu lascia il fuoco alla tabella.
        ctrl(Key.Z)
        waitFor("Ctrl+Z rimette la colonna col suo testo: ${size()} ${stored()}") { size() == 2 to 3 && stored()[0 to 1] == "B1" }
        frames(6)
        ctrl(Key.Z)
        waitFor("e la riga: ${size()} ${stored()}") { size() == 3 to 3 && stored()[1 to 1] == "B2" && stored()[2 to 2] == "C3" }
        frames(10)
        assertEquals("sullo schermo com'era", listOf("A1", "B1", "C1", "A2", "B2", "C2", "A3", "B3", "C3"), cells().map { it.first })

        ctrl(Key.Y)
        waitFor("Ctrl+Y la toglie di nuovo: ${size()} ${stored()}") { size() == 2 to 3 && stored()[1 to 1] == "B3" }
    }

    /** Il bordo destro della prima colonna: si allarga solo lei, la seconda resta com'era (la tabella si allunga). */
    @Test
    fun theEdgeOfAColumnIsDraggedWithTheMouse() = table(1, 2, listOf("A1", "B1")) {
        val (first, second) = cells().map { it.second }
        dragEdge(0, 150f)
        shot("edge")
        val firstAfter = cells()[0].second
        assertTrue("la prima colonna si allarga: ${first.width} → ${firstAfter.width}", firstAfter.width > first.width + 100f)
        // La seconda ora esce in parte dalla pagina (la tabella scorre di lato): si guarda quanto è larga davvero.
        val saved = Regex("\"tableColWidthsDp\":\\[([^\\]]*)\\]").find(savedWidths())?.groupValues?.get(1)
            ?.split(",")?.map { it.trim().toFloat() } ?: error("larghezze non salvate: ${savedWidths()}")
        // Le larghezze salvate sono delle celle intere: il campo di testo ha 8 punti di margine per lato.
        assertEquals("la prima salvata più larga di 150", first.width + 16f + 150f, saved[0], 5f)
        assertEquals("la seconda resta larga com'era", second.width + 16f, saved[1], 2f)
        assertEquals("nessuna cella scelta trascinando il bordo", listOf("A1", "B1"), cells().map { it.first })
    }

    /**
     * **Anche l'ultima colonna si stringe** (24/11/2026, chiesto dall'utente: "Perché non posso rimpicciolire anche
     * l'ultima colonna? Vorrei che la tabella sia larga fin quando desidero io, anche se del contenuto va a capo").
     */
    @Test
    fun theLastColumnShrinksToo() = table(1, 2, listOf("A1", "una frase lunga che va a capo")) {
        val (first, second) = cells().map { it.second }
        dragEdge(1, -250f)
        shot("last_edge")
        val (firstAfter, secondAfter) = cells().map { it.second }
        assertTrue("l'ultima colonna si stringe: ${second.width} → ${secondAfter.width}", secondAfter.width < second.width - 200f)
        assertEquals("la prima resta com'era", first.width, firstAfter.width, 2f)
        assertTrue("il testo va a capo: ${second.height} → ${secondAfter.height}", secondAfter.height > second.height + 10f)
        assertTrue("le larghezze restano nel blocco: ${savedWidths()}", "tableColWidthsDp" in savedWidths())
    }
}
