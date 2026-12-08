package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.NotebookColumnsScreen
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
 * **I quaderni come in OneNote sul PC** (07/12/2026, chiesto dall'utente): quaderni, sezioni e pagine in
 * colonne da sinistra a destra, e la pagina scelta accanto; all'inizio la prima pagina della sezione.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopNotebookColumnsTest {
    private val dir: File = Files.createTempDirectory("pageflow-notebook-columns").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase
    private lateinit var factory: ViewModelFactory
    private lateinit var firstSection: String
    private lateinit var secondSection: String
    private val pageIds = mutableListOf<String>()

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        db = AppDatabase.getInstance(context)
        factory = ViewModelFactory(context)
        factory.pageRepository.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        val notebooks = factory.notebookRepository
        val first = notebooks.createNotebook("Scuola", 0xFF3366CC.toInt(), "Matematica")
        notebooks.createNotebook("Casa", 0xFFCC6633.toInt(), "Spesa")
        firstSection = db.notebookDao().getSectionsOfNotebook(first.id).single().id
        secondSection = notebooks.createSection(first.id, null, "Storia", isGroup = false).id
        for (title in listOf("Equazioni", "Frazioni")) {
            val id = notebooks.createPage(firstSection)
            db.pageDao().update(db.pageDao().getById(id)!!.copy(title = title))
            pageIds += id
        }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun notebooksSectionsAndPagesSitInColumnsWithThePageOnTheRight() {
        val owner = ScreenOwner()
        var opened by mutableStateOf<String?>(null)
        val scene = onWindowThread {
            ImageComposeScene(width = 1300, height = 600, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            NotebookColumnsScreen(
                                notebookId = null, sectionId = firstSection, factory = factory,
                                onBack = {}, onOpenSidebar = {}, onOpenNotebook = {}, onOpenSection = { opened = it },
                                page = { id -> Text("PAGINA $id") }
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
        fun click(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(10)
        }
        try {
            frames(40)
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "notebook_columns.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            // Da sinistra a destra: quaderni, sezioni, pagine, la pagina (all'inizio la prima).
            val columns = listOf(node("Scuola"), node("Matematica"), node("Equazioni"), node("PAGINA ${pageIds[0]}"))
            assertTrue("in colonne: $columns", columns.zipWithNext().all { (a, b) -> a.right < b.left })
            assertTrue("l'altro quaderno sotto: ${node("Casa")}", node("Casa").top > node("Scuola").top && node("Casa").left == node("Scuola").left)
            assertTrue("l'altra sezione sotto", node("Storia").top > node("Matematica").top)

            click(node("Frazioni").center)
            assertTrue("la seconda pagina: ${nodes().map { it.first }}", nodes().any { it.first == "PAGINA ${pageIds[1]}" })
            click(node("Storia").center)
            assertEquals(secondSection, opened)

            // **I bordi delle colonne si trascinano** (dal 08/12/2026, chiesto dall'utente): quella dei
            // quaderni, larga 220, presa sul bordo e tirata di 60 a destra; la misura resta su questo PC.
            val before = node("Matematica").left
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, Offset(223f, 400f), type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, Offset(223f, 400f), type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            }
            for (step in 1..10) {
                onWindowThread {
                    scene.sendPointerEvent(PointerEventType.Move, Offset(223f + 6f * step, 400f), type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true))
                }
                frames(1)
            }
            onWindowThread { scene.sendPointerEvent(PointerEventType.Release, Offset(283f, 400f), type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary) }
            frames(5)
            assertEquals(listOf(280, 210, 230), AppSettings.notebookColumnWidths)
            assertEquals(before + 60f, node("Matematica").left, 0.5f)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
