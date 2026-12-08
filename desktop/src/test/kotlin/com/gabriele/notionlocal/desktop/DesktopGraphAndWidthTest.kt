package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.PageParagraph
import com.gabriele.notionlocal.data.entity.pageLink
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
import com.gabriele.notionlocal.ui.screen.PageGraphView
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **"Full width" dei database e la vista a grafo** (08/12/2026, chiesti dall'utente): un database aperto a tutta
 * pagina con "Full width" spento sta in una colonna al centro, come le pagine; la vista a grafo disegna le pagine che
 * si richiamano, con quella da cui si apre colorata.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopGraphAndWidthTest {
    private val dir: File = Files.createTempDirectory("pageflow-graph").toFile()
    private val context = DesktopContext(dir)
    private lateinit var pages: PageRepository

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        val db = AppDatabase.getInstance(context)
        pages = PageRepository(db)
        pages.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        pages.createPage(PageEntity(id = "db", title = "Tasks", isDatabase = true, paragraphJson = PageParagraph.encode(PageParagraph(fullWidth = false))))
        DatabaseRepository(db).addRow(DatabaseRowEntity(id = "r1", pageId = "db", title = "First row", orderIndex = 0))
        // Il grafo: "Viaggio" richiama tre pagine, "Diario" una di quelle; "Sola" nessuna.
        for ((id, title) in listOf("viaggio" to "Viaggio", "hotel" to "Hotel", "treno" to "Treno", "museo" to "Museo", "diario" to "Diario", "sola" to "Sola")) {
            pages.createPage(PageEntity(id = id, title = title))
        }
        fun mention(id: String) = """[{"text":"vedi "},{"text":"$id","link":"${pageLink(id)}"}]"""
        listOf("hotel", "treno", "museo").forEachIndexed { i, target ->
            pages.saveBlock(BlockEntity(id = "v$i", pageId = "viaggio", type = BlockType.PARAGRAPH, textJson = mention(target), orderIndex = i))
        }
        pages.saveBlock(BlockEntity(id = "d0", pageId = "diario", type = BlockType.PAGE_MENTION, attrsJson = BlockAttrs.encode(BlockAttrs(pageId = "hotel")), orderIndex = 0))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    /** [content] disegnato in 1400×800 dopo che si è assestato, salvato come [name]. */
    private fun shot(name: String, content: @Composable () -> Unit): Bitmap {
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 1400, height = 800, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme { Box(Modifier.fillMaxSize()) { content() } }
                }
            }
        }
        try {
            var time = 0L
            repeat(120) {
                onWindowThread { scene.render(time) }
                time += 100_000_000L
                Thread.sleep(25)
            }
            val bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            return bitmap
        } finally {
            onWindowThread { scene.close() }
        }
    }

    private fun bright(c: Int) = ((c shr 16) and 0xFF) > 200 && ((c shr 8) and 0xFF) > 200 && (c and 0xFF) > 200

    /** Dove comincia il testo chiaro (il nome del database) sotto la barra in alto. */
    private fun textStart(bitmap: Bitmap): Int =
        (0 until 1400).first { x -> (60 until 300).any { y -> bright(bitmap.getColor(x, y)) } }

    @Test
    fun aDatabaseWithoutFullWidthSitsInTheMiddle() {
        val factory = ViewModelFactory(context)
        val screen = @Composable {
            DatabaseViewScreen(pageId = "db", factory = factory, onBack = {}, onOpenRowPage = {}, onOpenSearch = {}, onOpenUpdates = {}, onOpenPage = {}, onOpenDatabase = {})
        }
        val centered = textStart(shot("database_centered", screen))
        runBlocking { pages.updatePageParagraph("db") { it.copy(fullWidth = null) } }
        val wide = textStart(shot("database_full_width", screen))
        // Al centro: (1400 - 637 - 2×16) / 2 ≈ 365 dal bordo; largo: i 66 di sempre.
        assertTrue("al centro comincia a $centered", centered in 340..420)
        assertTrue("largo comincia a $wide", wide < 140)
    }

    @Test
    fun theGraphDrawsTheLinkedPages() {
        val bitmap = shot("graph_view") { PageGraphView(pages = pages, highlightId = "hotel", onOpen = {}, onDismiss = {}) }
        // La pagina colorata e le sue vicine: punti blu (il colore principale del tema).
        fun blue(c: Int) = (c and 0xFF) > 150 && ((c shr 16) and 0xFF) < 120
        val bluePixels = (0 until 1400 step 2).sumOf { x -> (60 until 800 step 2).count { y -> blue(bitmap.getColor(x, y)) } }
        assertTrue("punti colorati: $bluePixels", bluePixels > 40)
    }
}
