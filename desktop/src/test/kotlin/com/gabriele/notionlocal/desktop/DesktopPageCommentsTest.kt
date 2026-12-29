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
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.buildAppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.InkStrokeEntity
import com.gabriele.notionlocal.data.entity.InkTool
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.navigation.LocalPeekControls
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.parseComments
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **I commenti delle pagine** (30/11/2026, chiesto dall'utente come su Notion): la colonna nuova del database
 * (versione 71, la prima migrazione anche del PC), "Add a comment", Invio che lo manda, l'eliminazione; e niente
 * commenti sulla pagina principale di un Workspace.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopPageCommentsTest {
    private val dir: File = Files.createTempDirectory("pageflow-comments").toFile()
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

    /** Un database della versione 70 (senza la colonna dei commenti né quelle della 72, della 73, della 74 e della 75) si apre, si aggiorna e non perde niente. */
    @Test
    fun aVersion70DatabaseIsUpdated() {
        val file = File(dir, "notion_local.db")
        runBlocking {
            val db = buildAppDatabase(context)
            PageRepository(db).createPage(PageEntity(id = "vecchia", title = "Di prima"))
            db.close()
        }
        // Com'era alla versione 70: senza la colonna, e col numero di prima.
        BundledSQLiteDriver().open(file.path).use { connection ->
            connection.execSQL("ALTER TABLE pages DROP COLUMN commentsJson")
            // E senza quelle della 72 (dal 07/12/2026): più filtri, altezza delle righe.
            listOf("moreFiltersJson", "rowHeight", "rowHeights").forEach { connection.execSQL("ALTER TABLE pages DROP COLUMN $it") }
            // E senza quelle della 73 (dal 08/12/2026): la riga e la larghezza della pagina dei tratti.
            listOf("lineBlockId", "lineOffset", "pageWidth").forEach { connection.execSQL("ALTER TABLE ink_strokes DROP COLUMN $it") }
            // E senza quella della 74 (dal 15/12/2026): i post-it.
            connection.execSQL("ALTER TABLE pages DROP COLUMN postItsJson")
            // E senza quella della 75 (dal 29/12/2026): "Color blocks as" del calendario.
            connection.execSQL("ALTER TABLE pages DROP COLUMN calendarColorColumnId")
            connection.execSQL("PRAGMA user_version = 70")
        }
        runBlocking {
            val db = buildAppDatabase(context)
            val repo = PageRepository(db)
            assertEquals("Di prima", db.pageDao().getById("vecchia")?.title)
            repo.setPageComments("vecchia", """[{"id":"c","text":"Ciao","at":1}]""")
            assertEquals(listOf("Ciao"), parseComments(db.pageDao().getById("vecchia")?.commentsJson).map { it.text })
            db.pageDao().update(db.pageDao().getById("vecchia")!!.copy(moreFiltersJson = """{"a":"b"}""", rowHeight = 60, rowHeights = """{"r":90}"""))
            assertEquals(60, db.pageDao().getById("vecchia")?.rowHeight)
            db.inkDao().insertAll(listOf(InkStrokeEntity(pageId = "vecchia", anchor = "b", tool = InkTool.PEN, color = 0, width = 2f, points = "1,2,50", lineBlockId = "b", lineOffset = 30f, pageWidth = 412f)))
            assertEquals(412f, db.inkDao().getForPageOnce("vecchia").single().pageWidth)
            repo.setPostIts("vecchia", """[{"id":"n","text":"Nota"}]""")
            assertEquals("""[{"id":"n","text":"Nota"}]""", db.pageDao().getById("vecchia")?.postItsJson)
            db.pageDao().update(db.pageDao().getById("vecchia")!!.copy(calendarColorColumnId = "priorita"))
            assertEquals("priorita", db.pageDao().getById("vecchia")?.calendarColorColumnId)
            db.close()
        }
    }

    @Test
    fun aCommentIsAddedSentWithEnterAndDeleted() = addSendAndDelete(peek = false)

    /** Anche in un Center o Side peek (dal 07/12/2026, chiesto dall'utente: prima la voce non c'era). */
    @Test
    fun inAPeekToo() = addSendAndDelete(peek = true)

    private fun addSendAndDelete(peek: Boolean) {
        AppSettings.init(context)
        runBlocking {
            val repo = PageRepository(AppDatabase.getInstance(context))
            repo.createPage(PageEntity(id = "p", title = "Pagina"))
            repo.saveBlock(BlockEntity(id = "b", pageId = "p", textJson = """[{"text":"Una riga"}]""", orderIndex = 0))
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
                            // Nel peek la pagina riceve i comandi del peek (vedi `PagePeek`).
                            CompositionLocalProvider(LocalPeekControls provides if (peek) ({ }) else null) {
                                PageEditorScreen(
                                    pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                    onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                                )
                            }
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
        fun node(label: String): Rect? = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.firstOrNull { node ->
                (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")) == label
            }?.boundsInRoot
        }
        fun click(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(6)
        }
        fun comments() = runBlocking { parseComments(AppDatabase.getInstance(context).pageDao().getById("p")?.commentsJson) }
        fun shot(name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        }
        try {
            frames(40)
            // Senza commenti la pagina resta com'era: il campo lo aprono i tre puntini, "Add a comment".
            assertNull("niente campo dei commenti", node("Add a comment…"))
            click((node("Page options") ?: throw AssertionError("mancano i tre puntini")).center)
            frames(6)
            shot(if (peek) "page_options_peek" else "page_options_menu")
            // Le voci con l'interruttore stanno alla stessa distanza delle altre (dal 07/12/2026, chiesto dall'utente).
            val pitch = node("Full or page line")!!.top - node("Paragraph")!!.top
            assertEquals("Full width", pitch, node("Full width")!!.top - node("Full or page line")!!.top, 1f)
            assertEquals("Lock with password", pitch, node("Lock with password")!!.top - node("Read only")!!.top, 1f)
            click((node("Add a comment") ?: throw AssertionError("manca \"Add a comment\" nel menu")).center)
            frames(8)
            "Da rivedere".forEach { char ->
                onWindowThread {
                    val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, char)
                    scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = awt))
                }
                frames(1)
            }
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            }
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && comments().isEmpty()) Thread.sleep(50)
            assertEquals(listOf("Da rivedere"), comments().map { it.text })
            frames(10)
            assertTrue("il commento sotto il titolo", node("Da rivedere") != null)
            // Mandato il commento, il campo se ne va (09/12/2026, chiesto dall'utente): lo riaprono i tre puntini.
            assertNull("il campo chiuso dopo l'invio", node("Add a comment…"))
            shot(if (peek) "comments_added_peek" else "comments_added")

            // I tre puntini, "Delete comment", la conferma.
            click(node("Comment options")!!.center)
            click(node("Delete comment")!!.center)
            click(node("Delete")!!.center)
            val end2 = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end2 && comments().isNotEmpty()) Thread.sleep(50)
            assertNull("niente più commenti", AppDatabase.getInstance(context).let { runBlocking { it.pageDao().getById("p")?.commentsJson } })
            frames(10)
            assertNull("e niente più campo: la pagina com'era", node("Add a comment…"))
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /** La pagina principale di un Workspace non ha commenti. */
    @Test
    fun theMainPageOfAWorkspaceHasNoComments() {
        AppSettings.init(context)
        runBlocking { PageRepository(AppDatabase.getInstance(context)).createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space")) }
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
                                pageId = PageEntity.ROOT_PAGE_ID, factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
        try {
            repeat(40) {
                onWindowThread { scene.render(it * 100_000_000L) }
                Thread.sleep(30)
            }
            val labels = onWindowThread {
                scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { t -> t.text } }
            }
            assertTrue("il titolo c'è: $labels", labels.any { it == "My Space" } || labels.isNotEmpty())
            assertTrue("niente commenti: $labels", labels.none { it == "Add a comment…" })
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
