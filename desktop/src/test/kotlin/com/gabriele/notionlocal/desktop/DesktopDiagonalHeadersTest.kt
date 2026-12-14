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
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.PageParagraph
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **"Diagonal headers"** (01/12/2026, chiesto dall'utente come in Excel): i nomi lunghi delle proprietà inclinati
 * sopra colonne strette; la riga dei titoli più alta, e il tocco sul titolo apre ancora il suo menu.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopDiagonalHeadersTest {
    private val dir: File = Files.createTempDirectory("pageflow-diagonal").toFile()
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
                id = "db", title = "Voti", isDatabase = true, isSimpleDatabase = true, databaseLayout = DatabaseLayout.TABLE,
                columnWidths = """{"a":60,"b":60}""",
                paragraphJson = PageParagraph.encode(PageParagraph(diagonalHeaders = true))
            )
        )
        rows.addColumn(DatabaseColumnEntity(id = "a", pageId = "db", name = "Matematica avanzata", type = ColumnType.NUMBER, orderIndex = 0))
        rows.addColumn(DatabaseColumnEntity(id = "b", pageId = "db", name = "Storia contemporanea", type = ColumnType.NUMBER, orderIndex = 1))
        rows.addRow(DatabaseRowEntity(id = "r1", pageId = "db", title = "Primo", orderIndex = 0))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private class Scene(val scene: ImageComposeScene) {
        var time = 0L
    }

    private fun withScene(block: Scene.() -> Unit) {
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
        try {
            Scene(scene).block()
        } finally {
            onWindowThread { scene.close() }
        }
    }

    private fun Scene.frames(count: Int) = repeat(count) {
        onWindowThread { scene.render(time) }
        time += 100_000_000L
        Thread.sleep(30)
    }

    private fun Scene.nodes(): List<Pair<String, Rect>> = onWindowThread {
        scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
            (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text)?.let { it to node.boundsInRoot }
        }
    }

    private fun Scene.node(label: String): Rect = nodes().lastOrNull { it.first == label }?.second ?: throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")

    private fun Scene.shot(name: String) {
        File("build/desktop-screenshots").mkdirs()
        File("build/desktop-screenshots", "$name.png").writeBytes(
            Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
        )
    }

    /** Col tasto sinistro da [from] a [to], a piccoli passi. */
    private fun Scene.drag(from: Offset, to: Offset) {
        val pressed = PointerButtons(isPrimaryPressed = true)
        onWindowThread {
            scene.sendPointerEvent(PointerEventType.Move, from, type = PointerType.Mouse)
            scene.sendPointerEvent(PointerEventType.Press, from, type = PointerType.Mouse, buttons = pressed, button = PointerButton.Primary)
        }
        frames(2)
        for (step in 1..8) {
            val at = from + (to - from) * (step / 8f)
            onWindowThread { scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse, buttons = pressed) }
            frames(1)
        }
        onWindowThread { scene.sendPointerEvent(PointerEventType.Release, to, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary) }
        frames(20)
    }

    private fun page(id: String) = runBlocking { db.pageDao().getById(id)!! }

    @Test
    fun longNamesGoDiagonal() = withScene {
        frames(40)
        shot("diagonal_headers")
        val math = node("Matematica avanzata")
        val row = node("Primo")
        // Inclinato: il riquadro del nome è alto quasi quanto è largo, e il nome intero (non coi tre puntini) ci sta.
        assertTrue("inclinato: $math", math.height > 60f && math.height > math.width * 0.6f)
        assertTrue("la riga sotto la riga dei titoli: $math $row", row.top > math.bottom - 2f)
        // Il tocco a metà del nome inclinato, che lì passa sopra la colonna accanto: apre il menu della sua.
        val tapAt = math.center
        onWindowThread {
            scene.sendPointerEvent(PointerEventType.Move, tapAt, type = PointerType.Mouse)
            scene.sendPointerEvent(PointerEventType.Press, tapAt, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, tapAt, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
        }
        frames(2)
        shot("diagonal_headers_light")
        frames(18)
        shot("diagonal_headers_tap")
        val labels = nodes().map { it.first }
        assertTrue("il menu della colonna (tocco a $tapAt, nome $math): $labels", labels.any { it == "Change type" })
        // Il menu è di "Matematica avanzata": il suo nome c'è due volte (titolo e menu), l'altro una.
        assertTrue("il menu giusto: $labels", labels.count { it == "Matematica avanzata" } == 2 && labels.count { it == "Storia contemporanea" } == 1)
    }

    /**
     * **Il bordo di una colonna si prende sulla sua linea inclinata** (10/12/2026, trovato dall'utente sul PC: la
     * doppia freccia compariva su una linea dritta che non si vede, non su quella inclinata).
     */
    @Test
    fun slantedEdgeDrags() = withScene {
        frames(40)
        // Name parte 12 prima del testo della riga ed è larga 200; poi una linea larga 1 e la colonna "a", larga 60.
        val primo = node("Primo")
        val edge = primo.left - 12f + 200f + 1f + 60f + 0.5f
        val bottom = primo.center.y - 16f
        // A metà della riga dei titoli, 50 sopra il fondo: lì la linea inclinata dopo "a" è 50 più a destra.
        val onLine = Offset(edge + 50f, bottom - 50f)
        drag(onLine, onLine + Offset(40f, 0f))
        shot("diagonal_edge_drag")
        assertEquals(mapOf("a" to 100, "b" to 60), parseColumnWidths(page("db").columnWidths))
        // Dritto sopra il fondo della linea, dove prima c'era la striscia che non si vede: non si allarga niente.
        val newEdge = edge + 40f
        drag(Offset(newEdge, bottom - 12f), Offset(newEdge + 40f, bottom - 12f))
        assertEquals(mapOf("a" to 100, "b" to 60), parseColumnWidths(page("db").columnWidths))
    }
}
