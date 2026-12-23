package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.FULL_LINE_OFF
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.screen.HANG_BREAK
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * **Un tocco a destra della fine di una voce rientrata** (07/12/2026, vedi `HangingLists`): con
 * "Page line" ogni voce è un paragrafo, e la fine di uno è l'inizio del seguente. Il tocco deve
 * mettere il cursore in fondo alla voce toccata, non all'inizio di quella sotto.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HangingTapUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        AppDatabase.resetForTests()
        context.getDatabasePath("notion_local.db").delete()
        val db = AppDatabase.getInstance(context)
        db.withTransaction {
            db.pageDao().insert(PageEntity(id = "p", title = "Prova", fullLineMode = FULL_LINE_OFF))
            db.blockDao().insert(BlockEntity(id = "n1", pageId = "p", type = BlockType.NUMBERED_LIST_ITEM, textJson = """[{"text":"Prima voce"}]""", orderIndex = 0))
            db.blockDao().insert(BlockEntity(id = "n2", pageId = "p", type = BlockType.NUMBERED_LIST_ITEM, textJson = """[{"text":"Seconda voce"}]""", orderIndex = 1))
        }
    }

    @After
    fun tearDown() {
        // Prima la schermata (e i suoi ViewModel), poi il database: vedi CellSpoilerTest.
        compose.activityRule.scenario.close()
        AppDatabase.resetForTests()
    }

    private fun stored() = runBlocking {
        AppDatabase.getInstance(context).blockDao().getBlocksForPageOnce("p").sortedBy { it.orderIndex }.map { it.textJson }
    }

    private fun settle() {
        repeat(10) {
            compose.mainClock.advanceTimeBy(200)
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            compose.waitForIdle()
        }
    }

    @Test
    fun aTapPastTheEndOfAnItemTypesAtItsEnd() {
        val factory = ViewModelFactory(context)
        compose.setContent {
            NotionLocalTheme {
                PageEditorScreen(pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {}, onNavigateToPage = {}, onNavigateToDatabase = {})
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Prima voce", substring = true).fetchSemanticsNodes().isNotEmpty() }
        settle()
        val field = compose.onNode(hasSetTextAction() and hasText("Prima voce", substring = true))
        val layouts = mutableListOf<TextLayoutResult>()
        field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val shown = layout.layoutInput.text.text
        assertTrue("le voci sono rientrate: $shown", HANG_BREAK in shown)
        val line = layout.getLineForOffset(shown.indexOf("Prima"))
        field.performTouchInput { click(Offset(layout.getLineRight(line) + 60f, (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f)) }
        settle()
        field.performTextInput("W")
        settle()
        assertEquals(listOf("""[{"text":"Prima voceW"}]""", """[{"text":"Seconda voce"}]"""), stored())
    }
}
