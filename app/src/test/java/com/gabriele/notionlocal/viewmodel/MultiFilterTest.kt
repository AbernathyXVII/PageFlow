package com.gabriele.notionlocal.viewmodel

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.filterRules
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * **Più filtri in una vista** (07/12/2026): passano le righe che li rispettano tutti, una riga nuova
 * prende il valore di ognuno, e togliendone uno restano gli altri.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MultiFilterTest {

    private lateinit var db: AppDatabase
    private lateinit var viewModel: DatabaseViewModel
    private val games = PageEntity(title = "Games", isDatabase = true, databaseLayout = DatabaseLayout.TABLE)
    private val console = DatabaseColumnEntity(pageId = games.id, name = "Console", type = ColumnType.SELECT, orderIndex = 0)
    private val done = DatabaseColumnEntity(pageId = games.id, name = "Done", type = ColumnType.CHECKBOX, orderIndex = 1)

    @Before
    fun setUp() = runBlocking<Unit> {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        PageRepository(db).createPage(games)
        val rows = DatabaseRepository(db)
        rows.addColumn(console)
        rows.addColumn(done)
        listOf(
            Triple("A", "PS5", "true"), Triple("B", "PS5", "false"),
            Triple("C", "Switch", "true"), Triple("D", "Switch", "false")
        ).forEachIndexed { i, (title, platform, finished) ->
            val row = DatabaseRowEntity(pageId = games.id, title = title, orderIndex = i)
            rows.addRow(row)
            rows.setCellValue(row.id, console.id, platform)
            rows.setCellValue(row.id, done.id, finished)
        }
        viewModel = DatabaseViewModel(rows, PageRepository(db))
        viewModel.load(games.id)
        waitFor("le righe") { viewModel.tableState.value.rows.size == 4 }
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

    private fun shown() = viewModel.tableState.value.rows.map { it.title }.toSet()

    @Test
    fun rowsPassEveryFilter() {
        viewModel.setFilter(console.id, "PS5")
        waitFor("solo PS5") { shown() == setOf("A", "B") }
        viewModel.setFilter(done.id, "true")
        waitFor("PS5 e finiti") { shown() == setOf("A") }
        // Salvata: intanto il database poteva ridare la pagina di prima, col solo primo filtro (vedi StatusPropertyTest).
        waitFor("i filtri salvati") { runBlocking { db.pageDao().getById(games.id) } == viewModel.page.value }
        assertEquals(listOf(console.id, done.id), viewModel.activeFilters().map { it.first.id })

        // Una riga nuova nasce con i valori di tutti e due, e si vede.
        viewModel.addRow(title = "E", templateId = null)
        waitFor("la riga nuova") { shown() == setOf("A", "E") }
        val created = viewModel.tableState.value.rows.single { it.title == "E" }
        assertEquals("PS5", viewModel.tableState.value.cellValues[created.id to console.id])
        assertEquals("true", viewModel.tableState.value.cellValues[created.id to done.id])

        // Tolto il primo, resta il secondo (e passa al posto del primo nella pagina).
        viewModel.setFilter(console.id, null)
        waitFor("solo finiti") { shown() == setOf("A", "C", "E") }
        val page = runBlocking { db.pageDao().getById(games.id)!! }
        assertEquals(done.id, page.filterColumnId)
        assertNull(page.moreFiltersJson)
        assertEquals(mapOf(done.id to "true"), page.filterRules())

        viewModel.clearFilter()
        waitFor("tutte") { shown().size == 5 }
    }
}
