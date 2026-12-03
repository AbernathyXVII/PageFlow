package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.PageParagraph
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **"Hide No …" della bacheca** (03/12/2026, chiesto dall'utente): la colonna grigia delle schede senza valore non c'è,
 * "New page" in fondo crea la pagina nella prima colonna, e nelle impostazioni "Color columns" sta sopra "Hide New" e
 * "Hide No Select" sotto.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopBoardHideNoValueTest {
    private val dir: File = Files.createTempDirectory("pageflow-board").toFile()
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
        val pages = PageRepository(db)
        val rows = DatabaseRepository(db)
        pages.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        pages.createPage(
            PageEntity(
                id = "db", title = "Tasks", isDatabase = true, databaseLayout = DatabaseLayout.BOARD,
                paragraphJson = PageParagraph.encode(PageParagraph(boardHideNoValue = true))
            )
        )
        rows.addColumn(
            DatabaseColumnEntity(
                id = "sel", pageId = "db", name = "Select", type = ColumnType.SELECT, orderIndex = 0,
                optionsJson = """[{"label":"Alpha","color":"#3A6590"},{"label":"Beta","color":"#3F6F55"}]"""
            )
        )
        rows.addRow(DatabaseRowEntity(id = "r1", pageId = "db", title = "Tagged card", orderIndex = 0))
        rows.setCellValue("r1", "sel", "Beta")
        rows.addRow(DatabaseRowEntity(id = "r2", pageId = "db", title = "Loose card", orderIndex = 1))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun theNoValueColumnIsHidden() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 800, density = Density(1f)) {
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
                    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(""))?.let { it to node.boundsInRoot }
            }
        }
        fun click(label: String) {
            val at = (nodes().lastOrNull { it.first == label }?.second ?: throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")).center
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(15)
        }
        fun rows() = runBlocking { db.databaseDao().getRowsForPageOnce("db") }
        try {
            frames(40)
            val shown = nodes().map { it.first }
            assertTrue("le colonne dei tag: $shown", "Tagged card" in shown && "Alpha" in shown)
            assertTrue("niente colonna senza valore: $shown", "No Select" !in shown && "Loose card" !in shown)

            // "New page" in fondo: la pagina nasce nella prima colonna, dove si vede.
            click("New page")
            frames(10)
            val created = rows().single { it.id != "r1" && it.id != "r2" }
            assertEquals("Alpha", runBlocking { db.databaseDao().getCell(created.id, "sel")?.value })

            // Le impostazioni: Color columns, Hide "New", Hide "No Select", in quest'ordine.
            click("Database settings")
            val labels = nodes()
            fun y(label: String) = labels.lastOrNull { it.first == label }?.second?.top ?: throw AssertionError("manca \"$label\": ${labels.map { it.first }}")
            assertTrue("l'ordine", y("Color columns") < y("Hide “New”") && y("Hide “New”") < y("Hide “No Select”"))
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
