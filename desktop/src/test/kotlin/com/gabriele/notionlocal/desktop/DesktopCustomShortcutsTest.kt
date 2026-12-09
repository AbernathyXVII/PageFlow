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
import com.gabriele.notionlocal.ui.navigation.AppShortcuts
import com.gabriele.notionlocal.ui.navigation.SelectionShortcuts
import com.gabriele.notionlocal.ui.navigation.ShortcutCommand
import com.gabriele.notionlocal.ui.navigation.Shortcuts
import com.gabriele.notionlocal.ui.navigation.assignShortcut
import com.gabriele.notionlocal.ui.navigation.builtInShortcutsOf
import com.gabriele.notionlocal.ui.navigation.comboOf
import com.gabriele.notionlocal.ui.navigation.customShortcuts
import com.gabriele.notionlocal.ui.navigation.pasteModeOf
import com.gabriele.notionlocal.ui.navigation.removeShortcut
import com.gabriele.notionlocal.ui.screen.CustomShortcutsDialog
import com.gabriele.notionlocal.ui.screen.HANG_BREAK
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.PasteMode
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.FormatType
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Le scorciatoie scelte dall'utente e il "Turn into" di più righe** (26/11/2026, chiesto dall'utente: "una voce
 * chiamata Custom shortcut, dove posso aggiungere le shortcut come fa più o meno Word"; "vorrei anche che tutti i
 * blocchi selezionati ricevano modifiche tipo tutti bulleted, tutti numbered"; Ctrl+Maiusc+V).
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCustomShortcutsTest {
    private val dir: File = Files.createTempDirectory("pageflow-shortcuts").toFile()
    private val context = DesktopContext(dir)

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @Before
    fun setUp() {
        AppSettings.init(context)
        AppSettings.customShortcuts = emptyMap()
    }

    @After
    fun tearDown() {
        AppSettings.customShortcuts = emptyMap()
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun press(key: Key, ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false) =
        KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = ctrl, isAltPressed = alt, isShiftPressed = shift)

    /** I tasti scritti come si leggono, il comando che li prende, e la finestra che li fa prima di quelli di sempre. */
    @Test
    fun theKeysGoToTheirCommand() {
        assertEquals("Ctrl+Shift+K", comboOf(press(Key.K, ctrl = true, shift = true)))
        assertEquals("Alt+5", comboOf(press(Key.Five, alt = true)))
        assertEquals("F5", comboOf(press(Key.F5)))
        assertNull("una lettera da sola si scrive", comboOf(press(Key.K)))
        assertNull("anche con Maiusc", comboOf(press(Key.K, shift = true)))

        assignShortcut(ShortcutCommand.BOLD, "Ctrl+Shift+K")
        assignShortcut(ShortcutCommand.BULLETED_LIST, "Alt+5")
        assignShortcut(ShortcutCommand.NEW_TAB, "F5")
        val formats = mutableListOf<FormatType>()
        val types = mutableListOf<BlockType>()
        var tabs = 0
        val window = Shortcuts().apply {
            newTab = { tabs++ }
            selection += object : SelectionShortcuts {
                override fun format(type: FormatType): Boolean = formats.add(type)
                override fun resize(bigger: Boolean) = false
                override fun turnInto(type: BlockType): Boolean = types.add(type)
            }
        }
        assertTrue(window.windowKey(press(Key.K, ctrl = true, shift = true)))
        assertTrue(window.windowKey(press(Key.Five, alt = true)))
        assertTrue(window.windowKey(press(Key.F5)))
        assertEquals(listOf(FormatType.BOLD), formats)
        assertEquals(listOf(BlockType.BULLET_LIST_ITEM), types)
        assertEquals(1, tabs)

        // Gli stessi tasti a un altro comando: li perde quello di prima.
        assignShortcut(ShortcutCommand.ITALIC, "Ctrl+Shift+K")
        assertEquals(mapOf(ShortcutCommand.ITALIC to listOf("Ctrl+Shift+K"), ShortcutCommand.BULLETED_LIST to listOf("Alt+5"), ShortcutCommand.NEW_TAB to listOf("F5")), customShortcuts())
        removeShortcut(ShortcutCommand.NEW_TAB, "F5")
        assertFalse("tolta, F5 non fa più niente", window.windowKey(press(Key.F5)))

        // Ctrl+Maiusc+V incolla con la formattazione della destinazione; dato a un altro incolla, fa quello.
        assertEquals(PasteMode.MATCH_DESTINATION, pasteModeOf(press(Key.V, ctrl = true, shift = true)))
        assertNull(pasteModeOf(press(Key.V, ctrl = true)))
        assignShortcut(ShortcutCommand.PASTE_TEXT_ONLY, "Ctrl+Shift+V")
        assertEquals(PasteMode.TEXT_ONLY, pasteModeOf(press(Key.V, ctrl = true, shift = true)))
        assertFalse("l'incolla lo fa il campo, non la finestra", window.windowKey(press(Key.V, ctrl = true, shift = true)))

        // Mentre la finestra delle impostazioni aspetta i tasti, non succede niente.
        window.capturing = true
        assertFalse(window.windowKey(press(Key.Five, alt = true)))
        assertEquals(1, types.size)

        // Restano dopo aver chiuso e riaperto l'app.
        AppSettings.init(context)
        assertEquals(listOf("Alt+5"), customShortcuts()[ShortcutCommand.BULLETED_LIST])
    }

    /**
     * Più righe selezionate: la scorciatoia di "Bulleted list" e "Turn into" del clic destro le cambiano tutte, non
     * solo quella col cursore.
     */
    @Test
    fun turnIntoChangesAllTheSelectedLines() {
        runBlocking {
            val repo = PageRepository(AppDatabase.getInstance(context))
            repo.createPage(PageEntity(id = "p", title = "P"))
            listOf("uno", "due", "tre").forEachIndexed { i, text ->
                repo.saveBlock(BlockEntity(id = "b$i", pageId = "p", type = BlockType.PARAGRAPH, textJson = """[{"text":"$text"}]""", orderIndex = i))
            }
        }
        assignShortcut(ShortcutCommand.BULLETED_LIST, "Alt+5")
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            PageEditorScreen(
                                pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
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
        fun key(k: Key, shift: Boolean = false) {
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isShiftPressed = shift))
                scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isShiftPressed = shift))
            }
            frames(5)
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
            frames(6)
        }
        fun node(label: String): Rect = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.lastOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } == label ||
                    node.config.getOrNull(SemanticsProperties.EditableText)?.text?.split('\n', HANG_BREAK)?.any { line -> line.trimStart { !it.isLetterOrDigit() } == label } == true
            }?.boundsInRoot
        } ?: throw AssertionError("manca \"$label\"")
        fun types() = runBlocking { AppDatabase.getInstance(context).blockDao().getBlocksForPageOnce("p").sortedBy { it.orderIndex }.map { it.type } }
        fun waitTypes(what: String, wanted: List<BlockType>) {
            val end = System.currentTimeMillis() + 5_000
            while (System.currentTimeMillis() < end && types() != wanted) Thread.sleep(50)
            frames(6)
            assertEquals(what, wanted, types())
        }
        try {
            frames(40)
            // Il testo da "uno" alla "d" di "due" (Maiusc+giù sul PC passerebbe ai blocchi interi): Alt+5, come la
            // manda la finestra, fa elenco puntato tutte e due le righe.
            fun selectTwoLines() {
                val run = node("uno")
                click(Offset(run.left + 30f, run.top + 10f))
                key(Key.MoveHome)
                key(Key.MoveEnd, shift = true)
                key(Key.DirectionRight, shift = true)
                key(Key.DirectionRight, shift = true)
            }
            selectTwoLines()
            onWindowThread { AppShortcuts.windowKey(KeyEvent(Key.Five, KeyEventType.KeyDown, isAltPressed = true)) }
            waitTypes("le due righe selezionate", listOf(BlockType.BULLET_LIST_ITEM, BlockType.BULLET_LIST_ITEM, BlockType.PARAGRAPH))

            // Il clic destro dentro la selezione, "Turn into" › "Numbered list": anche "due", che non ha il cursore.
            selectTwoLines()
            val first = node("uno")
            click(Offset(first.left + 30f, first.top + 10f), secondary = true)
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "turninto_menu.png").writeBytes(
                org.jetbrains.skia.Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            val turnInto = node("Turn into")
            mouse(PointerEventType.Move, turnInto.center)
            frames(8)
            click(node("Numbered list").center)
            waitTypes("Turn into su tutte e due", listOf(BlockType.NUMBERED_LIST_ITEM, BlockType.NUMBERED_LIST_ITEM, BlockType.PARAGRAPH))
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "turninto_many.png").writeBytes(
                org.jetbrains.skia.Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /** "Custom shortcuts": il + di "Bold", i tasti premuti, "Assign"; la × li toglie. */
    @Test
    fun theSettingsWindowAssignsTheKeys() {
        // I tasti di sempre di un comando valgono finché l'utente non li dà a un altro (09/12/2026).
        assertEquals(listOf("Ctrl+B"), builtInShortcutsOf(ShortcutCommand.BOLD))
        assignShortcut(ShortcutCommand.UNDERLINE, "Ctrl+B")
        assertEquals(emptyList<String>(), builtInShortcutsOf(ShortcutCommand.BOLD))
        removeShortcut(ShortcutCommand.UNDERLINE, "Ctrl+B")
        assignShortcut(ShortcutCommand.ITALIC, "Ctrl+Shift+K")
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 800, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context) {
                    NotionLocalTheme { CustomShortcutsDialog(onDismiss = {}) }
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
        fun click(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(6)
        }
        try {
            frames(20)
            val bold = nodes().first { it.first == "Bold" }.second
            // **Le scorciatoie di sempre nella lista** (09/12/2026, trovato dall'utente: la finestra diceva che i tasti
            // erano già usati, ma nella lista non si vedevano): Ctrl+B accanto a Bold, e Ctrl+Z fra quelle che non si cambiano.
            val usual = nodes().single { it.first == "Ctrl+B" }.second
            assertTrue("Ctrl+B accanto a Bold", kotlin.math.abs(usual.center.y - bold.center.y) < 12f)
            assertTrue("anche Ctrl+Z: ${nodes().map { it.first }}", nodes().any { it.first == "Ctrl+Z" })
            val plus = nodes().filter { it.first == "Add shortcut" }.minBy { kotlin.math.abs(it.second.center.y - bold.center.y) }.second
            click(plus.center)
            frames(8)
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(Key.K, KeyEventType.KeyDown, isCtrlPressed = true, isShiftPressed = true))
                scene.sendKeyEvent(KeyEvent(Key.K, KeyEventType.KeyUp, isCtrlPressed = true, isShiftPressed = true))
            }
            frames(6)
            val labels = nodes().map { it.first }
            assertTrue("i tasti premuti: $labels", "Ctrl+Shift+K" in labels)
            assertTrue("e di chi erano: $labels", labels.any { it == "Currently assigned to: Italic" })
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "shortcuts_capture.png").writeBytes(
                org.jetbrains.skia.Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            click(nodes().last { it.first == "Assign" }.second.center)
            frames(6)
            assertEquals(mapOf(ShortcutCommand.BOLD to listOf("Ctrl+Shift+K")), customShortcuts())
            val chip = nodes().single { it.first == "Ctrl+Shift+K" }.second
            assertTrue("accanto a Bold", kotlin.math.abs(chip.center.y - bold.center.y) < 12f)
            File("build/desktop-screenshots", "shortcuts_list.png").writeBytes(
                org.jetbrains.skia.Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            click(chip.center)
            assertEquals(emptyMap<ShortcutCommand, List<String>>(), customShortcuts())
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
