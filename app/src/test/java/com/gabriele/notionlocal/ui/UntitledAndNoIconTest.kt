package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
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
import org.robolectric.annotation.Config

/**
 * **Una pagina senza nome e senza icona** (dal 11/12/2026, chiesto dall'utente): al posto del titolo vuoto
 * "Untitled" in grigio, come nel percorso in alto; "Remove" nel selettore toglie anche il foglietto 📄 di riserva,
 * e al suo posto resta "Add icon".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class UntitledAndNoIconTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        AppDatabase.resetForTests()
        context.getDatabasePath("notion_local.db").delete()
        AppDatabase.getInstance(context).pageDao().insert(PageEntity(id = "p", title = ""))
    }

    @After
    fun tearDown() {
        // Prima la schermata (e i suoi ViewModel), poi il database: vedi CellSpoilerTest.
        compose.activityRule.scenario.close()
        AppDatabase.resetForTests()
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun anEmptyTitleSaysUntitledAndRemoveTakesTheDefaultIconAway() {
        val factory = ViewModelFactory(context)
        compose.setContent {
            NotionLocalTheme {
                PageEditorScreen(pageId = "p", factory = factory, onBack = {}, onOpenSearch = {}, onOpenUpdates = {}, onNavigateToPage = {}, onNavigateToDatabase = {})
            }
        }
        compose.waitUntil(10_000) { shows("📄") }
        // Al posto del titolo vuoto (sul telefono il percorso in alto non c'è: è proprio il titolo).
        compose.waitUntil(5_000) { shows("Untitled") }

        // Anche il foglietto di riserva si toglie: "Remove" c'è.
        compose.onNodeWithText("📄").performClick()
        compose.waitUntil(5_000) { shows("Remove") }
        compose.onNodeWithText("Remove").performClick()
        compose.waitUntil(5_000) { shows("Add icon") }
        assertEquals("", runBlocking { AppDatabase.getInstance(context).pageDao().getById("p")!!.icon })

        // "Add icon" riapre il selettore, e lì "Remove" non c'è più.
        compose.onNodeWithText("Add icon").performClick()
        compose.waitUntil(5_000) { shows("Upload") }
        assertEquals(false, shows("Remove"))
    }
}
