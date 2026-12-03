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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

/**
 * **La prima colonna ferma coi titoli inclinati** (03/12/2026, trovato dall'utente con le foto): scorrendo la tabella
 * di lato, nel margine a sinistra della colonna ferma non si vede più niente delle colonne che le passano sotto.
 * Le foto in `build/desktop-screenshots` mostrano anche i titoli e il "+".
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopFrozenDiagonalTest {
    private val dir: File = Files.createTempDirectory("pageflow-frozen").toFile()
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
                id = "db", title = "Chores", isDatabase = true, isSimpleDatabase = true, databaseLayout = DatabaseLayout.TABLE,
                nameColumnTitle = "Day", freezeFirstColumn = true, columnWidths = """{"__name__":60}""",
                paragraphJson = PageParagraph.encode(PageParagraph(diagonalHeaders = true))
            )
        )
        listOf("Work", "Finger nails", "Toe nails", "Floor", "Bathroom", "Kitchen", "Windows", "Laundry").forEachIndexed { i, name ->
            rows.addColumn(DatabaseColumnEntity(id = "c$i", pageId = "db", name = name, type = ColumnType.CHECKBOX, orderIndex = i))
        }
        (1..6).forEach { rows.addRow(DatabaseRowEntity(id = "r$it", pageId = "db", title = "$it", orderIndex = it)) }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun nothingShowsLeftOfTheFrozenColumn() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 420, height = 520, density = Density(1f)) {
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
            Thread.sleep(20)
        }
        fun nodes(): List<Pair<String, Rect>> = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
                (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text)?.let { it to node.boundsInRoot }
            }
        }
        fun shot(): Bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
        fun save(bitmap: Bitmap, name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", name).writeBytes(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        try {
            frames(40)
            save(shot(), "frozen_diagonal_start.png")
            val one = nodes().lastOrNull { it.first == "1" }?.second ?: throw AssertionError("manca la riga 1: ${nodes().map { it.first }}")
            // All'altezza del testo delle righe: le linee fra una riga e l'altra vanno fino in fondo, come sempre.
            val rowBands = (1..6).map { n -> nodes().lastOrNull { it.first == "$n" }?.second ?: throw AssertionError("manca la riga $n") }
            // Il margine a sinistra della colonna ferma (le caselle per scegliere le righe, larghe 26), lontano dal mouse.
            val gutterLeft = (one.left - 12 - 26 + 3).toInt()
            val gutterRight = (one.left - 12 - 3).toInt()
            onWindowThread { scene.sendPointerEvent(PointerEventType.Move, Offset(400f, 510f), type = PointerType.Mouse) }
            val background = shot().getColor(gutterLeft, (one.top - 4).toInt())
            var worst = 0
            var worstShot: Bitmap? = null
            // Di lato a piccoli passi: ogni colonna di caselle passa sotto la colonna ferma e il suo margine.
            repeat(30) { step ->
                onWindowThread {
                    scene.sendPointerEvent(PointerEventType.Scroll, Offset(250f, one.center.y), scrollDelta = Offset(1f, 0f), type = PointerType.Mouse)
                }
                frames(3)
                val image = shot()
                var marks = 0
                for (band in rowBands) for (x in gutterLeft..gutterRight) for (y in (band.top + 1).toInt()..(band.bottom - 1).toInt()) {
                    val c = image.getColor(x, y)
                    val diff = abs((c shr 16 and 0xFF) - (background shr 16 and 0xFF)) +
                        abs((c shr 8 and 0xFF) - (background shr 8 and 0xFF)) + abs((c and 0xFF) - (background and 0xFF))
                    if (diff > 40) marks++
                }
                if (marks > worst) {
                    worst = marks
                    worstShot = image
                }
                if (step == 12) save(image, "frozen_diagonal_scrolled.png")
            }
            worstShot?.let { save(it, "frozen_diagonal_worst.png") }
            // La colonna ferma è rimasta al suo posto, e il margine alla sua sinistra è vuoto.
            val oneAfter = nodes().lastOrNull { it.first == "1" }?.second
            assertTrue("la colonna ferma si è spostata: $one → $oneAfter", oneAfter != null && abs(oneAfter.left - one.left) < 1f)
            assertTrue("nel margine a sinistra della colonna ferma si vedono $worst punti delle colonne scorse", worst == 0)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
