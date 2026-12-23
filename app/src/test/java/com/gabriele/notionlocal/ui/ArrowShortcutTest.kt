package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.withTypedArrow
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * **"->" e "<-" diventano una freccia** (15/12/2026, chiesto dall'utente, come su Notion): "-" e poi ">" fa "→",
 * "<" e poi "-" fa "←".
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class ArrowShortcutTest {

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
            db.pageDao().insert(PageEntity(id = "p", title = "Prova"))
            db.blockDao().insert(BlockEntity(pageId = "p", textJson = """[{"text":"Casa"}]""", orderIndex = 0))
        }
    }

    @After
    fun tearDown() {
        // Prima la schermata (e i suoi ViewModel), poi il database: vedi CellSpoilerTest.
        compose.activityRule.scenario.close()
        AppDatabase.resetForTests()
    }

    @Test
    fun onlyTheCharacterJustTypedMakesTheArrow() {
        fun typed(old: String, new: String, caret: Int = new.length) = TextFieldValue(new, TextRange(caret)).withTypedArrow(old)
        assertEquals(TextFieldValue("a →", TextRange(3)), typed("a -", "a ->"))
        assertEquals(TextFieldValue("a ←", TextRange(3)), typed("a <", "a <-"))
        // In mezzo al testo, col resto dopo.
        assertEquals(TextFieldValue("x→y", TextRange(2)), typed("x-y", "x->y", caret = 3))
        // Incollato, o scritto ">" prima del "-": resta com'è.
        assertEquals("a ->", typed("a ", "a ->").text)
        assertEquals("a ->", typed("a >", "a ->", caret = 3).text)
        assertEquals("=>", typed("=", "=>").text)
    }

    @Test
    fun typingTheArrowsInAPage() {
        val factory = ViewModelFactory(context)
        compose.setContent {
            NotionLocalTheme {
                PageEditorScreen(pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {}, onNavigateToPage = {}, onNavigateToDatabase = {})
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Casa", substring = true).fetchSemanticsNodes().isNotEmpty() }
        val field = compose.onNode(hasSetTextAction() and hasText("Casa", substring = true))
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        compose.waitForIdle()
        // In fondo (il testo del campo comincia con l'a-capo nascosto); un carattere alla volta, come dalla tastiera.
        field.performTextInputSelection(TextRange(1 + "Casa".length))
        for (key in listOf(" ", "-", ">", " ", "<", "-", " ", "u")) {
            compose.onNode(hasSetTextAction() and hasText("Casa", substring = true)).performTextInput(key)
            compose.waitForIdle()
        }
        repeat(10) {
            compose.mainClock.advanceTimeBy(200)
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            compose.waitForIdle()
        }
        val stored = runBlocking { AppDatabase.getInstance(context).blockDao().getBlocksForPageOnce("p").single().textJson }
        assertEquals("""[{"text":"Casa → ← u"}]""", stored)
    }
}
