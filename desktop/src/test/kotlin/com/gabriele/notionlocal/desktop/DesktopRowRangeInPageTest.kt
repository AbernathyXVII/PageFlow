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
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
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
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.i18n.DbStrings
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.notePresses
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
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Ctrl + clic sulle caselle delle righe in un database dentro una pagina** (11/12/2026, trovato dall'utente: spuntata
 * la casella di una riga e poi Ctrl + clic su quella di un'altra, si sceglievano in blu i blocchi della pagina, perché la
 * casella sta nel margine, fuori dal database). Spuntata la riga 1, Ctrl + clic sulla casella della riga 3 sceglie le
 * righe 1–3, anche col database in una colonna.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopRowRangeInPageTest {
    private val dir: File = Files.createTempDirectory("pageflow-rowrange-page").toFile()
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
        repo.createPage(PageEntity(id = "pagina", title = "Pagina"))
        repo.createPage(PageEntity(id = "db", title = "Righe", isDatabase = true, parentId = "pagina", databaseLayout = DatabaseLayout.TABLE))
        db.databaseDao().insertColumn(DatabaseColumnEntity(id = "a", pageId = "db", name = "A", type = ColumnType.TEXT, orderIndex = 0))
        for (i in 1..3) db.databaseDao().insertRow(DatabaseRowEntity(id = "r$i", pageId = "db", title = "Riga $i", orderIndex = i))
        repo.saveBlock(BlockEntity(id = "sopra", pageId = "pagina", textJson = """[{"text":"Una riga sopra"}]""", orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "tab", pageId = "pagina", type = BlockType.DATABASE_LINK, linkedPageId = "db", orderIndex = 1))
        repo.saveBlock(BlockEntity(id = "sotto", pageId = "pagina", textJson = """[{"text":"Una riga sotto"}]""", orderIndex = 2))
        // La stessa tabella in una colonna, accanto a una riga di testo: lì il Ctrl + clic sceglieva tutto il gruppo.
        repo.createPage(PageEntity(id = "colonne", title = "Colonne"))
        repo.saveBlock(BlockEntity(id = "c-sopra", pageId = "colonne", textJson = """[{"text":"Una riga sopra"}]""", orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "gruppo", pageId = "colonne", type = BlockType.COLUMN_LIST, orderIndex = 1))
        repo.saveBlock(BlockEntity(id = "k0", pageId = "colonne", parentBlockId = "gruppo", type = BlockType.COLUMN, orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "k1", pageId = "colonne", parentBlockId = "gruppo", type = BlockType.COLUMN, orderIndex = 1))
        repo.saveBlock(BlockEntity(id = "c-tab", pageId = "colonne", parentBlockId = "k0", type = BlockType.DATABASE_LINK, linkedPageId = "db", orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "accanto", pageId = "colonne", parentBlockId = "k1", textJson = """[{"text":"Accanto"}]""", orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "c-sotto", pageId = "colonne", textJson = """[{"text":"Una riga sotto"}]""", orderIndex = 2))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun onThePage() = ctrlClickChoosesTheRowsInBetween("pagina")

    @Test
    fun inAColumn() = ctrlClickChoosesTheRowsInBetween("colonne")

    private fun ctrlClickChoosesTheRowsInBetween(pageId: String) {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 1400, height = 700, density = Density(1f)) {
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
        fun node(label: String): Rect = nodes().lastOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } == label ||
                node.config.getOrNull(SemanticsProperties.EditableText)?.text == label
        }?.boundsInRoot ?: throw AssertionError("manca \"$label\"")
        fun key(key: Key, type: KeyEventType, ctrl: Boolean) = onWindowThread { scene.sendKeyEvent(KeyEvent(key, type, isCtrlPressed = ctrl)) }
        fun click(at: Offset, ctrl: Boolean) {
            val keys = PointerKeyboardModifiers(isCtrlPressed = ctrl)
            // Come con la tastiera vera: Ctrl giù prima del clic, su dopo.
            if (ctrl) key(Key.CtrlLeft, KeyEventType.KeyDown, true)
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse, keyboardModifiers = keys)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), keyboardModifiers = keys, button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), keyboardModifiers = keys, button = PointerButton.Primary)
            }
            if (ctrl) key(Key.CtrlLeft, KeyEventType.KeyUp, false)
            frames(6)
        }
        // La casella compare col mouse sopra la riga, nel margine a sinistra.
        fun checkbox(row: String): Offset {
            val line = node(row)
            onWindowThread { scene.sendPointerEvent(PointerEventType.Move, line.center, type = PointerType.Mouse) }
            frames(4)
            return nodes().filter { DbStrings.selectRow in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                .map { it.boundsInRoot }.firstOrNull { it.center.y in line.top..line.bottom }?.center
                ?: throw AssertionError("$pageId: nessuna casella accanto a \"$row\"")
        }
        try {
            frames(40)
            click(checkbox("Riga 1"), ctrl = false)
            click(checkbox("Riga 3"), ctrl = true)
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "row_range_$pageId.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            val counts = nodes().mapNotNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.takeIf { it.endsWith(" selected") } }
            assertEquals("$pageId: righe scelte", listOf(DbStrings.selectedCount(3)), counts)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
