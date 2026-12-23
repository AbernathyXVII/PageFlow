package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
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

/**
 * **I disegni di prima della v0.156.41** (08/12/2026): non sapevano su che riga stavano né quanto era larga la
 * pagina. Aprendo la pagina sul telefono l'editor lo scrive: il tratto in cima va sulla prima riga, quello più in
 * basso su una riga più giù, e la larghezza è quella dello schermo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class InkLineFillTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val group = (0 until 6).joinToString(",") { "r$it" }

    private fun stroke(id: String, y: Float) = InkStrokeEntity(
        id = id, pageId = "p", anchor = group, tool = InkTool.PEN, color = 0xFF000000, width = 2f,
        points = encodeInkPoints(listOf(InkPoint(30f, y), InkPoint(200f, y)))
    )

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        AppDatabase.resetForTests()
        context.getDatabasePath("notion_local.db").delete()
        val db = AppDatabase.getInstance(context)
        db.withTransaction {
            db.pageDao().insert(PageEntity(id = "p", title = "Schizzi"))
            repeat(6) { i -> db.blockDao().insert(BlockEntity(id = "r$i", pageId = "p", textJson = """[{"text":"Riga $i"}]""", orderIndex = i)) }
            db.inkDao().insertAll(listOf(stroke("alto", 4f), stroke("basso", 130f)))
        }
    }

    @After
    fun tearDown() {
        // Prima la schermata (e i suoi ViewModel), poi il database: vedi CellSpoilerTest.
        compose.activityRule.scenario.close()
        AppDatabase.resetForTests()
    }

    private fun saved() = runBlocking { AppDatabase.getInstance(context).inkDao().getForPageOnce("p").associateBy { it.id } }

    @Test
    fun oldDrawingsLearnTheirLineWhenThePageOpens() {
        val factory = ViewModelFactory(context)
        compose.setContent {
            NotionLocalTheme {
                PageEditorScreen(pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {}, onNavigateToPage = {}, onNavigateToDatabase = {})
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Riga 0", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) {
            compose.mainClock.advanceTimeBy(500)
            saved().values.all { it.pageWidth != null }
        }
        val strokes = saved()
        val high = strokes.getValue("alto")
        val low = strokes.getValue("basso")
        assertEquals("r0", high.lineBlockId)
        // La prima riga sta pochi dp sotto la cima della voce (lo spazio sopra il testo).
        assertTrue("scarto della prima riga: ${high.lineOffset}", high.lineOffset!! in 0f..10f)
        assertTrue("larghezza: ${high.pageWidth}", high.pageWidth!! in 300f..400f)
        assertTrue("più in basso: ${low.lineBlockId} a ${low.lineOffset}", low.lineBlockId != "r0" && low.lineOffset!! in 1f..130f)
    }
}
