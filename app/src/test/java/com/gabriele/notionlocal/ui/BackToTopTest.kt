package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.screen.BACK_TO_TOP_TAG
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * **"Back" quando si è scesi molto** (27/10/2026, chiesto dall'utente): in
 * una pagina lunga, scendendo col dito compare in basso "Back" con la
 * freccia in su; salendo a mano se ne va; toccandolo si torna in cima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class BackToTopTest {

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
            db.pageDao().insert(PageEntity(id = "p", title = "Pagina lunga"))
            repeat(150) { i ->
                db.blockDao().insert(BlockEntity(pageId = "p", textJson = """[{"text":"Riga $i"}]""", orderIndex = i))
            }
        }
    }

    @After
    fun tearDown() {
        // Prima la schermata (e i suoi ViewModel), poi il database: vedi CellSpoilerTest.
        compose.activityRule.scenario.close()
        AppDatabase.resetForTests()
    }

    private fun backShown() = compose.onAllNodesWithTag(BACK_TO_TOP_TAG).fetchSemanticsNodes().isNotEmpty()

    private fun drag(up: Boolean) {
        compose.onRoot().performTouchInput { if (up) swipeUp() else swipeDown() }
        compose.waitForIdle()
    }

    private fun openPage() {
        val factory = ViewModelFactory(context)
        compose.setContent {
            NotionLocalTheme {
                PageEditorScreen(pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {}, onNavigateToPage = {}, onNavigateToDatabase = {})
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Riga 0", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Trascina di [dy] px e si ferma prima di alzare il dito: la pagina si sposta di tanto, senza slancio. */
    private fun dragWithoutFling(dy: Float) {
        compose.onRoot().performTouchInput {
            down(Offset(centerX, if (dy < 0) bottom - 40f else top + 40f))
            repeat(20) { moveBy(Offset(0f, dy / 20), delayMillis = 16) }
            advanceEventTime(300)
            up()
        }
        compose.waitForIdle()
    }

    /**
     * **A ogni scorrimento, anche di poco e anche in cima, e via dopo un secondo fermi** (30/11/2026, chiesto
     * dall'utente): all'apertura non c'è; un saltino in giù dalla cima lo fa vedere, fermi per un secondo se ne
     * va, salendo torna.
     */
    @Test
    fun backShowsWhileScrollingEvenAtTheTopAndGoesAfterASecond() {
        openPage()
        compose.mainClock.advanceTimeBy(1_500)
        assert(!backShown()) { "all'apertura non deve vedersi" }

        // Un saltino in giù, appena sotto la cima.
        dragWithoutFling(-150f)
        compose.waitUntil(5_000) { backShown() }

        // Fermi per più di un secondo, se ne va.
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        assert(!backShown()) { "dopo un secondo fermi deve sparire" }

        // Salendo (verso la cima) torna.
        dragWithoutFling(100f)
        compose.waitUntil(5_000) { backShown() }
    }

    @Test
    fun theBackGoesToTheTop() {
        openPage()
        repeat(4) { drag(up = true) }
        compose.waitUntil(5_000) { backShown() }
        compose.onNodeWithTag(BACK_TO_TOP_TAG).performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Riga 0", substring = true).fetchSemanticsNodes().isNotEmpty() && !backShown()
        }
    }
}
