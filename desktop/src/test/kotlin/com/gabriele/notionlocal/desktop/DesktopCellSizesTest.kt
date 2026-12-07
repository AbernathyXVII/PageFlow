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
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.NAME_COLUMN_KEY
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.parseColumnWidths
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Larghezza delle colonne e altezza delle righe tutte insieme** (07/12/2026, chiesto dall'utente "come fa
 * Excel"): per una vista o per tutte le viste Table del database, e poi una riga allungata a mano dal suo
 * bordo in basso senza toccare le altre.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCellSizesTest {
    private val dir: File = Files.createTempDirectory("pageflow-cell-sizes").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase
    private lateinit var pages: PageRepository

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        db = AppDatabase.getInstance(context)
        pages = PageRepository(db)
        val rows = DatabaseRepository(db)
        pages.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        pages.createPage(PageEntity(id = "db", title = "Voti", isDatabase = true, isSimpleDatabase = true, databaseLayout = DatabaseLayout.TABLE))
        rows.addColumn(DatabaseColumnEntity(id = "a", pageId = "db", name = "Alfa", type = ColumnType.TEXT, orderIndex = 0))
        rows.addColumn(DatabaseColumnEntity(id = "b", pageId = "db", name = "Beta", type = ColumnType.TEXT, orderIndex = 1))
        rows.addRow(DatabaseRowEntity(id = "r1", pageId = "db", title = "Primo", orderIndex = 0))
        rows.addRow(DatabaseRowEntity(id = "r2", pageId = "db", title = "Secondo", orderIndex = 1))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun page(id: String) = runBlocking { db.pageDao().getById(id)!! }

    @Test
    fun theWholeDatabaseMeansEveryTableViewAndOneViewOnlyItself() = runBlocking {
        val table = pages.createView("db", "Seconda", DatabaseLayout.TABLE)!!
        val board = pages.createView("db", "Bacheca", DatabaseLayout.BOARD)!!
        db.pageDao().update(page("db").copy(rowHeights = """{"r1":90}"""))

        pages.setCellSizes("db", wholeDatabase = true, columnWidth = 150, rowHeight = 50)
        val all = mapOf("a" to 150, "b" to 150, NAME_COLUMN_KEY to 150)
        for (id in listOf("db", table)) {
            assertEquals(id, all, parseColumnWidths(page(id).columnWidths))
            assertEquals(id, 50, page(id).rowHeight)
        }
        // La riga allungata a mano prima torna a quella nuova; la bacheca non è una tabella.
        assertNull(page("db").rowHeights)
        assertNull(page(board).columnWidths)
        assertNull(page(board).rowHeight)

        // Una vista sola: solo lei, e la misura lasciata vuota resta com'era.
        pages.setCellSizes(table, wholeDatabase = false, columnWidth = 90, rowHeight = null)
        assertEquals(mapOf("a" to 90, "b" to 90, NAME_COLUMN_KEY to 90), parseColumnWidths(page(table).columnWidths))
        assertEquals(50, page(table).rowHeight)
        assertEquals(all, parseColumnWidths(page("db").columnWidths))
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun aRowIsDraggedTallerFromItsBottomEdge() {
        runBlocking { pages.setCellSizes("db", wholeDatabase = false, columnWidth = null, rowHeight = 50) }
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            DatabaseViewScreen(
                                pageId = "db", factory = factory, onBack = {}, onOpenRowPage = {}, onOpenSearch = {},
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
        fun nodes(): List<Pair<String, Rect>> = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
                (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text
                    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(""))?.let { it to node.boundsInRoot }
            }
        }
        fun node(label: String): Rect = nodes().lastOrNull { it.first == label }?.second ?: throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")
        fun mouse(type: PointerEventType, at: Offset, pressed: Boolean) = onWindowThread {
            scene.sendPointerEvent(
                type, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = pressed),
                button = if (type == PointerEventType.Move) null else PointerButton.Primary
            )
        }
        fun click(at: Offset) {
            mouse(PointerEventType.Move, at, pressed = false)
            mouse(PointerEventType.Press, at, pressed = true)
            mouse(PointerEventType.Release, at, pressed = false)
            frames(15)
        }
        fun shot(name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        }
        try {
            frames(40)
            // Righe alte 50, più la linea fra loro.
            val pitch = node("Secondo").center.y - node("Primo").center.y
            assertEquals("righe da 50: $pitch", 51f, pitch, 1.5f)
            shot("cell_sizes_rows")

            // Il bordo in basso di "Primo", trascinato giù di 30.
            val edge = Offset(node("Primo").center.x, node("Primo").center.y + pitch / 2 - 2.5f)
            mouse(PointerEventType.Move, edge, pressed = false)
            mouse(PointerEventType.Press, edge, pressed = true)
            for (step in 1..10) mouse(PointerEventType.Move, edge + Offset(0f, 3f * step), pressed = true)
            frames(2)
            mouse(PointerEventType.Release, edge + Offset(0f, 30f), pressed = false)
            frames(20)
            val heights = parseColumnWidths(page("db").rowHeights)
            assertTrue("solo Primo, alta circa 80: $heights", heights.keys == setOf("r1") && heights.getValue("r1") in 78..82)
            val longer = node("Secondo").center.y - node("Primo").center.y
            assertEquals("Primo più alta: $longer", 66f, longer, 2.5f)
            shot("cell_sizes_dragged")

            // Le impostazioni della vista: la voce, e le due misure con le due voci per dove valgono.
            click(node("Database settings").center)
            click(node("Column width & row height").center)
            shot("cell_sizes_editor")
            val labels = nodes().map { it.first }
            assertTrue("l'editor: $labels", labels.containsAll(listOf("Column width", "Row height", "Apply to this view", "Apply to the whole database")))
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
