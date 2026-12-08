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
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Il salto dal sommario a un titolo grande, senza scatti** (8/12/2026, trovato dall'utente: "mi fa
 * uno scattino prima verso l'alto e poi verso il basso"). Il titolo stava all'inizio di un gruppo di
 * righe di testo: la pagina lo mostrava prima attaccato in cima e, due fotogrammi dopo, col margine.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopContentsJumpTest {
    private val dir: File = Files.createTempDirectory("pageflow-contentsjump").toFile()
    private val context = DesktopContext(dir)

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        val repo = PageRepository(AppDatabase.getInstance(context))
        repo.createPage(PageEntity(id = "m", title = "M"))
        var order = 0
        fun line(id: String, json: String, type: BlockType = BlockType.PARAGRAPH) =
            BlockEntity(id = id, pageId = "m", type = type, textJson = json, orderIndex = order++)
        repo.saveBlock(line("s", """[{"text":"Capitolo due","link":"note://block/h"}]"""))
        repeat(40) { repo.saveBlock(line("a$it", """[{"text":"Riga sopra $it"}]""")) }
        repo.saveBlock(line("div", "[]", BlockType.DIVIDER))
        repo.saveBlock(line("h", """[{"text":"Capitolo due","size":29,"color":"#FF0000"}]"""))
        repeat(40) { repo.saveBlock(line("b$it", """[{"text":"Riga sotto $it"}]""")) }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun theTitleArrivesWithoutAJump() {
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "m", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                                onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
        var time = 0L
        fun shot(): Bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }.also {
            time += 16_000_000L
            Thread.sleep(25)
        }
        fun save(bitmap: Bitmap, name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        fun red(c: Int) = ((c shr 16) and 0xFF) > 180 && ((c shr 8) and 0xFF) < 90 && (c and 0xFF) < 90
        /** Dove comincia il titolo rosso, dall'alto; null se non si vede. */
        fun titleTop(bitmap: Bitmap): Int? = (0 until bitmap.height).firstOrNull { y -> (0 until 800).count { x -> red(bitmap.getColor(x, y)) } > 3 }
        try {
            repeat(60) { shot() }
            val start = shot()
            save(start, "contents_jump_start")
            assertEquals("il titolo è più in basso", null, titleTop(start))
            // La voce del sommario: la prima riga con del testo sotto il titolo della pagina.
            fun ink(c: Int) = maxOf((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF) > 120
            val rows = (60 until 300).filter { y -> (40 until 800).any { x -> ink(start.getColor(x, y)) } }
            val bands = ArrayList<IntRange>()
            for (y in rows) {
                val last = bands.lastOrNull()
                if (last != null && y <= last.last + 3) bands[bands.lastIndex] = last.first..y else bands += y..y
            }
            assertTrue("righe: $bands", bands.size >= 3)
            val linkRow = bands[2]
            val y = (linkRow.first + linkRow.last) / 2
            val xs = (40 until 800).filter { x -> ink(start.getColor(x, y)) }
            val at = Offset((xs.first() + xs.last()) / 2f, y.toFloat())
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            // Fotogramma per fotogramma: da quando si vede, il titolo sta fermo.
            val tops = (0 until 30).map { i -> shot().also { if (i < 8) save(it, "contents_jump_$i") }.let { titleTop(it) } }
            val seen = tops.dropWhile { it == null }
            assertTrue("il titolo non è arrivato: $tops", seen.isNotEmpty())
            assertEquals("il titolo si è mosso dopo essere comparso: $tops", 1, seen.toSet().size)
            assertTrue("il titolo ha il margine sopra: $tops", seen.first()!! > 40)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
