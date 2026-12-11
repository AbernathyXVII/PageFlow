package com.gabriele.notionlocal.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.ui.screen.RelationSettingsSection
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * **La ricerca fra i database di una Relation** (dal 11/12/2026, chiesto dall'utente): scrivendo restano quelli
 * col nome, o la pagina in cui stanno, che lo contiene; toccandone uno lo si sceglie.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RelationSearchTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun typingKeepsOnlyTheMatchingDatabases() {
        val databases = listOf(
            PageRepository.LinkableDatabase(PageEntity(id = "a", title = "Oggetti", isDatabase = true), "Prove"),
            PageRepository.LinkableDatabase(PageEntity(id = "b", title = "Palmares", isDatabase = true), "Football"),
            PageRepository.LinkableDatabase(PageEntity(id = "c", title = "Spese", isDatabase = true), null)
        )
        var chosen: String? = null
        compose.setContent {
            NotionLocalTheme {
                RelationSettingsSection(
                    databases = databases, database = null, databaseName = null, fixed = false, onDatabase = { chosen = it },
                    twoWay = false, onTwoWay = {}, twinName = "", onTwinName = {}
                )
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("ogg")
        compose.waitForIdle()
        assertEquals(listOf(true, false, false), listOf(shows("Oggetti"), shows("Palmares"), shows("Spese")))
        // Anche la pagina in cui sta.
        compose.onNode(hasSetTextAction()).performTextReplacement("foot")
        compose.waitForIdle()
        assertEquals(listOf(false, true, false), listOf(shows("Oggetti"), shows("Palmares"), shows("Spese")))
        compose.onNode(hasSetTextAction()).performTextReplacement("")
        compose.waitForIdle()
        assertEquals(listOf(true, true, true), listOf(shows("Oggetti"), shows("Palmares"), shows("Spese")))
        compose.onNodeWithText("Oggetti").performClick()
        assertEquals("a", chosen)
    }
}
