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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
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
import com.gabriele.notionlocal.data.entity.DatabaseCellEntity
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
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
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Le celle scelte con Ctrl + clic** (11/12/2026, chiesto dall'utente: come in Esplora file, un clic su una e poi,
 * più giù, Ctrl + clic su un'altra sceglie tutte quelle in mezzo): in una tabella 3 × 2, clic su "a1" e Ctrl + clic
 * su "b2" scelgono le quattro celle fra le due; Canc le svuota, e la terza riga resta com'era.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCellRangeTest {
    private val dir: File = Files.createTempDirectory("pageflow-cellrange").toFile()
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
        val repo = PageRepository(db)
        repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        repo.createPage(PageEntity(id = "db", title = "Celle", isDatabase = true, databaseLayout = DatabaseLayout.TABLE))
        db.databaseDao().insertColumn(DatabaseColumnEntity(id = "a", pageId = "db", name = "A", type = ColumnType.TEXT, orderIndex = 0))
        db.databaseDao().insertColumn(DatabaseColumnEntity(id = "b", pageId = "db", name = "B", type = ColumnType.TEXT, orderIndex = 1))
        for (i in 1..3) {
            db.databaseDao().insertRow(DatabaseRowEntity(id = "r$i", pageId = "db", title = "Riga $i", orderIndex = i))
            db.databaseDao().insertCell(DatabaseCellEntity(rowId = "r$i", columnId = "a", value = "a$i"))
            db.databaseDao().insertCell(DatabaseCellEntity(rowId = "r$i", columnId = "b", value = "b$i"))
        }
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private fun values(): Map<String, String> = runBlocking {
        (1..3).flatMap { db.databaseDao().getCellsForRowOnce("r$it") }.associate { "${it.rowId}:${it.columnId}" to it.value }
    }

    @Test
    fun ctrlClickChoosesTheCellsInBetween() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 600, density = Density(1f)) {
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
        fun node(label: String): Rect = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.lastOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } == label
            }?.boundsInRoot
        } ?: throw AssertionError("manca \"$label\"")
        fun click(at: Offset, ctrl: Boolean) {
            val keys = PointerKeyboardModifiers(isCtrlPressed = ctrl)
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse, keyboardModifiers = keys)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), keyboardModifiers = keys, button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), keyboardModifiers = keys, button = PointerButton.Primary)
            }
            frames(6)
        }
        try {
            frames(40)
            click(node("a1").center, ctrl = false)
            click(node("b2").center, ctrl = true)
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "cell_range.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(Key.Delete, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.Delete, KeyEventType.KeyUp))
            }
            frames(5)
            val expected = mapOf("r1:a" to "", "r1:b" to "", "r2:a" to "", "r2:b" to "", "r3:a" to "a3", "r3:b" to "b3")
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && values() != expected) Thread.sleep(50)
            assertEquals(expected, values())
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
