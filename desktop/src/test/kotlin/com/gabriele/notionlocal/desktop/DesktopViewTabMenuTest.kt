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
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.PageParagraph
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Il menu delle schede delle viste** (30/11/2026, chiesto dall'utente con la foto di Notion, senza "Copy link to
 * view" e "Manage in Calendar"): col clic destro su una scheda o col clic su quella davanti; "Display as" (solo
 * l'icona), "Source" (le righe di un altro database), "Duplicate view" e "Add view to sidebar".
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopViewTabMenuTest {
    private val dir: File = Files.createTempDirectory("pageflow-viewmenu").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase
    private lateinit var listId: String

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
        repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        repo.createPage(PageEntity(id = "db", title = "Database principale", isDatabase = true, databaseLayout = DatabaseLayout.TABLE))
        repo.createPage(PageEntity(id = "altro", title = "Altro database", isDatabase = true, databaseLayout = DatabaseLayout.TABLE))
        listId = repo.createView("db", "Lista", DatabaseLayout.LIST)!!
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun theTabMenuDoesWhatNotionDoes() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 600, density = Density(1f)) {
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
        fun node(label: String): Rect = nodes().lastOrNull { it.first == label }?.second ?: throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")
        fun mouse(type: PointerEventType, at: Offset, secondary: Boolean = false) = onWindowThread {
            val button = if (secondary) PointerButton.Secondary else PointerButton.Primary
            scene.sendPointerEvent(
                type, at, type = PointerType.Mouse,
                buttons = if (type == PointerEventType.Press) PointerButtons(isPrimaryPressed = !secondary, isSecondaryPressed = secondary) else PointerButtons(),
                button = if (type == PointerEventType.Move) null else button
            )
        }
        fun click(at: Offset, secondary: Boolean = false) {
            mouse(PointerEventType.Move, at)
            mouse(PointerEventType.Press, at, secondary)
            mouse(PointerEventType.Release, at, secondary)
            frames(8)
        }
        fun hover(label: String) {
            mouse(PointerEventType.Move, node(label).center)
            frames(8)
        }
        fun view(id: String) = runBlocking { db.pageDao().getById(id)!! }
        fun shot(name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        }
        try {
            frames(40)
            // Il clic destro su "Table", che non è davanti: il suo menu, senza le due voci lasciate fuori.
            click(node("Table").center, secondary = true)
            shot("viewmenu_open")
            val labels = nodes().map { it.first }
            for (entry in listOf("Rename", "Display as", "Edit view", "Source", "Add view to sidebar", "Duplicate view", "Delete view")) {
                assertTrue("\"$entry\" nel menu: $labels", entry in labels)
            }
            assertTrue(labels.none { it == "Copy link to view" || it == "Manage in Calendar" })

            // "Add view to sidebar": un collegamento in fondo al menu principale; la seconda volta niente.
            click(node("Add view to sidebar").center)
            val links = { runBlocking { db.blockDao().getBlocksForPageOnce(PageEntity.ROOT_PAGE_ID).filter { it.type == BlockType.PAGE_LINK && it.linkedPageId == "db" } } }
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && links().isEmpty()) Thread.sleep(50)
            assertEquals(1, links().size)

            // Il clic su "Lista", che è davanti: il suo menu. "Display as" › "Icon only": tutte le schede sono solo
            // l'icona, anche "Table" (dal 10/12/2026, come in Notion); la scelta sta nel database.
            click(node("Lista").center)
            hover("Display as")
            click(node("Icon only").center)
            val end2 = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end2 && PageParagraph.parse(view("db").paragraphJson).viewTabDisplay != "ICON") Thread.sleep(50)
            assertEquals("ICON", PageParagraph.parse(view("db").paragraphJson).viewTabDisplay)
            frames(10)
            assertTrue("i nomi non si leggono più, l'icona li dice: ${nodes().map { it.first }}", nodes().none { (it.first == "Lista" || it.first == "Table") && it.second.width > 30f })
            shot("viewmenu_icononly")

            // "Source" › "Altro database": le righe dell'altro database.
            click(node("Lista").center, secondary = true)
            hover("Source")
            click(node("Altro database").center)
            val end3 = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end3 && view(listId).sourceDatabaseId != "altro") Thread.sleep(50)
            assertEquals("altro", view(listId).sourceDatabaseId)

            // "Duplicate view": una vista in più, col nome della prima e " (copy)", davanti.
            click(node("Lista").center, secondary = true)
            click(node("Duplicate view").center)
            val end4 = System.currentTimeMillis() + 5_000
            fun copy() = runBlocking { db.pageDao().getViewsOnce("db").firstOrNull { it.id != listId } }
            while (System.currentTimeMillis() < end4 && copy() == null) Thread.sleep(50)
            val duplicate = copy()
            assertNotNull(duplicate)
            assertTrue("il nome: ${duplicate!!.viewName}", duplicate.viewName!!.startsWith("Lista"))
            assertEquals(DatabaseLayout.LIST, duplicate.databaseLayout)
            assertEquals("davanti", duplicate.id, view("db").activeViewId)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
