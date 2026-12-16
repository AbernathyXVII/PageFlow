package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.navigation.LocalPeekControls
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
import com.gabriele.notionlocal.ui.screen.POST_IT_ICON_TAG
import com.gabriele.notionlocal.ui.screen.POST_IT_RESIZE_TAG
import com.gabriele.notionlocal.ui.screen.POST_IT_TAG
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.PostIt
import com.gabriele.notionlocal.ui.screen.parsePostIts
import com.gabriele.notionlocal.ui.screen.withNewPostIt
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.PageEditorViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **I post-it** (15/12/2026, chiesto dall'utente): "Add post-it" sotto "Add cover" nei tre puntini, il foglietto
 * giallo sopra la pagina o il database, il "–" che lo chiude in un'icona, il mouse sopra l'icona che lo riapre finché
 * resta lì, il clic che lo tiene aperto, la striscia in alto che lo sposta, il clic destro che lo elimina. Non nei peek.
 * Dal 15/12 anche il colore (clic destro) e la misura (la maniglia nell'angolo in basso a destra).
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopPostItTest {
    private val dir: File = Files.createTempDirectory("pageflow-postits").toFile()
    private val context = DesktopContext(dir)

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    /** Una finestra di 900 × 700 con [content], e i gesti del mouse per provarla. */
    private inner class Window(content: @Composable () -> Unit) {
        private val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 900, height = 700, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme { Box(Modifier.fillMaxSize()) { content() } }
                }
            }
        }
        private var time = 0L

        fun frames(count: Int) = repeat(count) {
            onWindowThread { scene.render(time) }
            time += 100_000_000L
            Thread.sleep(30)
        }

        private fun nodes() = onWindowThread { scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) } }

        fun node(label: String): Rect? = nodes().firstOrNull { node ->
            (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")) == label
        }?.boundsInRoot

        fun tagged(tag: String): Rect? = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }?.boundsInRoot

        fun move(at: Offset) {
            onWindowThread { scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse) }
            frames(4)
        }

        fun click(at: Offset, right: Boolean = false) {
            val buttons = if (right) PointerButtons(isSecondaryPressed = true) else PointerButtons(isPrimaryPressed = true)
            val button = if (right) PointerButton.Secondary else PointerButton.Primary
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = buttons, button = button)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = button)
            }
            frames(6)
        }

        fun drag(from: Offset, by: Offset) {
            val pressed = PointerButtons(isPrimaryPressed = true)
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, from, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, from, type = PointerType.Mouse, buttons = pressed, button = PointerButton.Primary)
            }
            frames(2)
            for (step in 1..10) {
                onWindowThread { scene.sendPointerEvent(PointerEventType.Move, from + by * (step / 10f), type = PointerType.Mouse, buttons = pressed) }
                frames(1)
            }
            onWindowThread { scene.sendPointerEvent(PointerEventType.Release, from + by, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary) }
            frames(6)
        }

        fun type(text: String) = text.forEach { char ->
            onWindowThread {
                val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, char)
                scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = awt))
            }
            frames(1)
        }

        fun shot(name: String) {
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(
                Image.makeFromBitmap(onWindowThread { Bitmap.makeFromImage(scene.render(time)) }).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
        }

        fun close() = onWindowThread { scene.close() }
    }

    private fun postIts(pageId: String) = runBlocking { parsePostIts(AppDatabase.getInstance(context).pageDao().getById(pageId)?.postItsJson) }

    /** Aspetta (al massimo 5 secondi) che i post-it salvati facciano quello che dice [done]. */
    private fun waitFor(pageId: String, done: (List<PostIt>) -> Boolean): List<PostIt> {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end && !done(postIts(pageId))) Thread.sleep(50)
        return postIts(pageId)
    }

    private fun pageScreen(peek: Boolean = false): Window {
        AppSettings.init(context)
        runBlocking {
            val repo = PageRepository(AppDatabase.getInstance(context))
            repo.createPage(PageEntity(id = "p", title = "Pagina"))
            repo.saveBlock(BlockEntity(id = "b", pageId = "p", textJson = """[{"text":"Una riga"}]""", orderIndex = 0))
        }
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        return Window {
            CompositionLocalProvider(LocalPeekControls provides if (peek) ({ }) else null) {
                PageEditorScreen(
                    pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {},
                    onNavigateToPage = {}, onNavigateToDatabase = {}, viewModel = viewModel
                )
            }
        }
    }

    @Test
    fun aPostItIsAddedClosedReopenedMovedAndDeleted() {
        val window = pageScreen()
        with(window) {
            try {
                frames(40)
                assertNull("niente post-it all'inizio", tagged(POST_IT_TAG))
                click(node("Page options")!!.center)
                frames(6)
                // Subito sotto "Add cover", sopra "Add a comment".
                val cover = node("Add cover")!!
                val add = node("Add post-it") ?: throw AssertionError("manca \"Add post-it\" nel menu")
                val comment = node("Add a comment")!!
                assertTrue("sotto Add cover", add.top > cover.top && add.top - cover.top < 60f)
                assertTrue("sopra Add a comment", comment.top > add.top)
                shot("postit_menu")
                click(add.center)
                frames(8)
                val note = tagged(POST_IT_TAG) ?: throw AssertionError("il post-it non c'è")
                assertEquals("in alto a destra", 900f - 12f, note.right, 2f)
                // Il cursore è già dentro: si scrive subito, e il testo si salva.
                type("Comprare il latte")
                val saved = waitFor("p") { it.singleOrNull()?.text == "Comprare il latte" }.single()
                assertTrue("aperto", saved.open)
                shot("postit_added")

                // Il "–" lo chiude in un'icona, lì dove stava il "–": col mouse ancora sopra resta icona.
                click(node("Close post-it")!!.center)
                assertEquals(false, waitFor("p") { !it.single().open }.single().open)
                assertNull("chiuso", tagged(POST_IT_TAG))
                val icon = tagged(POST_IT_ICON_TAG) ?: throw AssertionError("manca l'icona")
                assertEquals("l'icona nell'angolo in alto a destra del post-it", note.right, icon.right, 2f)
                shot("postit_icon")

                // Col mouse sopra si riapre; uscito il mouse, torna icona; e il post-it resta chiuso.
                move(Offset(450f, 650f))
                move(icon.center)
                assertNotNull("aperto col mouse sopra", tagged(POST_IT_TAG))
                assertNotNull("col suo testo", node("Comprare il latte"))
                shot("postit_hover")
                move(Offset(450f, 650f))
                assertNull("di nuovo icona", tagged(POST_IT_TAG))
                assertEquals(false, postIts("p").single().open)

                // Cliccata, l'icona lo riapre, e resta aperto anche col mouse fuori.
                click(icon.center)
                assertTrue(waitFor("p") { it.single().open }.single().open)
                move(Offset(450f, 650f))
                val open = tagged(POST_IT_TAG) ?: throw AssertionError("chiuso dopo il clic")

                // Trascinato dalla striscia in alto, resta dove lo si lascia (anche dopo averlo riletto dal database).
                drag(Offset(open.left + 40f, open.top + 10f), Offset(-300f, 200f))
                val moved = waitFor("p") { it.single().y > 0f }.single()
                assertTrue("più a sinistra", moved.x < 1f)
                frames(6)
                val after = tagged(POST_IT_TAG)!!
                assertEquals(open.left - 300f, after.left, 2f)
                assertEquals(open.top + 200f, after.top, 2f)
                shot("postit_moved")

                // Clic destro sulla striscia: "Delete post-it", poi la domanda (c'è del testo).
                click(Offset(after.left + 40f, after.top + 10f), right = true)
                click(node("Delete post-it")!!.center)
                click(node("Delete")!!.center)
                waitFor("p") { it.isEmpty() }
                assertNull("niente più post-it", runBlocking { AppDatabase.getInstance(context).pageDao().getById("p")?.postItsJson })
                frames(6)
                assertNull(tagged(POST_IT_TAG))
                assertNull(tagged(POST_IT_ICON_TAG))
            } finally {
                close()
            }
        }
    }

    /** Due "Add post-it" fanno due post-it, il secondo un po' più giù; uno vuoto si elimina senza domanda. */
    @Test
    fun twoPostItsAndAnEmptyOneGoesWithoutAsking() {
        val window = pageScreen()
        with(window) {
            try {
                frames(40)
                repeat(2) {
                    click(node("Page options")!!.center)
                    frames(4)
                    click(node("Add post-it")!!.center)
                    frames(6)
                }
                val two = waitFor("p") { it.size == 2 }
                assertEquals(2, two.size)
                assertTrue("il secondo più giù", two[1].y > two[0].y)
                val second = onWindowThread {
                    scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                        .filter { it.config.getOrNull(SemanticsProperties.TestTag) == POST_IT_TAG }.map { it.boundsInRoot }
                }.maxBy { it.top }
                click(Offset(second.left + 40f, second.top + 10f), right = true)
                click(node("Delete post-it")!!.center)
                assertEquals(1, waitFor("p") { it.size == 1 }.size)
                assertNull("nessuna domanda", node("Delete this post-it?"))
            } finally {
                close()
            }
        }
    }

    /** Nei peek niente post-it: né la voce nel menu, né quelli della pagina. */
    @Test
    fun notInAPeek() {
        val window = pageScreen(peek = true)
        runBlocking { PageRepository(AppDatabase.getInstance(context)).setPostIts("p", """[{"id":"n","text":"Nota"}]""") }
        with(window) {
            try {
                frames(40)
                assertNull("il post-it non c'è nel peek", tagged(POST_IT_TAG))
                click(node("Page options")!!.center)
                frames(6)
                assertNotNull(node("Add cover"))
                assertNull("niente \"Add post-it\"", node("Add post-it"))
            } finally {
                close()
            }
        }
    }

    /** Anche sopra un database, dai suoi tre puntini (dove non c'è "Add cover"). */
    @Test
    fun onADatabaseToo() {
        AppSettings.init(context)
        runBlocking {
            val repo = PageRepository(AppDatabase.getInstance(context))
            repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
            repo.createPage(PageEntity(id = "db", title = "Spesa", isDatabase = true))
        }
        val factory = ViewModelFactory(context)
        val window = Window {
            DatabaseViewScreen(
                pageId = "db", factory = factory, onBack = {}, onOpenRowPage = {}, onOpenSearch = {},
                onOpenUpdates = {}, onOpenPage = {}, onOpenDatabase = {}
            )
        }
        with(window) {
            try {
                frames(40)
                click(node("Page options")!!.center)
                frames(6)
                click((node("Add post-it") ?: throw AssertionError("manca \"Add post-it\" nel menu del database")).center)
                frames(8)
                assertNotNull("il post-it sopra il database", tagged(POST_IT_TAG))
                type("Da finire")
                assertEquals("Da finire", waitFor("db") { it.singleOrNull()?.text == "Da finire" }.single().text)
                shot("postit_database")
            } finally {
                close()
            }
        }
    }

    /** Il colore dal clic destro e la misura dalla maniglia nell'angolo: l'angolo in alto a sinistra resta fermo. */
    @Test
    fun colorFromTheMenuAndSizeFromTheGrip() {
        val window = pageScreen()
        with(window) {
            try {
                frames(40)
                click(node("Page options")!!.center)
                frames(6)
                click(node("Add post-it")!!.center)
                frames(8)
                type("Colori")
                waitFor("p") { it.singleOrNull()?.text == "Colori" }
                val note = tagged(POST_IT_TAG)!!

                // Clic destro sulla striscia: i sei colori sopra "Delete post-it".
                click(Offset(note.left + 40f, note.top + 10f), right = true)
                val label = node("Color") ?: throw AssertionError("manca \"Color\" nel menu")
                val pink = node("Pink") ?: throw AssertionError("manca il rosa")
                listOf("Yellow", "Green", "Blue", "Orange", "Purple").forEach { assertNotNull(it, node(it)) }
                assertTrue("sotto Color, sopra Delete", pink.top > label.top && node("Delete post-it")!!.top > pink.top)
                shot("postit_colors")
                click(pink.center)
                assertEquals("Pink", waitFor("p") { it.single().color == "Pink" }.single().color)
                assertNull("il menu si chiude", node("Delete post-it"))

                // Più stretto e più alto: sotto i 120 non va, e l'angolo in alto a sinistra resta dov'era.
                drag(tagged(POST_IT_RESIZE_TAG)!!.center, Offset(-150f, 150f))
                val small = waitFor("p") { it.single().w < 200f }.single()
                assertEquals(120f, small.w, 0.5f)
                assertEquals(350f, small.h, 0.5f)
                frames(6)
                val after = tagged(POST_IT_TAG)!!
                assertEquals(note.left, after.left, 2f)
                assertEquals(note.top, after.top, 2f)
                assertEquals(120f, after.width, 2f)
                assertEquals(350f, after.height, 2f)
                shot("postit_resized")

                // Allargato verso destra si ferma al bordo della finestra.
                drag(tagged(POST_IT_RESIZE_TAG)!!.center, Offset(300f, 0f))
                assertEquals(note.width, waitFor("p") { it.single().w > 120f }.single().w, 2f)
                frames(6)
                assertEquals(note.right, tagged(POST_IT_TAG)!!.right, 2f)

                // Chiuso, l'icona sta nell'angolo in alto a destra anche con la misura nuova.
                click(node("Close post-it")!!.center)
                waitFor("p") { !it.single().open }
                assertEquals(note.right, (tagged(POST_IT_ICON_TAG) ?: throw AssertionError("manca l'icona")).right, 2f)
                shot("postit_pink_icon")
            } finally {
                close()
            }
        }
    }

    @Test
    fun newPostItsStepDownAndBadJsonIsNone() {
        val one = withNewPostIt(emptyList(), "a")
        val two = withNewPostIt(one, "b")
        assertEquals(listOf(0f, 0.08f), two.map { it.y })
        assertTrue(two.all { it.open && it.x == 1f })
        assertEquals(emptyList<PostIt>(), parsePostIts("non è JSON"))
        assertEquals(emptyList<PostIt>(), parsePostIts(null))
        // Quelli della v0.159, senza misura né colore: gialli e di 200.
        val old = parsePostIts("""[{"id":"n","text":"Nota"}]""").single()
        assertEquals(listOf(200f, 200f), listOf(old.w, old.h))
        assertEquals("Yellow", old.color)
    }
}
