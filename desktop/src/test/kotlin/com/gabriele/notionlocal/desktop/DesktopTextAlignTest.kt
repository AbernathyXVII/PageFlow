package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.FULL_LINE_OFF
import com.gabriele.notionlocal.data.entity.FULL_LINE_ON
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.attrs
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.BlockActionsHost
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

/**
 * **Le righe di testo a sinistra, al centro o a destra** (08/12/2026, chiesto dall'utente: "l'Allign a destra,
 * centro e sinistra anche dei blocchi"): nel campo delle righe unite, con "Page line" e con le righe intere,
 * e nelle righe a sé come la citazione; dal clic destro "Align"; e la riga dopo un Invio resta allineata.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopTextAlignTest {
    private val dir: File = Files.createTempDirectory("pageflow-align").toFile()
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

    private class Screen(val scene: ImageComposeScene) {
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
        /** Il campo che mostra [word]: dove sta sullo schermo e il suo testo misurato. */
        fun fieldWith(word: String): Pair<Rect, TextLayoutResult> = onWindowThread {
            val node = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .first { it.config.getOrNull(SemanticsProperties.EditableText)?.text?.contains(word) == true }
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            node.boundsInRoot to layouts.single()
        }
        /** La riga di [word] nel suo campo: il suo numero, dove comincia e dove finisce, e quanto è largo il campo. */
        fun lineOf(word: String): List<Float> {
            val (_, layout) = fieldWith(word)
            val line = layout.getLineForOffset(layout.layoutInput.text.text.indexOf(word))
            return listOf(line.toFloat(), layout.getLineLeft(line), layout.getLineRight(line), layout.size.width.toFloat())
        }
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
        fun label(text: String): Rect = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .lastOrNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { t -> t.text } == text }?.boundsInRoot
        } ?: throw AssertionError("manca \"$text\"")
        fun key(k: Key) {
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp))
            }
            frames(6)
        }
        fun type(char: Char) {
            onWindowThread {
                val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, char)
                scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = awt))
            }
            frames(8)
        }
    }

    private fun open(pageId: String, test: Screen.() -> Unit) {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        val scene = runBlocking(Dispatchers.Main) {
            ImageComposeScene(width = 900, height = 800, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = pageId, factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
        val screen = Screen(scene)
        try {
            screen.frames(40)
            screen.test()
        } finally {
            screen.onWindowThread { scene.close() }
        }
    }

    private fun page(id: String, fullLine: Int, lines: List<Triple<BlockType, String, String?>>) = runBlocking {
        val repo = PageRepository(db)
        repo.createPage(PageEntity(id = id, title = "Allineate", fullLineMode = fullLine))
        lines.forEachIndexed { i, (type, text, align) ->
            repo.saveBlock(
                BlockEntity(
                    id = "$id$i", pageId = id, type = type, textJson = """[{"text":"$text"}]""", orderIndex = i,
                    attrsJson = align?.let { """{"align":"$it"}""" } ?: "{}"
                )
            )
        }
    }

    private fun alignOf(id: String): String? = runBlocking { db.blockDao().getById(id)?.attrs?.align }

    @Test
    fun alignedLinesSitInTheMiddleOrOnTheRight() {
        val lines = listOf(
            Triple(BlockType.PARAGRAPH, "Centrata", "CENTER"),
            Triple(BlockType.PARAGRAPH, "Destra", "RIGHT"),
            Triple(BlockType.PARAGRAPH, "Sinistra", null),
            Triple(BlockType.NUMBERED_LIST_ITEM, "Numerata", "CENTER"),
            Triple(BlockType.CHECKBOX, "Casella", "RIGHT"),
            Triple(BlockType.QUOTE, "Citazione", "CENTER")
        )
        for ((id, mode) in listOf("righe" to FULL_LINE_OFF, "intere" to FULL_LINE_ON)) {
            page(id, mode, lines)
            open(id) {
                shot("text_align_$id")
                for (word in listOf("Centrata", "Numerata", "Citazione")) {
                    val (_, left, right, width) = lineOf(word)
                    assertTrue("$id, $word al centro: $left…$right di $width", left > 100f && abs(left - (width - right)) < 3f)
                }
                for (word in listOf("Destra", "Casella")) {
                    val (_, left, right, width) = lineOf(word)
                    assertTrue("$id, $word a destra: $left…$right di $width", left > 200f && width - right < 3f)
                }
                val (_, left, _, _) = lineOf("Sinistra")
                assertTrue("$id, Sinistra resta a sinistra: $left", left < 3f)
                // Nessuna riga vuota in più fra le righe allineate (le caselle hanno un campo loro).
                val rows = listOf("Centrata", "Destra", "Sinistra", "Numerata").map { lineOf(it)[0] }
                assertEquals("$id: righe una sotto l'altra", rows.indices.map { rows[0] + it }, rows)
            }
        }
    }

    @Test
    fun theRightClickMenuAlignsTheLineAndEnterKeepsIt() {
        page("menu", FULL_LINE_OFF, listOf(Triple(BlockType.PARAGRAPH, "Prima", null), Triple(BlockType.PARAGRAPH, "Seconda", null)))
        open("menu") {
            val (field, layout) = fieldWith("Prima")
            val at = layout.getBoundingBox(layout.layoutInput.text.text.indexOf("Prima") + 2).center + field.topLeft
            click(at)
            click(at, secondary = true)
            shot("text_align_menu")
            mouse(PointerEventType.Move, label("Align").center)
            frames(8)
            click(label("Center").center)
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && alignOf("menu0") != "CENTER") Thread.sleep(50)
            frames(10)
            assertEquals("CENTER", alignOf("menu0"))
            assertEquals(null, alignOf("menu1"))
            val (_, left, right, width) = lineOf("Prima")
            assertTrue("Prima al centro: $left…$right di $width", left > 100f && abs(left - (width - right)) < 3f)

            // In fondo a "Prima", Invio e una lettera: la riga nuova è al centro anche lei.
            val (field2, layout2) = fieldWith("Prima")
            val shown = layout2.layoutInput.text.text
            click(layout2.getBoundingBox(shown.indexOf("Prima") + 4).centerRight + field2.topLeft)
            key(Key.MoveEnd)
            key(Key.Enter)
            type('Z')
            frames(20)
            val blocks = runBlocking { db.blockDao().getBlocksForPageOnce("menu").sortedBy { it.orderIndex } }
            assertEquals(3, blocks.size)
            assertEquals("la riga nuova: ${blocks[1].attrsJson}", "CENTER", blocks[1].attrs.align)
            assertEquals(null, blocks[2].attrs.align)
            shot("text_align_enter")
        }
    }

    /** Il menu dei sei puntini (lo stesso del telefono): "Align" › "Align right", col segno su quello di adesso. */
    @Test
    fun theBlockMenuAlignsTheLine() {
        page("sheet", FULL_LINE_OFF, listOf(Triple(BlockType.QUOTE, "Citazione", "CENTER")))
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        viewModel.load("sheet")
        var closed = false
        val scene = runBlocking(Dispatchers.Main) {
            ImageComposeScene(width = 600, height = 900, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context) {
                    NotionLocalTheme {
                        val blocks by viewModel.blocks.collectAsState()
                        if (!closed && blocks.isNotEmpty()) {
                            BlockActionsHost(
                                blockId = "sheet0", blocks = blocks, viewModel = viewModel, factory = factory,
                                imageStore = PageImageStore(context), onTurnInto = { _, _ -> }, onNavigateToDatabase = {},
                                onDismiss = { closed = true }
                            )
                        }
                    }
                }
            }
        }
        val screen = Screen(scene)
        try {
            with(screen) {
                frames(30)
                click(label("Align").center)
                frames(10)
                shot("text_align_sheet")
                click(label("Align right").center)
                val end = System.currentTimeMillis() + 5_000
                while (System.currentTimeMillis() < end && alignOf("sheet0") != "RIGHT") Thread.sleep(50)
                assertEquals("RIGHT", alignOf("sheet0"))
                assertTrue("il menu si chiude", closed)
            }
        } finally {
            screen.onWindowThread { scene.close() }
        }
    }
}
