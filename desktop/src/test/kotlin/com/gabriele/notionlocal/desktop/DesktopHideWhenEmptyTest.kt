package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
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
import com.gabriele.notionlocal.data.entity.PageParagraph
import com.gabriele.notionlocal.data.entity.RelationConfig
import com.gabriele.notionlocal.data.entity.RollupCalc
import com.gabriele.notionlocal.data.entity.RollupConfig
import com.gabriele.notionlocal.data.entity.encodeRelationConfig
import com.gabriele.notionlocal.data.entity.encodeRollupConfig
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.RowPageProperties
import com.gabriele.notionlocal.ui.screen.propertyLooksEmpty
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **"Hide when empty"** (09/12/2026, chiesto dall'utente per un Diario con dentro sogni e settimane): nella pagina di
 * una riga le proprietà scelte, vuote, stanno sotto "N more properties"; il clic sul nome di una proprietà la sceglie.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopHideWhenEmptyTest {
    private val dir: File = Files.createTempDirectory("pageflow-hide-empty").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase

    private val mood = DatabaseColumnEntity(id = "mood", pageId = "db", name = "Mood", type = ColumnType.TEXT, orderIndex = 0)
    private val dream = DatabaseColumnEntity(id = "dream", pageId = "db", name = "Dream", type = ColumnType.TEXT, orderIndex = 1)
    private val done = DatabaseColumnEntity(id = "done", pageId = "db", name = "Done", type = ColumnType.CHECKBOX, orderIndex = 2)
    private val days = DatabaseColumnEntity(
        id = "days", pageId = "db", name = "Days", type = ColumnType.RELATION, orderIndex = 3,
        optionsJson = encodeRelationConfig(RelationConfig(database = "db"))
    )
    private val written = DatabaseColumnEntity(
        id = "written", pageId = "db", name = "Written", type = ColumnType.ROLLUP, orderIndex = 4,
        optionsJson = encodeRollupConfig(RollupConfig(relation = "days", calc = RollupCalc.COUNT_ALL))
    )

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
                id = "db", title = "Journal", isDatabase = true, databaseLayout = DatabaseLayout.TABLE,
                paragraphJson = PageParagraph.encode(PageParagraph(hideWhenEmpty = listOf("dream", "done", "written")))
            )
        )
        listOf(mood, dream, done, days, written).forEach { rows.addColumn(it) }
        pages.createPage(PageEntity(id = "p1", parentId = "db", title = "Monday", isRowPage = true))
        rows.addRow(DatabaseRowEntity(id = "r1", pageId = "db", title = "Monday", linkedPageId = "p1", orderIndex = 0))
        rows.setCellValue("r1", "mood", "Good")
        rows.setCellValue("r1", "done", "false")
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun emptyPropertiesWaitUnderMoreProperties() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 700, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        // Come nella pagina, che scorre: le proprietà hanno l'altezza che serve.
                        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            RowPageProperties(pageId = "p1", factory = factory, editable = true)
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
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.let { it to node.boundsInRoot }
            }
        }
        fun shown() = nodes().map { it.first }
        fun click(label: String) {
            val at = (nodes().lastOrNull { it.first == label }?.second ?: throw AssertionError("manca \"$label\": ${shown()}")).center
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(15)
        }
        fun hidden() = PageParagraph.parse(runBlocking { db.pageDao().getById("db") }!!.paragraphJson).hideWhenEmpty.orEmpty()
        try {
            frames(40)
            // La casella non spuntata e il Rollup senza righe collegate (che direbbe "0") contano come vuoti.
            assertTrue("le proprietà con un valore: ${shown()}", "Mood" in shown() && "Days" in shown())
            assertTrue("le vuote nascoste: ${shown()}", "Dream" !in shown() && "Done" !in shown() && "Written" !in shown())
            assertTrue("il conto: ${shown()}", "3 more properties" in shown())

            click("3 more properties")
            assertTrue("aperte: ${shown()}", "Dream" in shown() && "Done" in shown() && "Written" in shown())
            click("Hide empty properties")
            assertTrue("di nuovo nascoste: ${shown()}", "Dream" !in shown() && "3 more properties" in shown())

            // Il clic sul nome: "Hide when empty". Mood ha un valore, quindi resta.
            click("Mood")
            click("Hide when empty")
            frames(10)
            assertEquals(listOf("dream", "done", "written", "mood"), hidden())
            assertTrue("Mood col valore resta: ${shown()}", "Mood" in shown())
            // Di nuovo: non più.
            click("Mood")
            click("Hide when empty")
            frames(10)
            assertFalse("mood" in hidden())
        } finally {
            onWindowThread { scene.close() }
        }
    }

    @Test
    fun whatCountsAsEmpty() {
        val values = mapOf(("r" to "mood") to "Good", ("r" to "done") to "true", ("r" to "written") to "2", ("r" to "days") to "a|b")
        assertFalse(propertyLooksEmpty(mood, "r", values))
        assertTrue(propertyLooksEmpty(dream, "r", values))
        assertFalse(propertyLooksEmpty(done, "r", values))
        assertTrue(propertyLooksEmpty(done, "r", values + (("r" to "done") to "false")))
        assertFalse(propertyLooksEmpty(written, "r", values))
        assertTrue(propertyLooksEmpty(written, "r", values - ("r" to "days") + (("r" to "written") to "0")))
    }
}
