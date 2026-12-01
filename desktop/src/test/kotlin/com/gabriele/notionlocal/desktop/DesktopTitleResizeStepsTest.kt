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
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.ui.theme.nextFontSize
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Il corpo di un titolo cambiato a scatti, le righe intorno restano ferme** (01/12/2026, trovato dall'utente:
 * "continua ad esserci il bug che aumenta lo spacing tra i blocchi sopra ad un titolo al quale aumento il font
 * size"; lo spazio sotto il titolo "riaumentava e diminuiva subito"). Misurato fotogramma per fotogramma.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopTitleResizeStepsTest {
    private val dir: File = Files.createTempDirectory("pageflow-titlesteps").toFile()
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

    private fun page(titleJson: String, divider: Boolean = false, below: BlockType = BlockType.PARAGRAPH) = runBlocking {
        val repo = PageRepository(db)
        repo.createPage(PageEntity(id = "titolo", title = "Pagina"))
        val blocks = listOfNotNull(
            BlockType.PARAGRAPH to """[{"text":"Uno"}]""",
            BlockType.PARAGRAPH to """[{"text":"Due"}]""",
            if (divider) BlockType.DIVIDER to "[]" else null,
            BlockType.PARAGRAPH to titleJson,
            below to """[{"text":"Tre"}]""",
            below to """[{"text":"Quattro"}]"""
        )
        blocks.forEachIndexed { i, (type, json) ->
            repo.saveBlock(BlockEntity(id = "r$i", pageId = "titolo", type = type, textJson = json, orderIndex = i))
        }
    }

    /** Apre la pagina, seleziona il titolo e dà a [steps] i corpi uno dopo l'altro; le distanze sopra e sotto, a ogni fotogramma. */
    private fun run(name: String, steps: List<Int>, framesBetween: Int, fresh: Boolean = false, joinAtOnce: Boolean = false): List<String> {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 1000, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "titolo", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
        var time = 0L
        fun frame(): Bitmap {
            val bmp = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
            time += 16_000_000L
            Thread.sleep(16)
            return bmp
        }
        fun key(k: Key, shift: Boolean = false) {
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isShiftPressed = shift))
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isShiftPressed = shift))
            }
            repeat(6) { frame() }
        }
        fun bright(c: Int) = ((c shr 16) and 0xFF) > 140 && ((c shr 8) and 0xFF) > 140 && (c and 0xFF) > 140
        fun bands(bmp: Bitmap): List<IntRange> {
            val rows = (170 until 950).filter { y -> (60 until 600).any { x -> bright(bmp.getColor(x, y)) } }
            val out = ArrayList<IntRange>()
            for (y in rows) {
                val last = out.lastOrNull()
                if (last != null && y <= last.last + 1) out[out.lastIndex] = last.first..y else out += y..y
            }
            out.removeAll { it.last - it.first < 4 }
            return out
        }
        val problems = mutableListOf<String>()
        try {
            repeat(60) { frame() }
            val before = bands(frame())
            assertTrue("righe: $before", before.size == 5)
            val above = before[1].first - before[0].first
            val below = before[4].first - before[3].first
            val line = if (fresh) 1 else 2
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, Offset(300f, (before[line].first + before[line].last) / 2f), type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, Offset(300f, (before[line].first + before[line].last) / 2f), type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, Offset(300f, (before[line].first + before[line].last) / 2f), type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            repeat(10) { frame() }
            if (fresh) {
                // Una riga nuova sotto "Due", scritta e subito ingrandita: il database non l'ha ancora restituita.
                key(Key.MoveEnd)
                key(Key.Enter)
                for (ch in "Nuovo") {
                    onWindowThread {
                        val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, ch)
                        scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = ch.code, nativeEvent = awt))
                    }
                    frame()
                }
                key(Key.MoveHome, shift = true)
            } else {
                key(Key.MoveHome)
                key(Key.MoveEnd, shift = true)
            }
            val count = if (fresh) 6 else 5
            var n = 0
            fun check(label: String) {
                val now = bands(frame())
                n++
                if (now.size != count) {
                    problems += "$label f$n: ${now.size} righe"
                    return
                }
                val a = now[1].first - now[0].first
                val b = now[count - 1].first - now[count - 2].first
                if (a != above || b != below) problems += "$label f$n: sopra $a (era $above), sotto $b (era $below)"
            }
            for (size in steps) {
                onWindowThread {
                    viewModel.captureSelection()
                    viewModel.applySizeToCapturedSelection(size)
                    if (joinAtOnce) {
                        // Le righe sullo schermo riunite prima che il database restituisca il corpo nuovo, come in
                        // una pagina lunga: il titolo deve restare un pezzo a sé, e la riga sotto pure.
                        viewModel.keepVisibleTogether(listOf("r0", "r1", "r2", "r3", "r4"), "r2")
                        val starts = viewModel.chunkStartsOf(viewModel.blocks.value.filter { it.parentBlockId == null })
                        if ("r2" !in starts || "r3" !in starts) problems += "$size: il titolo è rientrato con le righe intorno (inizi ${starts.keys})"
                    }
                }
                repeat(framesBetween) { check("$size") }
            }
            repeat(60) { check("dopo") }
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(frame()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } finally {
            onWindowThread { scene.close() }
        }
        println("TITLESTEPS $name: ${problems.size} fotogrammi storti ${problems.take(12)}")
        return problems
    }

    private fun steps(from: Int, to: Int): List<Int> = generateSequence(nextFontSize(from, true)) { s -> nextFontSize(s, true).takeIf { it != s && it <= to } }.takeWhile { it <= to }.toList()

    @Test
    fun oneJumpFromNormal() {
        page("""[{"text":"Titolo"}]""")
        val problems = run("titlesteps_jump", listOf(32), 40)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun stepByStepLikeTheWheel() {
        page("""[{"text":"Titolo"}]""")
        val problems = run("titlesteps_wheel", steps(16, 40), 2)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun aTitleAfterADivider() {
        page("""[{"text":"Titolo"}]""", divider = true)
        val problems = run("titlesteps_divider", steps(16, 28), 2)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun aTitleAfterADividerAboveANumberedList() {
        page("""[{"text":"Titolo","size":20}]""", divider = true, below = BlockType.NUMBERED_LIST_ITEM)
        val problems = run("titlesteps_numbered", steps(20, 32), 2)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun aLineJustWrittenGrows() {
        page("""[{"text":"Titolo"}]""")
        val problems = run("titlesteps_fresh", steps(16, 24), 2, fresh = true)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun joinedBeforeTheSizeIsSaved() {
        page("""[{"text":"Titolo"}]""")
        val problems = run("titlesteps_join", steps(16, 24), 2, joinAtOnce = true)
        assertTrue(problems.joinToString("|"), problems.isEmpty())
    }

    @Test
    fun aBigTitleGrowsAgain() {
        page("""[{"text":"Titolo","size":32}]""")
        val problems = run("titlesteps_big", steps(32, 48), 3)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
