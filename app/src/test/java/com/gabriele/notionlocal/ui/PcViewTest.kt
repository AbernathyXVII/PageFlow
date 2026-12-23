package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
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
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * **La vista come sul PC** (16/12/2026, chiesto dall'utente): sul telefono i tratti disegnati sul PC, su una pagina
 * larga 1200, non si vedono nella vista normale; il pulsante in alto apre la pagina com'è sul PC (righe dei database
 * alte 32 invece di 44), larga 1200 e rimpicciolita a un terzo, col tratto del PC e, come sul PC, senza quello del
 * telefono (dal 17/12/2026); due dita ingrandiscono; ritoccato il
 * pulsante si torna alla vista del telefono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PcViewTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun stroke(id: String, color: Long, xs: IntRange, y: Float, pageWidth: Float) = InkStrokeEntity(
        id = id, pageId = "p", anchor = "t", tool = InkTool.MARKER, color = color, width = 6f,
        points = encodeInkPoints(xs.step(20).map { InkPoint(it.toFloat(), y) }),
        lineBlockId = "t", lineOffset = 0f, pageWidth = pageWidth
    )

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        AppDatabase.resetForTests()
        context.getDatabasePath("notion_local.db").delete()
        val db = AppDatabase.getInstance(context)
        db.withTransaction {
            db.pageDao().insert(PageEntity(id = "p", title = "Schizzi"))
            db.blockDao().insert(BlockEntity(id = "t", pageId = "p", textJson = """[{"text":"Una riga di testo"}]""", orderIndex = 0))
            db.pageDao().insert(PageEntity(id = "db", parentId = "p", title = "Spesa", isDatabase = true))
            listOf("Alfa", "Beta", "Gamma").forEachIndexed { i, name -> db.databaseDao().insertRow(DatabaseRowEntity(id = "r$i", pageId = "db", title = name, orderIndex = i)) }
            db.blockDao().insert(BlockEntity(id = "d", pageId = "p", type = BlockType.DATABASE_LINK, linkedPageId = "db", orderIndex = 1))
            // Sotto, una pagina lunga: si scorre anche ingrandendo.
            repeat(80) { i -> db.blockDao().insert(BlockEntity(id = "x$i", pageId = "p", textJson = """[{"text":"Riga $i"}]""", orderIndex = 2 + i)) }
            db.inkDao().insertAll(
                listOf(
                    // Sul PC, su una pagina larga 1200: rossa, da 20 a 1100.
                    stroke("pc", 0xFFFF0000, 20..1100, 12f, 1200f),
                    // Sul telefono: verde.
                    stroke("tel", 0xFF00FF00, 20..300, 30f, 400f)
                )
            )
        }
    }

    @After
    fun tearDown() {
        // Prima la schermata (e i suoi ViewModel), poi il database: vedi CellSpoilerTest.
        compose.activityRule.scenario.close()
        AppDatabase.resetForTests()
    }

    private fun shot(name: String): Bitmap {
        compose.waitForIdle()
        val content = compose.activity.window.decorView.rootView
        val bitmap = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
        content.draw(android.graphics.Canvas(bitmap))
        val dir = File("build/pcview-screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    /** Le x dei pixel di quel colore (rosso o verde pieno). */
    private fun Bitmap.xsOf(red: Boolean): List<Int> {
        val xs = ArrayList<Int>()
        for (y in 0 until height) for (x in 0 until width) {
            val c = getPixel(x, y)
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            if (b < 60 && (if (red) r > 200 && g < 60 else g > 200 && r < 60)) xs += x
        }
        return xs
    }

    private fun rowGap(): Float {
        // Dove comincia la scritta, anche se è fuori dallo schermo di lato.
        val alfa = compose.onNodeWithText("Alfa").fetchSemanticsNode().positionInRoot
        val beta = compose.onNodeWithText("Beta").fetchSemanticsNode().positionInRoot
        return beta.y - alfa.y
    }

    @Test
    fun theDrawingOfThePcShowsInThePcView() {
        val factory = ViewModelFactory(context)
        compose.setContent {
            NotionLocalTheme {
                PageEditorScreen(pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {}, onNavigateToPage = {}, onNavigateToDatabase = {})
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Beta").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("View as on PC").fetchSemanticsNodes().isNotEmpty() }

        // Vista del telefono: il tratto del PC non c'è, quello del telefono sì; righe alte 44.
        val phone = shot("1_phone")
        assertTrue("niente rosso", phone.xsOf(red = true).isEmpty())
        assertTrue("il verde c'è", phone.xsOf(red = false).isNotEmpty())
        assertEquals(44f, rowGap(), 1.5f)

        // Come sul PC: la pagina larga 1200 in 400, il tratto rosso intero (da 20/3 a 1100/3), righe alte 32/3.
        compose.onNodeWithContentDescription("View as on PC").performClick()
        compose.waitForIdle()
        val pc = shot("2_pc")
        val red = pc.xsOf(red = true)
        assertTrue("il rosso c'è", red.isNotEmpty())
        assertTrue("il rosso intero, rimpicciolito: ${red.min()}..${red.max()}", red.min() in 3..12 && red.max() in 362..375)
        // Come sul PC, il tratto del telefono (sulla pagina stretta) lì non si vede.
        assertTrue("niente verde", pc.xsOf(red = false).isEmpty())
        assertEquals(32f / 3f, rowGap(), 1.5f)

        // Due dita che si allontanano sopra "Beta": più grande, e "Beta" resta sotto le dita.
        // Le dita a metà schermo, all'altezza di "Beta" (che sta tutta a sinistra).
        val beta = Offset(200f, compose.onNodeWithText("Beta").fetchSemanticsNode().boundsInRoot.center.y)
        val betaTop = compose.onNodeWithText("Beta").fetchSemanticsNode().positionInRoot.y
        compose.onRoot().performTouchInput {
            pinch(beta + Offset(-40f, 0f), beta + Offset(-100f, 0f), beta + Offset(40f, 0f), beta + Offset(100f, 0f), durationMillis = 300)
        }
        compose.waitForIdle()
        shot("3_zoomed")
        assertTrue("ingrandita: ${rowGap()}", rowGap() > 32f / 3f + 5f)
        // La riga di "Beta" (alta 32 per 2,5) resta all'altezza delle dita.
        val after = compose.onNodeWithText("Beta").fetchSemanticsNode().positionInRoot.y
        assertEquals("Beta sotto le dita", betaTop, after, 40f)

        // Di nuovo il pulsante: la vista del telefono, senza il rosso.
        compose.onNodeWithContentDescription("Back to phone view").performClick()
        compose.waitForIdle()
        assertTrue("niente rosso", shot("4_back").xsOf(red = true).isEmpty())
        assertEquals(44f, rowGap(), 1.5f)
    }
}
