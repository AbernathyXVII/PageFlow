package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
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
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.NotebookEntity
import com.gabriele.notionlocal.data.entity.NotebookSectionEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.navigation.AppNavHost
import com.gabriele.notionlocal.ui.screen.TASK_LINGER_MS
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Il Task Center** (16/12/2026, chiesto dall'utente): le caselle da spuntare di tutte le pagine del Workspace
 * aperto, a gruppi per pagina e nel loro ordine, senza cestino, template, pagine con la password e caselle vuote;
 * "Tasks" sotto "Search" nella barra laterale, la spunta che cambia anche la pagina e resta dov'è qualche secondo,
 * le pagine bloccate che non si spuntano, il testo che apre la pagina.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopTasksTest {
    private val dir: File = Files.createTempDirectory("pageflow-tasks").toFile()
    private val context = DesktopContext(dir)

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        AppSettings.currentWorkspaceId = null
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private val db get() = AppDatabase.getInstance(context)
    private val repo get() = PageRepository(db)

    private fun box(id: String, page: String, text: String, order: Int, checked: Boolean = false, parent: String? = null) =
        BlockEntity(id = id, pageId = page, parentBlockId = parent, type = BlockType.CHECKBOX, textJson = """[{"text":"$text"}]""", isChecked = checked, orderIndex = order)

    /** Le pagine della prova: due con caselle vere, e tutte quelle che non devono comparire. */
    private fun pages() = runBlocking {
        AppSettings.init(context)
        AppSettings.sidebarPinned = true
        AppSettings.lastVisitedRoute = null
        AppSettings.currentWorkspaceId = null
        repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        repo.createPage(PageEntity(id = "spesa", title = "Spesa", updatedAt = 1_000))
        repo.saveBlock(box("latte", "spesa", "Latte", 0))
        repo.saveBlock(BlockEntity(id = "nota", pageId = "spesa", textJson = """[{"text":"Una nota"}]""", orderIndex = 1))
        repo.saveBlock(box("pane", "spesa", "Pane", 2, checked = true))
        repo.saveBlock(box("vuota", "spesa", "", 3))
        // La pagina modificata per ultima va in cima; la casella dentro il toggle viene prima di quella sotto.
        repo.createPage(PageEntity(id = "lavoro", title = "Lavoro", updatedAt = 2_000))
        repo.saveBlock(BlockEntity(id = "toggle", pageId = "lavoro", type = BlockType.TOGGLE, textJson = """[{"text":"Oggi"}]""", orderIndex = 0))
        repo.saveBlock(box("secondo", "lavoro", "Secondo", 1))
        repo.saveBlock(box("primo", "lavoro", "Primo", 0, parent = "toggle"))
        // Bloccata (Lock page): c'è, ma non si spunta.
        repo.createPage(PageEntity(id = "ferma", title = "Ferma", isLocked = true, updatedAt = 500))
        repo.saveBlock(box("bloccata", "ferma", "Bloccata", 0))
        // Fuori: la password (anche la sottopagina), il cestino, i template.
        repo.createPage(PageEntity(id = "segreta", title = "Segreta", isProtected = true))
        repo.saveBlock(box("segreto", "segreta", "Segreto", 0))
        repo.createPage(PageEntity(id = "figlia", title = "Figlia"))
        repo.saveBlock(BlockEntity(id = "link", pageId = "segreta", type = BlockType.PAGE_LINK, linkedPageId = "figlia", orderIndex = 1))
        repo.saveBlock(box("nascosto", "figlia", "Nascosto", 0))
        repo.createPage(PageEntity(id = "cestino", title = "Cestino", trashedAt = 10))
        repo.saveBlock(box("via", "cestino", "Via", 0))
        repo.createPage(PageEntity(id = "modello", title = "Modello", isTemplate = true))
        repo.saveBlock(box("stampo", "modello", "Stampo", 0))
        // Un quaderno: vale in tutti i Workspace.
        db.notebookDao().insertNotebook(NotebookEntity(id = "q", title = "Quaderno"))
        db.notebookDao().insertSection(NotebookSectionEntity(id = "s", notebookId = "q", title = "Sezione"))
        repo.createPage(PageEntity(id = "appunti", title = "Appunti", notebookSectionId = "s", updatedAt = 100))
        repo.saveBlock(box("ripassare", "appunti", "Ripassare", 0))
        // Un altro Workspace, con la sua pagina.
        val other = repo.createWorkspace("Altro")
        repo.createPage(PageEntity(id = "altrove", title = "Altrove"))
        repo.saveBlock(BlockEntity(id = "link2", pageId = other, type = BlockType.PAGE_LINK, linkedPageId = "altrove", orderIndex = 0))
        repo.saveBlock(box("lontana", "altrove", "Lontana", 0))
        other
    }

    @Test
    fun tasksAreGatheredByPageInTheirOrder() {
        val other = pages()
        val tasks = runBlocking { repo.observeTasks().first() }
        assertEquals(listOf("Lavoro", "Spesa", "Ferma", "Appunti"), tasks.map { it.page.title })
        assertEquals(listOf("Primo", "Secondo"), tasks[0].tasks.map { it.text })
        assertEquals("niente caselle vuote", listOf("Latte" to false, "Pane" to true), tasks[1].tasks.map { it.text to it.checked })
        // Nell'altro Workspace: la sua pagina e il quaderno.
        AppSettings.currentWorkspaceId = other
        val there = runBlocking { repo.observeTasks().first { list -> list.none { it.page.id == "lavoro" } } }
        assertEquals(listOf("Altrove", "Appunti"), there.map { it.page.title })
        // Spuntata dal Task Center, la casella è spuntata nella pagina.
        runBlocking { repo.setTaskChecked("latte", true) }
        assertEquals(true, runBlocking { db.blockDao().getById("latte")!!.isChecked })
    }

    @Test
    fun fromTheSidebarTickAndOpen() {
        pages()
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 1200, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme { Surface(modifier = Modifier.fillMaxSize()) { AppNavHost(factory = factory) } }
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
        fun node(label: String): Rect? = nodes().firstOrNull { node ->
            (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text) == label
        }?.boundsInRoot
        fun click(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(8)
        }
        fun shot(name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        }
        /** Il quadratino a sinistra del testo di una casella. */
        fun boxOf(text: String) = node(text)!!.let { Offset(it.left - 18f, it.top + 12f) }
        fun checked(id: String) = runBlocking { db.blockDao().getById(id)!!.isChecked }
        try {
            frames(40)
            // "Tasks" subito sotto "Search".
            val search = node("Search") ?: throw AssertionError("manca Search nella barra")
            val tasks = node("Tasks") ?: throw AssertionError("manca Tasks nella barra")
            assertTrue("sotto Search", tasks.top > search.top && tasks.top - search.top < 50f)
            click(tasks.center)
            frames(10)
            assertNotNull("la scheda To do", node("To do"))
            listOf("Latte", "Primo", "Secondo", "Bloccata", "Ripassare").forEach { assertNotNull(it, node(it)) }
            listOf("Pane", "Segreto", "Nascosto", "Via", "Stampo", "Lontana").forEach { assertNull(it, node(it)) }
            assertTrue("Lavoro sopra Spesa", node("Lavoro")!!.top < node("Spesa")!!.top)
            shot("tasks_todo")

            // Spuntata: cambia nel database, resta lì barrata e dopo qualche secondo passa in "Done".
            click(boxOf("Latte"))
            assertTrue(waitUntil { checked("latte") })
            assertNotNull("resta un momento", node("Latte"))
            shot("tasks_ticked")
            Thread.sleep(TASK_LINGER_MS + 300)
            frames(6)
            assertNull("passata in Done", node("Latte"))

            // Bloccata: il quadratino non fa niente.
            click(boxOf("Bloccata"))
            Thread.sleep(300)
            assertEquals(false, checked("bloccata"))

            click(node("Done")!!.center)
            frames(4)
            assertNotNull(node("Latte"))
            assertNotNull(node("Pane"))
            assertNull(node("Secondo"))
            shot("tasks_done")

            // Il testo apre la pagina.
            click(node("To do")!!.center)
            frames(4)
            click(node("Secondo")!!.center)
            frames(20)
            assertNull("uscito dal Task Center", node("To do"))
            assertNotNull("la pagina Lavoro", node("Oggi"))
            shot("tasks_opened")
        } finally {
            onWindowThread { scene.close() }
        }
    }

    private fun waitUntil(done: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end && !done()) Thread.sleep(50)
        return done()
    }
}
