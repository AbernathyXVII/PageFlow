package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseCellEntity
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.GroupRuleSpec
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.SORT_BY_NAME
import com.gabriele.notionlocal.data.entity.SortRuleSpec
import com.gabriele.notionlocal.data.entity.encodeGroupRules
import com.gabriele.notionlocal.data.entity.encodeSortRules
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * **La riga del "+" di un gruppo in cima, col cursore nel nome, sul telefono** (17/12/2026, chiesto dall'utente):
 * le righe ordinate per nome, il "+" del gruppo Lidl fa nascere la riga sopra "Shampoo" e la tastiera scrive
 * subito nel suo nome; il tasto Invio della tastiera la manda al suo posto, dopo "Shampoo".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h900dp-mdpi")
class GroupPlusOnTopTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db get() = AppDatabase.getInstance(context)

    @Before
    fun setUp() {
        AppSettings.init(context)
        AppDatabase.resetForTests()
        context.getDatabasePath("notion_local.db").delete()
        runBlocking {
            db.withTransaction {
                db.pageDao().insert(PageEntity(id = "pagina", title = "Pagina di prova"))
                db.pageDao().insert(
                    PageEntity(
                        id = "spesa", parentId = "pagina", title = "Spesa", isDatabase = true, databaseLayout = DatabaseLayout.TABLE,
                        tableGroupRulesJson = encodeGroupRules(listOf(GroupRuleSpec("shop"))),
                        sortRulesJson = encodeSortRules(listOf(SortRuleSpec(SORT_BY_NAME)))
                    )
                )
                db.databaseDao().insertColumn(
                    DatabaseColumnEntity(
                        id = "shop", pageId = "spesa", name = "Supermercato", type = ColumnType.SELECT, orderIndex = 0,
                        optionsJson = """[{"label":"IPERPOLI"},{"label":"Lidl"}]"""
                    )
                )
                listOf("pasta" to "Pasta", "sale" to "Sale", "shampoo" to "Shampoo").forEachIndexed { i, (id, title) ->
                    db.databaseDao().insertRow(DatabaseRowEntity(id = id, pageId = "spesa", title = title, orderIndex = i))
                }
                mapOf("pasta" to "IPERPOLI", "sale" to "IPERPOLI", "shampoo" to "Lidl").forEach { (row, value) ->
                    db.databaseDao().insertCell(DatabaseCellEntity(rowId = row, columnId = "shop", value = value))
                }
                db.blockDao().insert(BlockEntity(pageId = "pagina", type = BlockType.DATABASE_LINK, linkedPageId = "spesa", orderIndex = 0))
            }
        }
    }

    @After
    fun tearDown() {
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
        // Prima la schermata (e i suoi ViewModel), poi il database: vedi CellSpoilerTest.
        compose.activityRule.scenario.close()
        AppDatabase.resetForTests()
    }

    /** Aspetta [condition] lasciando andare ogni volta il thread principale, dove partono i salvataggi. */
    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end) {
            compose.waitForIdle()
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("Non è successo: $what")
    }

    private fun top(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().last().boundsInRoot.top

    @Test
    fun thePlusPutsTheRowOnTopWithTheCursor() {
        val factory = ViewModelFactory(context)
        compose.setContent {
            NotionLocalTheme {
                PageEditorScreen(pageId = "pagina", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {}, onNavigateToPage = {}, onNavigateToDatabase = {})
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Shampoo").fetchSemanticsNodes().isNotEmpty() }

        // Il "+" del gruppo Lidl: l'ultimo sopra "Shampoo" (sul telefono si vede sempre).
        val shampoo = top("Shampoo")
        val pluses = compose.onAllNodesWithContentDescription("New page in this group")
        val lidl = pluses.fetchSemanticsNodes().withIndex().filter { it.value.boundsInRoot.bottom < shampoo }.maxBy { it.value.boundsInRoot.top }.index
        pluses[lidl].performClick()
        waitFor("la riga nuova col nome aperto") { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }

        // La tastiera scrive nel nome della riga nuova, che resta in cima al gruppo.
        compose.onNode(isFocused()).performTextInput("Zucchine")
        waitFor("il nome salvato") { runBlocking { db.databaseDao().getRowsForPageOnce("spesa").any { it.title == "Zucchine" } } }
        assertTrue("Zucchine sopra Shampoo", top("Zucchine") < top("Shampoo"))

        // Il tasto Invio della tastiera: la riga va al suo posto, dopo Shampoo.
        compose.onNode(isFocused()).performImeAction()
        waitFor("Zucchine dopo Shampoo") { top("Zucchine") > top("Shampoo") }
    }
}
