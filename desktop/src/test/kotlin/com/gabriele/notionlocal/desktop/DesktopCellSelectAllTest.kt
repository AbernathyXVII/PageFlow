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
import androidx.compose.ui.text.TextRange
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
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseCellEntity
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.notePresses
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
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
 * **Ctrl+A in una cella di un database dentro una pagina** (dal 11/12/2026, chiesto dall'utente: «mi seleziona
 * tutto quello che c'è nella pagina, ma vorrei che mi visualizzasse solo tutto quello presente nella cella»):
 * col cursore nella cella sceglie il suo testo, anche col database dentro una colonna, e la cella resta col cursore.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCellSelectAllTest {
    private val dir: File = Files.createTempDirectory("pageflow-cell-select").toFile()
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
        val repo = PageRepository(db)
        repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        for ((page, inColumn) in listOf("diretta" to false, "colonna" to true)) {
            repo.createPage(PageEntity(id = page, title = "Pagina"))
            val dbId = "db-$page"
            repo.createPage(PageEntity(id = dbId, title = "Tabella", isDatabase = true, parentId = page, databaseLayout = DatabaseLayout.TABLE))
            db.databaseDao().insertColumn(DatabaseColumnEntity(id = "nota-$page", pageId = dbId, name = "Nota", type = ColumnType.TEXT, orderIndex = 0))
            db.databaseDao().insertRow(DatabaseRowEntity(id = "riga-$page", pageId = dbId, title = "Prima", orderIndex = 0))
            db.databaseDao().insertCell(DatabaseCellEntity(rowId = "riga-$page", columnId = "nota-$page", value = "ciao mondo"))
            repo.saveBlock(BlockEntity(id = "sopra-$page", pageId = page, textJson = """[{"text":"Una riga sopra"}]""", orderIndex = 0))
            if (inColumn) {
                repo.saveBlock(BlockEntity(id = "gruppo", pageId = page, type = BlockType.COLUMN_LIST, orderIndex = 1))
                repo.saveBlock(BlockEntity(id = "k0", pageId = page, parentBlockId = "gruppo", type = BlockType.COLUMN, orderIndex = 0))
                repo.saveBlock(BlockEntity(id = "k1", pageId = page, parentBlockId = "gruppo", type = BlockType.COLUMN, orderIndex = 1))
                repo.saveBlock(BlockEntity(id = "tab-$page", pageId = page, parentBlockId = "k0", type = BlockType.DATABASE_LINK, linkedPageId = dbId, orderIndex = 0))
                repo.saveBlock(BlockEntity(id = "accanto", pageId = page, parentBlockId = "k1", textJson = """[{"text":"Accanto"}]""", orderIndex = 0))
            } else {
                repo.saveBlock(BlockEntity(id = "tab-$page", pageId = page, type = BlockType.DATABASE_LINK, linkedPageId = dbId, orderIndex = 1))
            }
        }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private fun ctrlAInTheCellChoosesOnlyTheCell(pageId: String) {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize().notePresses()) {
                            PageEditorScreen(
                                pageId = pageId, factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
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
        fun nodes() = onWindowThread { scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) } }
        fun click(at: Offset) = onWindowThread {
            scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
            scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
        }
        try {
            frames(40)
            val cell = nodes().lastOrNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "ciao mondo" } == true }
                ?: throw AssertionError("manca la cella: ${nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }}")
            click(cell.boundsInRoot.center)
            frames(10)
            fun field() = nodes().singleOrNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text == "ciao mondo" }
            assertTrue("la cella non si scrive dopo il clic", field()?.config?.getOrNull(SemanticsProperties.Focused) == true)
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(Key.A, KeyEventType.KeyDown, isCtrlPressed = true))
                scene.sendKeyEvent(KeyEvent(Key.A, KeyEventType.KeyUp, isCtrlPressed = true))
            }
            frames(5)
            val after = field()
            assertTrue("$pageId: dopo Ctrl+A la cella non ha più il cursore (scelta la pagina)", after?.config?.getOrNull(SemanticsProperties.Focused) == true)
            assertEquals("$pageId: Ctrl+A non sceglie tutto il testo della cella", TextRange(0, "ciao mondo".length), after?.config?.getOrNull(SemanticsProperties.TextSelectionRange))
        } finally {
            onWindowThread { scene.close() }
        }
    }

    @Test
    fun inADatabaseOnThePage() = ctrlAInTheCellChoosesOnlyTheCell("diretta")

    @Test
    fun inADatabaseInAColumn() = ctrlAInTheCellChoosesOnlyTheCell("colonna")
}
