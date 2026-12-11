package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
import com.gabriele.notionlocal.ui.screen.onRightClick
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Il clic destro sul titolo di una proprietà** (dal 11/12/2026, chiesto dall'utente: «come su Notion, se clicco
 * con il sinistro o con il destro su una proprietà devono venire fuori le stesse opzioni»): apre il suo menu, anche
 * su Name.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopPropertyRightClickTest {
    private val dir: File = Files.createTempDirectory("pageflow-property-rightclick").toFile()
    private val context = DesktopContext(dir)

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        val db = AppDatabase.getInstance(context)
        val repo = PageRepository(db)
        repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        repo.createPage(PageEntity(id = "db", title = "Liste", isDatabase = true, databaseLayout = DatabaseLayout.TABLE))
        db.databaseDao().insertColumn(DatabaseColumnEntity(id = "nota", pageId = "db", name = "Nota", type = ColumnType.TEXT, orderIndex = 0))
        db.databaseDao().insertRow(DatabaseRowEntity(id = "r", pageId = "db", title = "Scuola", orderIndex = 0))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    private fun rightClickOpensTheMenu(header: String) {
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
        fun nodes(): List<Pair<String, Rect>> = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.let { it to node.boundsInRoot }
            }
        }
        fun node(label: String): Rect = nodes().lastOrNull { it.first == label }?.second ?: throw AssertionError("manca \"$label\": ${nodes().map { it.first }}")
        fun mouse(type: PointerEventType, at: Offset, secondary: Boolean) = onWindowThread {
            scene.sendPointerEvent(
                type, at, type = PointerType.Mouse,
                buttons = if (type == PointerEventType.Press) PointerButtons(isPrimaryPressed = !secondary, isSecondaryPressed = secondary) else PointerButtons(),
                button = if (type == PointerEventType.Move) null else if (secondary) PointerButton.Secondary else PointerButton.Primary
            )
        }
        try {
            frames(40)
            val at = node(header).center
            assertTrue("il menu c'è già", nodes().none { it.first == "Change type" })
            mouse(PointerEventType.Move, at, secondary = false)
            mouse(PointerEventType.Press, at, secondary = true)
            mouse(PointerEventType.Release, at, secondary = true)
            frames(10)
            assertTrue("$header: il clic destro non apre il menu della proprietà: ${nodes().map { it.first }}", nodes().any { it.first == "Change type" })
        } finally {
            onWindowThread { scene.close() }
        }
    }

    @Test
    fun onAProperty() = rightClickOpensTheMenu("Nota")

    @Test
    fun onName() = rightClickOpensTheMenu("Name")

    /**
     * **La luce del clic destro** (11/12/2026, trovato dall'utente nel collaudo: col sinistro la cella "si illumina",
     * col destro no): il clic destro passa dalla stessa fonte dei tocchi del `clickable`, premuto e lasciato.
     */
    @Test
    fun theRightClickLightsUpLikeTheLeftOne() {
        val source = MutableInteractionSource()
        val seen = mutableListOf<String>()
        var opened = 0
        val scene = onWindowThread {
            ImageComposeScene(width = 100, height = 100, density = Density(1f)) {
                LaunchedEffect(source) { source.interactions.collect { seen += it::class.simpleName.orEmpty() } }
                Box(Modifier.fillMaxSize().onRightClick(source) { opened++ })
            }
        }
        try {
            onWindowThread { scene.render() }
            onWindowThread {
                val at = Offset(50f, 50f)
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isSecondaryPressed = true), button = PointerButton.Secondary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Secondary)
                scene.render()
            }
            Thread.sleep(100)
            onWindowThread { scene.render() }
            assertEquals(1, opened)
            assertEquals(listOf("Press", "Release"), seen)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
