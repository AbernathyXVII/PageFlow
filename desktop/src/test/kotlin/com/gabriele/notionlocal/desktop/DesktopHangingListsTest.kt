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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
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
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.FULL_LINE_OFF
import com.gabriele.notionlocal.data.entity.PageEntity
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

/**
 * **Con "Page line" le righe a capo di una voce partono sotto la sua prima lettera** (07/12/2026, chiesto
 * dall'utente: "il testo che va a capo fai sì che sia al di sotto della primissima lettera dopo il 1.").
 * Le voci numerate, puntate e le caselle rientrano; un paragrafo no; nessuna riga vuota in più; e
 * scrivendo e andando a capo in una voce il testo resta tutto.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopHangingListsTest {
    private val dir: File = Files.createTempDirectory("pageflow-hanging").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    private val texts = linkedMapOf(
        "n1" to (BlockType.NUMBERED_LIST_ITEM to "Numerata " + "alfa ".repeat(40).trim()),
        "n2" to (BlockType.NUMBERED_LIST_ITEM to "Seconda " + "zeta ".repeat(40).trim()),
        "b1" to (BlockType.BULLET_LIST_ITEM to "Puntata " + "beta ".repeat(40).trim()),
        "p1" to (BlockType.PARAGRAPH to "Normale " + "delta ".repeat(40).trim()),
        "e1" to (BlockType.PARAGRAPH to ""),
        "c1" to (BlockType.CHECKBOX to "Casella " + "gamma ".repeat(40).trim())
    )

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        db = AppDatabase.getInstance(context)
        val repo = PageRepository(db)
        repo.createPage(PageEntity(id = "elenchi", title = "E", fullLineMode = FULL_LINE_OFF))
        texts.entries.forEachIndexed { index, (id, entry) ->
            repo.saveBlock(BlockEntity(id = id, pageId = "elenchi", type = entry.first, textJson = """[{"text":"${entry.second}"}]""", orderIndex = index))
        }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    @Test
    fun wrappedLinesOfAnItemStartUnderItsFirstLetter() {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 900, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "elenchi", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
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
        /** Il campo che mostra [word], col suo testo misurato. */
        fun fieldWith(word: String): Pair<SemanticsNode, TextLayoutResult> = onWindowThread {
            val nodes = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
            val node = nodes.first { it.config.getOrNull(SemanticsProperties.EditableText)?.text?.contains(word) == true }
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            node to layouts.single()
        }
        /** Dove comincia [word] e dove la riga sotto, nel campo: la x di tutte e due. */
        fun firstAndWrapped(word: String): Pair<Float, Float> {
            val (_, layout) = fieldWith(word)
            val text = layout.layoutInput.text.text
            val start = text.indexOf(word)
            val line = layout.getLineForOffset(start)
            assertTrue("\"$word\" va a capo", layout.lineCount > line + 1 && layout.getLineForOffset(start + 200) > line)
            return layout.getBoundingBox(start).left to layout.getBoundingBox(layout.getLineStart(line + 1)).left
        }
        fun saved(): Map<String, Pair<BlockType, String>> = runBlocking {
            db.blockDao().getBlocksForPageOnce("elenchi").sortedBy { it.orderIndex }.associate { block ->
                block.id to (block.type to Regex("\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(block.textJson).joinToString("") { it.groupValues[1] })
            }
        }
        fun type(char: Char) {
            onWindowThread {
                val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, char)
                scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = awt))
            }
            frames(8)
        }
        fun click(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(15)
        }
        try {
            frames(40)
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "hanging_lists.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            for (word in listOf("Numerata", "Seconda", "Puntata", "Casella")) {
                val (first, wrapped) = firstAndWrapped(word)
                assertTrue("$word: la riga a capo a $wrapped, la prima lettera a $first", abs(first - wrapped) < 1.5f && first > 10f)
            }
            val (first, wrapped) = firstAndWrapped("Normale")
            assertTrue("il paragrafo resta com'era: $first $wrapped", abs(first - wrapped) < 1.5f && wrapped < 5f)
            // Nessuna riga vuota in più: la voce dopo comincia sulla riga dopo l'ultima di quella prima.
            val (_, layout) = fieldWith("Numerata")
            val shown = layout.layoutInput.text.text
            val lastOfFirst = layout.getLineForOffset(shown.lastIndexOf("alfa"))
            assertEquals(lastOfFirst + 1, layout.getLineForOffset(shown.indexOf("Seconda")))
            assertEquals(saved(), texts.mapValues { it.value })

            // Si scrive nella prima voce, poi Invio e un'altra lettera: il testo resta tutto.
            val (node, _) = fieldWith("Numerata")
            click(layout.getBoundingBox(shown.indexOf("Numerata") + 3).center + node.boundsInRoot.topLeft)
            type('X')
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            }
            frames(10)
            type('Y')
            frames(20)
            val after = saved()
            assertEquals("una voce in più: $after", texts.size + 1, after.size)
            val numbered = after.values.filter { it.first == BlockType.NUMBERED_LIST_ITEM }.map { it.second }
            assertEquals("tre voci numerate: $after", 3, numbered.size)
            assertEquals(texts.getValue("n1").second, (numbered[0] + numbered[1]).replace("X", "").replace("Y", ""))
            assertEquals(texts.getValue("n2").second, numbered[2])
            for (id in listOf("b1", "p1", "e1", "c1")) assertEquals(id, texts.getValue(id), after.getValue(id))
            // E dopo aver scritto le righe a capo rientrano ancora.
            val (first2, wrapped2) = firstAndWrapped("Seconda")
            assertTrue("dopo aver scritto: $first2 $wrapped2", abs(first2 - wrapped2) < 1.5f && first2 > 10f)

            // Un clic a destra della fine di una voce mette il cursore in fondo a lei, non all'inizio di quella sotto.
            val (node3, layout3) = fieldWith("Seconda")
            val line3 = layout3.getLineForOffset(layout3.layoutInput.text.text.lastIndexOf("zeta"))
            val x3 = layout3.getLineRight(line3) + 40f
            assertTrue("c'è posto a destra della voce", x3 < node3.boundsInRoot.width - 5f)
            click(node3.boundsInRoot.topLeft + Offset(x3, (layout3.getLineTop(line3) + layout3.getLineBottom(line3)) / 2f))
            type('W')
            assertEquals(texts.getValue("n2").second + "W", saved().getValue("n2").second)
            assertEquals(texts.getValue("b1"), saved().getValue("b1"))
            File("build/desktop-screenshots", "hanging_lists_typed.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
