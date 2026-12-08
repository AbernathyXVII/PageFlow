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
        fun line(id: String, json: String, type: BlockType = BlockType.PARAGRAPH, parent: String? = null, at: Int = order++) =
            BlockEntity(id = id, pageId = "m", parentBlockId = parent, type = type, textJson = json, orderIndex = at, isExpanded = true)
        val title = """[{"text":"Capitolo","size":29,"color":"#FF0000"}]"""
        repo.saveBlock(line("s", """[{"text":"Capitolo due","link":"note://block/h"}]"""))
        repo.saveBlock(line("st", """[{"text":"Nel toggle","link":"note://block/ht"}]"""))
        repo.saveBlock(line("sc", """[{"text":"Nelle colonne","link":"note://block/hc"}]"""))
        repo.saveBlock(line("sx", """[{"text":"Nel toggle chiuso","link":"note://block/hx"}]"""))
        repeat(40) { repo.saveBlock(line("a$it", """[{"text":"Riga sopra $it"}]""")) }
        repo.saveBlock(line("div", "[]", BlockType.DIVIDER))
        repo.saveBlock(line("h", title))
        repeat(40) { repo.saveBlock(line("b$it", """[{"text":"Riga sotto $it"}]""")) }
        // Un toggle aperto con un titolo dentro, poi le colonne con un titolo in quella di sinistra.
        repo.saveBlock(line("tg", """[{"text":"Toggle"}]""", BlockType.TOGGLE))
        repeat(21) { i -> repo.saveBlock(if (i == 10) line("ht", title, parent = "tg", at = i) else line("t$i", """[{"text":"Nel toggle $i"}]""", parent = "tg", at = i)) }
        repeat(40) { repo.saveBlock(line("e$it", """[{"text":"Riga in mezzo $it"}]""")) }
        repo.saveBlock(line("cols", "[]", BlockType.COLUMN_LIST))
        repo.saveBlock(line("c1", "[]", BlockType.COLUMN, parent = "cols", at = 0))
        repo.saveBlock(line("c2", "[]", BlockType.COLUMN, parent = "cols", at = 1))
        repeat(21) { i ->
            repo.saveBlock(if (i == 10) line("hc", title, parent = "c1", at = i) else line("l$i", """[{"text":"Sinistra $i"}]""", parent = "c1", at = i))
            repo.saveBlock(line("r$i", """[{"text":"Destra $i"}]""", parent = "c2", at = i))
        }
        repeat(40) { repo.saveBlock(line("f$it", """[{"text":"Riga in fondo $it"}]""")) }
        // Un toggle chiuso, rosso lui: la riga dentro non si vede, la pagina si ferma sul toggle.
        repo.saveBlock(line("tx", title, BlockType.TOGGLE).copy(isExpanded = false))
        repo.saveBlock(line("hx", """[{"text":"Dentro il chiuso"}]""", parent = "tx", at = 0))
        repeat(40) { repo.saveBlock(line("g$it", """[{"text":"Riga dopo $it"}]""")) }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun theTitleArrivesWithoutAJump() = jumpWithoutAJolt(0, "contents_jump")

    /** Lo stesso dentro un toggle aperto e nelle colonne (8/12/2026, chiesto dall'utente). */
    @Test
    fun theTitleInAToggleArrivesWithoutAJump() = jumpWithoutAJolt(1, "contents_jump_toggle")

    @Test
    fun theTitleInAColumnArrivesWithoutAJump() = jumpWithoutAJolt(2, "contents_jump_columns")

    @Test
    fun aClosedToggleArrivesWithoutAJump() = jumpWithoutAJolt(3, "contents_jump_closed")

    /** Clic sulla voce [entry] del sommario: da quando si vede, il titolo rosso sta fermo, col margine sopra. */
    private fun jumpWithoutAJolt(entry: Int, name: String) {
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
            save(start, "${name}_start")
            assertEquals("il titolo è più in basso", null, titleTop(start))
            // La voce del sommario: la prima riga con del testo sotto il titolo della pagina.
            fun ink(c: Int) = maxOf((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF) > 120
            val rows = (60 until 300).filter { y -> (40 until 800).any { x -> ink(start.getColor(x, y)) } }
            val bands = ArrayList<IntRange>()
            for (y in rows) {
                val last = bands.lastOrNull()
                if (last != null && y <= last.last + 3) bands[bands.lastIndex] = last.first..y else bands += y..y
            }
            assertTrue("righe: $bands", bands.size >= 3 + entry)
            val linkRow = bands[2 + entry]
            val y = (linkRow.first + linkRow.last) / 2
            val xs = (40 until 800).filter { x -> ink(start.getColor(x, y)) }
            val at = Offset((xs.first() + xs.last()) / 2f, y.toFloat())
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            // Fotogramma per fotogramma: da quando si vede, il titolo sta fermo.
            val tops = (0 until 30).map { i -> shot().also { if (i < 8) save(it, "${name}_$i") }.let { titleTop(it) } }
            val seen = tops.dropWhile { it == null }
            assertTrue("il titolo non è arrivato: $tops", seen.isNotEmpty())
            // Un pixel lo può spostare l'illuminazione che arriva (tinge il rosso del bordo delle lettere); lo scatto era di decine.
            assertTrue("il titolo si è mosso dopo essere comparso: $tops", seen.maxOf { it!! } - seen.minOf { it!! } <= 1)
            // Lo stesso posto dentro e fuori da toggle e colonne: sotto la barra, col margine.
            assertTrue("il titolo ha il margine sopra: $tops", seen.first()!! in 100..112)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
