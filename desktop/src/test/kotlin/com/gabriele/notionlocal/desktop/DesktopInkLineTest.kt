package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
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
import com.gabriele.notionlocal.data.entity.InkStrokeEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.ink.decodeInkPoints
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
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
 * **Un tratto sa su che riga sta** (08/12/2026, per il PDF: "il disegno può essere decentrato o spostato"):
 * disegnato sulla quarta di sei righe unite (col dito, che disegna come la penna), si salva con quella riga,
 * quanto sta sotto la cima del gruppo (con i 40 dp della barra, che i punti contano) e la larghezza della pagina.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopInkLineTest {
    private val dir: File = Files.createTempDirectory("pageflow-inkline").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() {
        AppSettings.init(context)
        db = AppDatabase.getInstance(context)
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    @Test
    fun aStrokeRemembersItsLine() {
        runBlocking {
            val repo = PageRepository(db)
            repo.createPage(PageEntity(id = "p", title = "Schizzi"))
            listOf("Uno", "Due", "Tre", "Quattro", "Cinque", "Sei").forEachIndexed { i, word ->
                repo.saveBlock(BlockEntity(id = "p$i", pageId = "p", textJson = """[{"text":"$word"}]""", orderIndex = i))
            }
        }
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        val scene = runBlocking(Dispatchers.Main) {
            ImageComposeScene(width = 900, height = 800, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
        var time = 0L
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        fun frames(count: Int) = repeat(count) {
            onWindowThread { scene.render(time) }
            time += 100_000_000L
            Thread.sleep(30)
        }
        fun shot(name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        }
        fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
        fun send(type: PointerEventType, at: Offset, pointer: PointerType = PointerType.Mouse) = onWindowThread {
            scene.sendPointerEvent(
                type, at, type = pointer, timeMillis = time / 1_000_000L,
                buttons = if (type == PointerEventType.Release || type == PointerEventType.Move && pointer == PointerType.Mouse) PointerButtons() else PointerButtons(isPrimaryPressed = true),
                button = if (pointer == PointerType.Mouse && type != PointerEventType.Move) PointerButton.Primary else null
            )
        }
        fun click(at: Offset) {
            send(PointerEventType.Move, at)
            send(PointerEventType.Press, at)
            send(PointerEventType.Release, at)
            frames(8)
        }
        try {
            frames(40)
            val options = onWindowThread {
                nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Page options") == true }.boundsInRoot.center
            }
            click(options)
            val draw = onWindowThread {
                nodes().last { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { t -> t.text } == "Draw" }.boundsInRoot.center
            }
            click(draw)
            frames(10)
            shot("ink_line_draw")

            // La riga di "Quattro": a metà altezza, da sinistra a destra.
            val (field, layout) = onWindowThread {
                val node = nodes().first { it.config.getOrNull(SemanticsProperties.EditableText)?.text?.contains("Quattro") == true }
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                node.boundsInRoot to layouts.single()
            }
            val line = layout.getLineForOffset(layout.layoutInput.text.text.indexOf("Quattro"))
            val middle = field.top + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
            val lineHeight = layout.getLineBottom(line) - layout.getLineTop(line)
            send(PointerEventType.Press, Offset(field.left + 40f, middle), PointerType.Touch)
            for (step in 1..10) {
                time += 16_000_000L
                send(PointerEventType.Move, Offset(field.left + 40f + step * 20f, middle), PointerType.Touch)
            }
            send(PointerEventType.Release, Offset(field.left + 240f, middle), PointerType.Touch)
            frames(10)
            shot("ink_line_after")

            var strokes = emptyList<InkStrokeEntity>()
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && strokes.isEmpty()) {
                strokes = runBlocking { db.inkDao().getForPageOnce("p") }
                Thread.sleep(50)
            }
            val stroke = strokes.single()
            assertEquals("riga ${stroke.lineBlockId} a ${stroke.lineOffset}", "p3", stroke.lineBlockId)
            val inLine = decodeInkPoints(stroke.points).first().y - stroke.lineOffset!!
            // A metà della riga, come il tratto: la barra in cima non sposta niente.
            assertEquals(lineHeight / 2f, inLine, 2f)
            // Il testo comincia 20 dp dopo il bordo della pagina, da una parte e dall'altra.
            assertEquals(field.width + 40f, stroke.pageWidth!!, 2f)
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /**
     * **Col mouse si disegna e basta** (11/12/2026, trovato dall'utente nel collaudo: "disegnando viene fuori il
     * rettangolino [...] che seleziona blocchi", anche con la gomma): un tratto del mouse da "Due" a "Cinque" non
     * sceglie le righe in mezzo, e la riga di "Tre", lontano dal tratto, resta del colore di prima.
     */
    @Test
    fun theMouseDrawsWithoutChoosingBlocks() {
        runBlocking {
            val repo = PageRepository(db)
            repo.createPage(PageEntity(id = "p", title = "Schizzi"))
            listOf("Uno", "Due", "Tre", "Quattro", "Cinque", "Sei").forEachIndexed { i, word ->
                repo.saveBlock(BlockEntity(id = "p$i", pageId = "p", textJson = """[{"text":"$word"}]""", orderIndex = i))
            }
        }
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        val scene = runBlocking(Dispatchers.Main) {
            ImageComposeScene(width = 900, height = 800, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
        var time = 0L
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        fun frames(count: Int) = repeat(count) {
            onWindowThread { scene.render(time) }
            time += 100_000_000L
            Thread.sleep(30)
        }
        fun picture(): Bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
        fun nodes() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
        fun mouse(type: PointerEventType, at: Offset, pressed: Boolean) = onWindowThread {
            scene.sendPointerEvent(
                type, at, type = PointerType.Mouse, timeMillis = time / 1_000_000L,
                buttons = if (pressed) PointerButtons(isPrimaryPressed = true) else PointerButtons(),
                button = if (type == PointerEventType.Move) null else PointerButton.Primary
            )
        }
        fun click(at: Offset) {
            mouse(PointerEventType.Move, at, false)
            mouse(PointerEventType.Press, at, true)
            mouse(PointerEventType.Release, at, false)
            frames(8)
        }
        // Le righe stanno in un campo solo: la riga di [word], larga quanto il campo.
        fun rowOf(word: String) = onWindowThread {
            val node = nodes().first { it.config.getOrNull(SemanticsProperties.EditableText)?.text?.contains(word) == true }
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val layout = layouts.single()
            val line = layout.getLineForOffset(layout.layoutInput.text.text.indexOf(word))
            val field = node.boundsInRoot
            androidx.compose.ui.geometry.Rect(field.left, field.top + layout.getLineTop(line), field.right, field.top + layout.getLineBottom(line))
        }
        try {
            frames(40)
            click(onWindowThread { nodes().first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Page options") == true }.boundsInRoot.center })
            click(onWindowThread { nodes().last { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { t -> t.text } == "Draw" }.boundsInRoot.center })
            frames(10)
            val from = rowOf("Due")
            val to = rowOf("Cinque")
            val tre = rowOf("Tre")
            val probe = Offset(tre.left + 400f, tre.center.y)
            val before = picture().getColor(probe.x.toInt(), probe.y.toInt())
            val x = from.left + 40f
            mouse(PointerEventType.Move, Offset(x, from.center.y), false)
            mouse(PointerEventType.Press, Offset(x, from.center.y), true)
            for (step in 1..12) {
                time += 16_000_000L
                mouse(PointerEventType.Move, Offset(x, from.center.y + (to.center.y - from.center.y) * step / 12f), true)
            }
            mouse(PointerEventType.Release, Offset(x, to.center.y), false)
            frames(10)
            val after = picture().getColor(probe.x.toInt(), probe.y.toInt())
            assertEquals("la riga di Tre si è colorata: blocchi scelti col tratto", Integer.toHexString(before), Integer.toHexString(after))
            var strokes = emptyList<InkStrokeEntity>()
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && strokes.isEmpty()) {
                strokes = runBlocking { db.inkDao().getForPageOnce("p") }
                Thread.sleep(50)
            }
            assertEquals("il tratto del mouse", 1, strokes.size)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
