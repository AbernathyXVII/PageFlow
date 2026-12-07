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
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.ColumnStripes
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
 * **Ctrl + trascinamento sposta le colonne** (07/12/2026, chiesto dall'utente: "tenendo prima premuto CTRL e
 * con il tasto sinistro del mouse le posso spostare"); senza Ctrl il clic sul titolo apre ancora il menu.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopColumnDragTest {
    private val dir: File = Files.createTempDirectory("pageflow-column-drag").toFile()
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
            )
        )
        rows.addColumn(DatabaseColumnEntity(id = "a", pageId = "db", name = "Alfa", type = ColumnType.TEXT, orderIndex = 0))
        rows.addColumn(DatabaseColumnEntity(id = "b", pageId = "db", name = "Beta", type = ColumnType.TEXT, orderIndex = 1))
        rows.addColumn(DatabaseColumnEntity(id = "c", pageId = "db", name = "Gamma", type = ColumnType.TEXT, orderIndex = 2))
        rows.addRow(DatabaseRowEntity(id = "r1", pageId = "db", title = "Primo", orderIndex = 0))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun ctrlDragMovesAColumnAndAPlainClickStillOpensItsMenu() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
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
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.let { it to node.boundsInRoot }
            }
        }
        fun node(label: String): Rect = nodes().lastOrNull { it.first == label }?.second ?: throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")
        fun mouse(type: PointerEventType, at: Offset, pressed: Boolean, ctrl: Boolean) = onWindowThread {
            scene.sendPointerEvent(
                type, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = pressed),
                keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = ctrl),
                button = if (type == PointerEventType.Move) null else PointerButton.Primary
            )
        }
        try {
            frames(40)
            val alfa = node("Alfa")
            val gamma = node("Gamma")
            assertTrue("in fila: $alfa $gamma", alfa.left < node("Beta").left && node("Beta").left < gamma.left)
            // Ctrl + tasto sinistro su "Alfa", trascinata oltre la metà di "Gamma": va in fondo.
            val target = Offset(gamma.right + 20f, gamma.center.y)
            mouse(PointerEventType.Move, alfa.center, pressed = false, ctrl = true)
            mouse(PointerEventType.Press, alfa.center, pressed = true, ctrl = true)
            for (step in 1..10) mouse(PointerEventType.Move, alfa.center + (target - alfa.center) * (step / 10f), pressed = true, ctrl = true)
            frames(2)
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "column_drag.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            mouse(PointerEventType.Release, target, pressed = false, ctrl = true)
            frames(20)
            val labels = nodes().map { it.first }
            assertTrue("niente menu col Ctrl: $labels", labels.none { it == "Change type" })
            assertTrue("Alfa in fondo: ${node("Beta")} ${node("Gamma")} ${node("Alfa")}", node("Beta").left < node("Gamma").left && node("Gamma").left < node("Alfa").left)
            // Senza Ctrl il clic sul titolo apre il suo menu, come sempre.
            val beta = node("Beta").center
            mouse(PointerEventType.Move, beta, pressed = false, ctrl = false)
            mouse(PointerEventType.Press, beta, pressed = true, ctrl = false)
            mouse(PointerEventType.Release, beta, pressed = false, ctrl = false)
            frames(20)
            assertTrue("il menu col clic: ${nodes().map { it.first }}", nodes().any { it.first == "Change type" })
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /**
     * Con la prima colonna ferma e la tabella scorsa di 150: tre colonne larghe 100 (separatori di 1), la prima
     * disegnata da 150 a 250 sopra la seconda. Lì si prende la prima, e lasciando subito a destra di lei si va
     * accanto a lei, non sotto.
     */
    @Test
    fun theFrozenColumnIsWhereItIsDrawn() {
        val stripes = ColumnStripes(listOf(100f, 100f, 100f), 1f, frozenShift = 150f)
        assertEquals(0, stripes.columnAt(160f))
        assertEquals(2, stripes.columnAt(260f))
        assertEquals(0, stripes.gapAt(170f))
        assertEquals(2, stripes.gapAt(255f))
        assertEquals(250.5f, stripes.lineAt(2), 0.01f)
        assertEquals(null, stripes.columnAt(400f))
    }
}
