package com.gabriele.notionlocal.viewmodel

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.PageParagraph
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * **I template delle righe di un database** (01/12/2026, chiesto dall'utente come su Notion): una riga nuova
 * prende nome, proprietà e contenuto del template scelto, o di quello predefinito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RowTemplatesTest {

    private lateinit var db: AppDatabase
    private lateinit var pages: PageRepository
    private lateinit var viewModel: DatabaseViewModel

    private val tasks = PageEntity(title = "Tasks", isDatabase = true, databaseLayout = DatabaseLayout.TABLE)
    private val status = DatabaseColumnEntity(
        pageId = tasks.id, name = "Status", type = ColumnType.SELECT, orderIndex = 0,
        optionsJson = """[{"label":"To do","color":"#888888"},{"label":"Done","color":"#2E7D32"}]"""
    )
    private val notes = DatabaseColumnEntity(pageId = tasks.id, name = "Notes", type = ColumnType.TEXT, orderIndex = 1)

    @Before
    fun setUp() = runBlocking<Unit> {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        pages = PageRepository(db)
        pages.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        pages.createPage(tasks)
        listOf(status, notes).forEach { db.databaseDao().insertColumn(it) }
        viewModel = DatabaseViewModel(DatabaseRepository(db), pages)
        viewModel.load(tasks.id)
        waitFor("le colonne") { viewModel.tableState.value.columns.size == 2 && viewModel.page.value != null }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(10)
        }
        fail("Non è successo: $what")
    }

    private fun rows() = runBlocking { db.databaseDao().getRowsForPageOnce(tasks.id) }
    private fun cell(rowId: String, columnId: String) = runBlocking { db.databaseDao().getCell(rowId, columnId)?.value }
    private fun texts(pageId: String) = runBlocking { db.blockDao().getBlocksForPageOnce(pageId).map { it.textJson } }

    /** Un template "Weekly review": Status "To do", Notes, e due righe di contenuto. */
    private fun weeklyReview(): String {
        var id: String? = null
        viewModel.createRowTemplate("Weekly review") { id = it }
        waitFor("il template") { id != null && viewModel.rowTemplates.value.any { it.id == id } }
        val template = id!!
        viewModel.setRowTemplateCell(template, status.id, "To do")
        viewModel.setRowTemplateCell(template, notes.id, "Check the inbox")
        runBlocking {
            db.blockDao().insert(BlockEntity(pageId = template, orderIndex = 0, textJson = """[{"text":"Goals"}]"""))
            db.blockDao().insert(BlockEntity(pageId = template, orderIndex = 1, textJson = """[{"text":"Wins"}]"""))
        }
        waitFor("le proprietà del template") {
            PageParagraph.parse(viewModel.rowTemplates.value.single { it.id == template }.paragraphJson).rowTemplateCells?.size == 2
        }
        return template
    }

    @Test
    fun aNewRowTakesTheChosenTemplateAndTheDefaultOne() {
        val template = weeklyReview()
        // Non è fra i template delle pagine, e non è una riga.
        assertTrue(runBlocking { pages.observeTemplates().first() }.none { it.id == template })
        assertTrue(rows().isEmpty())

        // Scelto dalla freccia: nome, proprietà e contenuto.
        viewModel.addRow(templateId = template)
        waitFor("la riga dal template") { rows().singleOrNull()?.linkedPageId?.let { texts(it).size == 2 } == true }
        val first = rows().single()
        assertEquals("Weekly review", first.title)
        assertEquals("To do", cell(first.id, status.id))
        assertEquals("Check the inbox", cell(first.id, notes.id))
        assertEquals(listOf("""[{"text":"Goals"}]""", """[{"text":"Wins"}]"""), texts(first.linkedPageId!!))

        // Senza predefinito, "New page" fa una riga vuota.
        viewModel.addRow()
        waitFor("la riga vuota") { rows().size == 2 }
        val empty = rows().single { it.id != first.id }
        assertEquals("", empty.title)
        assertNull(cell(empty.id, status.id))

        // "Set as default": ogni riga nuova lo prende, anche dentro un gruppo, dove il valore del gruppo vince.
        viewModel.setDefaultRowTemplate(template)
        waitFor("il predefinito") { viewModel.defaultRowTemplateId() == template }
        viewModel.addRowInGroups(listOf(status.id to "Done"))
        waitFor("la riga nel gruppo") { rows().size == 3 && rows().any { it.title == "Weekly review" && it.id != first.id } }
        val grouped = rows().single { it.title == "Weekly review" && it.id != first.id }
        waitFor("il valore del gruppo") { cell(grouped.id, status.id) == "Done" }
        assertEquals("Check the inbox", cell(grouped.id, notes.id))

        // "Empty page" dalla freccia: niente template, anche col predefinito.
        viewModel.addRow(templateId = null)
        waitFor("la quarta riga") { rows().size == 4 }
        assertEquals(2, rows().count { it.title == "" })

        // Eliminato, il predefinito non c'è più: le righe nuove tornano vuote.
        viewModel.deleteRowTemplate(template)
        waitFor("il template eliminato") { viewModel.rowTemplates.value.isEmpty() }
        assertNull(PageParagraph.parse(runBlocking { db.pageDao().getById(tasks.id) }!!.paragraphJson).defaultRowTemplate)
        assertNull(viewModel.defaultRowTemplateId())
    }

    /** **Il template di sempre di una vista** (09/12/2026): vince su quello del database, anche come pagina vuota. */
    @Test
    fun aViewCanHaveItsOwnDefaultTemplate() {
        val template = weeklyReview()
        var other: String? = null
        viewModel.createRowTemplate("Dream") { other = it }
        waitFor("il secondo template") { viewModel.rowTemplates.value.size == 2 }
        viewModel.setDefaultRowTemplate(template)
        waitFor("il predefinito") { viewModel.defaultRowTemplateId() == template }
        val viewId = runBlocking { pages.createView(tasks.id, "Dreams", DatabaseLayout.TABLE) }!!
        val inView = DatabaseViewModel(DatabaseRepository(db), pages)
        inView.load(viewId)
        waitFor("la vista") { inView.page.value?.id == viewId && inView.rowTemplates.value.size == 2 }
        // Senza una scelta sua, quello del database.
        assertEquals(template, inView.defaultRowTemplateId())

        inView.setViewRowTemplate(other)
        waitFor("il template della vista") { inView.defaultRowTemplateId() == other }
        inView.addRow()
        waitFor("la riga della vista") { rows().singleOrNull()?.title == "Dream" }
        // Nel database resta il suo.
        assertEquals(template, viewModel.defaultRowTemplateId())

        // "Empty page" come scelta della vista: niente template, anche se il database ne ha uno.
        inView.setViewRowTemplate("")
        waitFor("la pagina vuota") { inView.defaultRowTemplateId() == null }
        inView.addRow()
        waitFor("la riga vuota") { rows().size == 2 }
        assertTrue(rows().any { it.title == "" })

        // Eliminato il template della vista, torna quello del database.
        inView.setViewRowTemplate(other)
        waitFor("di nuovo il template della vista") { inView.defaultRowTemplateId() == other }
        inView.deleteRowTemplate(other!!)
        waitFor("il template eliminato") { inView.rowTemplates.value.size == 1 }
        assertEquals(template, inView.defaultRowTemplateId())
    }
}
