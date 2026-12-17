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
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.InkStrokeEntity
import com.gabriele.notionlocal.data.entity.InkTool
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.ink.InkPoint
import com.gabriele.notionlocal.data.ink.encodeInkPoints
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
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **La vista come sul telefono, sul PC** (17/12/2026, chiesto dall'utente, al contrario di quella come sul PC del
 * telefono): il tratto disegnato sul telefono, su una pagina larga 400, nella vista normale del PC non si vede; il
 * pulsante col telefono apre la pagina larga 400 al centro, con le misure del telefono (righe dei database alte 44
 * invece di 32), col tratto del telefono e senza quello del PC (largo 1200, che lì uscirebbe dalla pagina); il
 * pulsante di nuovo torna alla vista del PC.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopPhoneViewTest {
    private val dir: File = Files.createTempDirectory("pageflow-phoneview").toFile()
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

    private fun stroke(id: String, color: Long, xs: IntRange, y: Float, pageWidth: Float) = InkStrokeEntity(
        id = id, pageId = "p", anchor = "t", tool = InkTool.MARKER, color = color, width = 6f,
        points = encodeInkPoints(xs.step(20).map { InkPoint(it.toFloat(), y) }),
        lineBlockId = "t", lineOffset = 0f, pageWidth = pageWidth
    )

    /** Le x dei pixel di quel colore (rosso o verde pieno). */
    private fun Bitmap.xsOf(red: Boolean): List<Int> {
        val xs = ArrayList<Int>()
        for (y in 0 until height) for (x in 0 until width) {
            val c = getColor(x, y)
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            if (b < 60 && (if (red) r > 200 && g < 60 else g > 200 && r < 60)) xs += x
        }
        return xs
    }

    @Test
    fun theDrawingOfThePhoneShowsInThePhoneView() {
        AppSettings.init(context)
        runBlocking {
            val db = AppDatabase.getInstance(context)
            db.pageDao().insert(PageEntity(id = "p", title = "Schizzi"))
            db.blockDao().insert(BlockEntity(id = "t", pageId = "p", textJson = """[{"text":"Una riga di testo"}]""", orderIndex = 0))
            db.pageDao().insert(PageEntity(id = "db", parentId = "p", title = "Spesa", isDatabase = true))
            listOf("Alfa", "Beta", "Gamma").forEachIndexed { i, name -> db.databaseDao().insertRow(DatabaseRowEntity(id = "r$i", pageId = "db", title = name, orderIndex = i)) }
            db.blockDao().insert(BlockEntity(id = "d", pageId = "p", type = BlockType.DATABASE_LINK, linkedPageId = "db", orderIndex = 1))
            db.inkDao().insertAll(
                listOf(
                    // Sul telefono, su una pagina larga 400: verde, da 20 a 300.
                    stroke("tel", 0xFF00FF00, 20..300, 12f, 400f),
                    // Sul PC, su una pagina larga 1200: rosso.
                    stroke("pc", 0xFFFF0000, 20..1100, 30f, 1200f)
                )
            )
        }
        val factory = ViewModelFactory(context)
        val viewModel = factory.create(PageEditorViewModel::class, CreationExtras.Empty)
        val owner = ScreenOwner()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 1300, height = 800, density = Density(1f)) {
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
        fun node(label: String): Rect? = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.firstOrNull { node ->
                (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")) == label
            }?.boundsInRoot
        }
        fun rowGap(): Float = node("Beta")!!.top - node("Alfa")!!.top
        fun shot(name: String): Bitmap {
            val bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "$name.png").writeBytes(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            return bitmap
        }
        fun click(at: Offset) {
            onWindowThread {
                scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), button = PointerButton.Primary)
            }
            frames(8)
        }
        try {
            frames(40)
            // Vista del PC: il tratto del telefono non c'è, quello del PC sì; righe alte 32.
            val pc = shot("phoneview_1_pc")
            assertTrue("niente verde", pc.xsOf(red = false).isEmpty())
            assertTrue("il rosso c'è", pc.xsOf(red = true).isNotEmpty())
            assertEquals(32f, rowGap(), 1.5f)

            // Come sul telefono: la pagina larga 400 al centro (da 450 a 850), il verde dentro, niente rosso, righe da 44.
            click(assertNotNullAnd(node("View as on phone"), "manca il pulsante col telefono").center)
            val phone = shot("phoneview_2_phone")
            val green = phone.xsOf(red = false)
            assertTrue("il verde c'è", green.isNotEmpty())
            assertTrue("il verde nella pagina al centro: ${green.min()}..${green.max()}", green.min() >= 450 && green.max() <= 850)
            assertTrue("niente rosso", phone.xsOf(red = true).isEmpty())
            assertEquals(44f, rowGap(), 1.5f)

            // Il pulsante di nuovo: la vista del PC. (Esc fa lo stesso, ma lo passa al "indietro" solo la finestra vera.)
            click(assertNotNullAnd(node("Back to PC view"), "manca il pulsante per tornare").center)
            assertTrue("niente verde", shot("phoneview_3_back").xsOf(red = false).isEmpty())
            assertEquals(32f, rowGap(), 1.5f)
        } finally {
            onWindowThread { scene.close() }
        }
    }

    private fun <T : Any> assertNotNullAnd(value: T?, message: String): T = value ?: throw AssertionError(message)
}
