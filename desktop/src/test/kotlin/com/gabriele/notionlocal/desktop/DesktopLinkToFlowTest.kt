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
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.repository.copyLink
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
 * **"Link to" dal menu della riga** (01/12/2026): clic destro sulla riga, "Link to", il database, le proprietà
 * (la data del calendario dalla data, proposta), "Link": la copia è nel calendario.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopLinkToFlowTest {
    private val dir: File = Files.createTempDirectory("pageflow-linkflow").toFile()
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
        pages.createPage(PageEntity(id = "pulizia", title = "Turni", isDatabase = true, isSimpleDatabase = true, databaseLayout = DatabaseLayout.TABLE))
        pages.createPage(
            PageEntity(id = "cal", title = "Calendario", isDatabase = true, isSimpleDatabase = true, databaseLayout = DatabaseLayout.CALENDAR, calendarDateColumnId = "date")
        )
        pages.addViewToSidebar("pulizia")
        pages.addViewToSidebar("cal")
        rows.addColumn(DatabaseColumnEntity(id = "quando", pageId = "pulizia", name = "Quando", type = ColumnType.DATE, orderIndex = 0))
        rows.addColumn(DatabaseColumnEntity(id = "date", pageId = "cal", name = "Date", type = ColumnType.DATE, orderIndex = 0))
        rows.addRow(DatabaseRowEntity(id = "r1", pageId = "pulizia", title = "Organico", orderIndex = 0))
        rows.setCellValue("r1", "quando", "1794870000000")
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun linkToFromTheRowMenu() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            DatabaseViewScreen(
                                pageId = "pulizia", factory = factory, onBack = {}, onOpenRowPage = {}, onOpenSearch = {},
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
        fun nodes(): List<Pair<String, Rect>> = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
                (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(""))?.let { it to node.boundsInRoot }
            }
        }
        fun waitFor(label: String): Rect {
            val end = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < end) {
                nodes().lastOrNull { it.first == label }?.let { return it.second }
                frames(2)
            }
            throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")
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
        fun shot(name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        }
        try {
            frames(40)
            click(waitFor("Organico").center, secondary = true)
            click(waitFor("Link to").center)
            frames(10)
            shot("linkto_picker")
            click(waitFor("Calendario").center)
            waitFor("Link to “Calendario”")
            shot("linkto_properties")
            click(waitFor("Link").center)
            val end = System.currentTimeMillis() + 5_000
            fun copies() = runBlocking { db.databaseDao().getRowsForPageOnce("cal") }
            while (System.currentTimeMillis() < end && copies().isEmpty()) Thread.sleep(50)
            val copy = copies().single()
            assertEquals("Organico", copy.title)
            assertEquals("la data dalla data, proposta", "1794870000000", runBlocking { db.databaseDao().getCell(copy.id, "date")?.value })
            val link = runBlocking { db.databaseDao().getColumnsForPageOnce("cal") }.single { it.copyLink() != null }
            assertEquals("r1", runBlocking { db.databaseDao().getCell(copy.id, link.id)?.value })
            frames(10)
            shot("linkto_done")
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
