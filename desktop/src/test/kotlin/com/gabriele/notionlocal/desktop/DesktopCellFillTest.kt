package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseCellEntity
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.navigation.LocalShortcuts
import com.gabriele.notionlocal.ui.navigation.Shortcuts
import com.gabriele.notionlocal.ui.screen.CELL_FILL_HANDLE_TAG
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Il pallino per riempire, come in Excel** (24/11/2026, chiesto dall'utente con le foto di Notion): trascinando in
 * giù il pallino in basso a destra di una cella, le celle sotto della stessa colonna prendono il suo valore. **Col
 * mouse sopra, piccolo, anche nei Select** (15/12/2026, chiesto dall'utente): prima veniva con Esc, e solo nelle celle
 * di testo e numeri; Esc ora smette di scrivere e basta. **Ctrl+Z e Ctrl+Y** lo tolgono e lo rimettono, e il pallino
 * si prende anche dalla sua metà dentro la cella, dove c'è la striscia per allungare la riga (15/12/2026, chiesti
 * dall'utente). **Anche le caselle**, spuntate o no come quella da cui si parte.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCellFillTest {
    private val dir: File = Files.createTempDirectory("pageflow-fill").toFile()
    private val context = DesktopContext(dir)

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        val db = AppDatabase.getInstance(context)
        db.pageDao().insert(PageEntity(id = "spesa", title = "Spesa", isDatabase = true, databaseLayout = DatabaseLayout.TABLE))
        db.databaseDao().insertColumn(DatabaseColumnEntity(id = "num", pageId = "spesa", name = "Numero", type = ColumnType.NUMBER, orderIndex = 0))
        listOf("a", "b", "c", "d").forEachIndexed { i, id ->
            db.databaseDao().insertRow(DatabaseRowEntity(id = id, pageId = "spesa", title = "Riga ${id.uppercase()}", orderIndex = i))
        }
        db.databaseDao().insertCell(DatabaseCellEntity(rowId = "a", columnId = "num", value = "7"))
        db.databaseDao().insertColumn(DatabaseColumnEntity(
            id = "tipo", pageId = "spesa", name = "Tipo", type = ColumnType.SELECT, orderIndex = 1,
            optionsJson = """[{"label":"Dolci"}]"""
        ))
        db.databaseDao().insertCell(DatabaseCellEntity(rowId = "a", columnId = "tipo", value = "Dolci"))
        db.databaseDao().insertColumn(DatabaseColumnEntity(id = "fatto", pageId = "spesa", name = "Fatto", type = ColumnType.CHECKBOX, orderIndex = 2))
        db.databaseDao().insertCell(DatabaseCellEntity(rowId = "a", columnId = "fatto", value = "true"))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun theHandleFillsTheCellsBelow() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val window = Shortcuts()
        val scene = onWindowThread {
            ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner,
                    LocalShortcuts provides window
                ) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            DatabaseViewScreen(
                                pageId = "spesa", factory = factory, onBack = {}, onOpenRowPage = {}, onOpenSearch = {},
                                onOpenUpdates = {}, onOpenPage = {}, onOpenDatabase = {}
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
        fun nodes(): List<Triple<String?, String?, Rect>> = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.map { node ->
                Triple(
                    node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                        ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text,
                    node.config.getOrNull(SemanticsProperties.TestTag),
                    node.boundsInRoot
                )
            }
        }
        fun at(text: String) = nodes().firstOrNull { it.first == text }?.third ?: error("manca \"$text\" fra ${nodes().mapNotNull { it.first }}")
        fun handle() = nodes().firstOrNull { it.second == CELL_FILL_HANDLE_TAG }?.third
        fun mouse(type: PointerEventType, point: Offset, pressed: Boolean) = onWindowThread {
            scene.sendPointerEvent(
                type, point, type = PointerType.Mouse,
                buttons = if (pressed) PointerButtons(isPrimaryPressed = true) else PointerButtons(),
                button = if (type == PointerEventType.Move) null else PointerButton.Primary
            )
        }
        fun key(k: Key) {
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp))
            }
            frames(5)
        }
        fun shot(name: String) = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }.also {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(it).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        fun value(row: String, column: String = "num") =
            runBlocking { AppDatabase.getInstance(context).databaseDao().getCell(row, column)?.value }
        fun fields() = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .count { it.config.getOrNull(SemanticsProperties.EditableText) != null }
        }
        /**
         * Il pallino trascinato fino all'altezza di [to]: dalla metà che sporge fuori dalla cella, sull'angolo, o
         * ([inside]) da quella dentro, sopra la striscia che allunga la riga.
         */
        fun pull(grip: Rect, to: String, name: String, inside: Boolean = false) {
            val bottom = at(to).center.y
            val start = if (inside) Offset(grip.center.x - 2f, grip.center.y - 2f) else Offset(grip.center.x + 2f, grip.center.y + 2f)
            mouse(PointerEventType.Move, start, false)
            frames(2)
            assertEquals("il pallino resta col mouse sopra", grip, handle())
            mouse(PointerEventType.Press, start, true)
            frames(2)
            for (step in 1..10) {
                mouse(PointerEventType.Move, Offset(start.x, start.y + (bottom - start.y) * step / 10f), true)
                frames(1)
            }
            shot("fill_${name}_dragging")
            mouse(PointerEventType.Release, Offset(start.x, bottom), false)
            frames(10)
        }
        /**
         * Il mouse sull'angolo in basso a destra della cella di [text], nella prima riga: lo cerca andando a destra
         * lungo il bordo fra la prima riga e la seconda, finché non compare il pallino.
         */
        fun cornerOf(text: String): Rect {
            val y = (at("Riga A").center.y + at("Riga B").center.y) / 2f
            var x = at(text).center.x
            while (x < 990f) {
                mouse(PointerEventType.Move, Offset(x, y), false)
                frames(1)
                handle()?.let { return it }
                x += 3f
            }
            error("sull'angolo della cella di \"$text\" il pallino non c'è")
        }
        fun ctrl(k: Key): Boolean = onWindowThread { window.windowKey(KeyEvent(k, KeyEventType.KeyDown, isCtrlPressed = true)) }.also { frames(10) }
        fun waitValues(what: String, column: String, wanted: List<String?>) {
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && listOf("b", "c", "d").map { value(it, column) } != wanted) Thread.sleep(50)
            assertEquals(what, wanted, listOf("b", "c", "d").map { value(it, column) })
        }
        try {
            frames(40)
            // Col mouse fuori dalle celle, niente pallino; sul nome, che non si riempie, nemmeno.
            mouse(PointerEventType.Move, Offset(990f, 590f), false)
            frames(3)
            assertEquals(null, handle())
            mouse(PointerEventType.Move, at("Riga B").center, false)
            frames(3)
            assertEquals("niente pallino sul nome", null, handle())

            // Col mouse in mezzo alla cella del 7 niente pallino (15/12/2026, chiesto dall'utente): viene solo
            // sull'angolo in basso a destra, piccolo.
            mouse(PointerEventType.Move, at("7").center, false)
            frames(5)
            shot("fill_cell")
            assertEquals("niente pallino in mezzo alla cella", null, handle())
            val grip = cornerOf("7")
            frames(3)
            shot("fill_hover")
            assertEquals("si afferra largo 12 dp", 12f, grip.width, 0.5f)

            // In giù fino all'ultima riga: le tre celle sotto prendono il 7.
            pull(grip, "Riga D", "number")
            shot("fill_done")
            waitValues("le tre righe sotto", "num", listOf("7", "7", "7"))
            assertEquals("la prima resta", "7", value("a"))

            // Ctrl+Z le svuota com'erano, Ctrl+Y le riempie di nuovo; poi non c'è altro da annullare.
            assertTrue(ctrl(Key.Z))
            waitValues("Ctrl+Z", "num", listOf("", "", ""))
            assertEquals("la prima resta", "7", value("a"))
            assertTrue(ctrl(Key.Y))
            waitValues("Ctrl+Y", "num", listOf("7", "7", "7"))
            assertTrue(ctrl(Key.Z))
            waitValues("di nuovo Ctrl+Z", "num", listOf("", "", ""))
            assertFalse("niente altro", ctrl(Key.Z))

            // Anche un Select, fino alla terza riga, preso dalla metà dentro: la riga non si allunga.
            mouse(PointerEventType.Move, at("Dolci").center, false)
            frames(5)
            assertEquals("niente pallino in mezzo al Select", null, handle())
            pull(cornerOf("Dolci"), "Riga C", "select", inside = true)
            waitValues("il Select", "tipo", listOf("Dolci", "Dolci", null))
            assertEquals("nessuna riga allungata", null, runBlocking { AppDatabase.getInstance(context).pageDao().getById("spesa")?.rowHeights })

            // Una casella spuntata spunta quelle sotto; una non spuntata le toglie.
            pull(cornerOf("Fatto"), "Riga D", "checkbox")
            waitValues("caselle spuntate", "fatto", listOf("true", "true", "true"))
            runBlocking { AppDatabase.getInstance(context).databaseDao().insertCell(DatabaseCellEntity(rowId = "a", columnId = "fatto", value = "false")) }
            frames(10)
            pull(cornerOf("Fatto"), "Riga C", "unchecked")
            waitValues("caselle tolte", "fatto", listOf("false", "false", "true"))

            // Esc mentre si scrive in una cella: si smette di scrivere, e basta.
            val before = fields()
            val seven = nodes().filter { it.first == "7" }.maxBy { it.third.top }.third
            mouse(PointerEventType.Move, seven.center, false)
            mouse(PointerEventType.Press, seven.center, true)
            mouse(PointerEventType.Release, seven.center, false)
            frames(10)
            assertEquals("si scrive nella cella", before + 1, fields())
            key(Key.Escape)
            assertEquals("dopo Esc non si scrive più", before, fields())
            assertEquals("il valore resta", "7", value("a"))
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
