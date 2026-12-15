package com.gabriele.notionlocal.viewmodel

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.Calculation
import com.gabriele.notionlocal.data.entity.CalculationResult
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.SelectOption
import com.gabriele.notionlocal.data.entity.StatusGroup
import com.gabriele.notionlocal.data.entity.calculate
import com.gabriele.notionlocal.data.entity.calculationsFor
import com.gabriele.notionlocal.data.entity.key
import com.gabriele.notionlocal.data.entity.labelsIn
import com.gabriele.notionlocal.data.entity.statusCheckboxValue
import com.gabriele.notionlocal.data.entity.statusGroup
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * **La proprietà Status** (01/12/2026, chiesta dall'utente come su Notion): etichette in tre gruppi, che contano
 * per il filtro, i gruppi delle righe nuove, l'ordinamento, i calcoli e la casella.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StatusPropertyTest {

    private lateinit var db: AppDatabase
    private lateinit var viewModel: DatabaseViewModel
    private val tasks = PageEntity(title = "Tasks", isDatabase = true, databaseLayout = DatabaseLayout.TABLE)

    @Before
    fun setUp() = runBlocking<Unit> {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val pages = PageRepository(db)
        pages.createPage(tasks)
        viewModel = DatabaseViewModel(DatabaseRepository(db), pages)
        viewModel.load(tasks.id)
        waitFor("la pagina") { viewModel.page.value != null }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000 // nella suite completa la macchina è carica
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(10)
        }
        fail("Non è successo: $what")
    }

    /**
     * **Finché la pagina della vista non è salvata** (15/12/2026: nella suite completa la prova si fermava su "la riga
     * nuova"). Ordine, filtro e gruppi cambiano subito la pagina in memoria e la salvano dopo; intanto il database
     * può ridare la pagina di prima, e per un attimo il filtro spariva: la riga nuova nasceva senza il suo valore e
     * restava fuori dal filtro. Salvata, la pagina che torna dal database è uguale a quella in memoria (anche
     * `updatedAt`), e dopo di lei non ne arrivano di più vecchie.
     */
    private fun waitSaved(what: String) = waitFor(what) { runBlocking { db.pageDao().getById(tasks.id) } == viewModel.page.value }

    private fun status() = viewModel.tableState.value.columns.single { it.type == ColumnType.STATUS }
    private fun options() = Json.decodeFromString<List<SelectOption>>(status().optionsJson)
    private fun shownTitles() = viewModel.tableState.value.rows.map { it.title }

    @Test
    fun theGroupsCountForFilterGroupsSortAndCalculations() {
        // Una Status nuova ha le tre etichette di Notion, una per gruppo.
        viewModel.addColumn("Status", ColumnType.STATUS)
        waitFor("la Status") { viewModel.tableState.value.columns.any { it.type == ColumnType.STATUS } }
        assertEquals(listOf("Not started", "In progress", "Done"), options().map { it.label })
        assertEquals(listOf(StatusGroup.TODO, StatusGroup.IN_PROGRESS, StatusGroup.COMPLETE), options().map { it.statusGroup })

        // Un'etichetta aggiunta dopo e messa in Complete.
        viewModel.addSelectOption(status().id, "Cancelled")
        waitFor("l'etichetta") { options().size == 4 }
        viewModel.setSelectOptionGroup(status().id, "Cancelled", StatusGroup.COMPLETE)
        waitFor("il gruppo") { options().single { it.label == "Cancelled" }.statusGroup == StatusGroup.COMPLETE }

        runBlocking {
            val rows = DatabaseRepository(db)
            listOf("A" to "Done", "B" to "Not started", "C" to "Cancelled", "D" to "In progress").forEachIndexed { i, (title, label) ->
                val row = DatabaseRowEntity(pageId = tasks.id, title = title, orderIndex = i)
                rows.addRow(row)
                rows.setCellValue(row.id, status().id, label)
            }
        }
        waitFor("le righe") { viewModel.tableState.value.rows.size == 4 }

        // Ordinata per Status: per gruppo, e nel gruppo nell'ordine delle etichette.
        viewModel.sortFirstBy(status().id, descending = false)
        waitFor("l'ordine per gruppo") { shownTitles() == listOf("B", "D", "A", "C") }
        waitSaved("l'ordine salvato")

        // Il filtro "Complete" fa passare anche l'etichetta aggiunta dopo.
        viewModel.setFilter(status().id, StatusGroup.COMPLETE.key)
        waitFor("il filtro sul gruppo") { shownTitles().toSet() == setOf("A", "C") }
        waitSaved("il filtro salvato")
        // Una pagina nuova nella vista filtrata nasce nel gruppo, con la sua prima etichetta.
        viewModel.addRow(templateId = null)
        waitFor("la riga nuova") { viewModel.tableState.value.rows.size == 3 }
        val created = viewModel.tableState.value.rows.single { it.title.isEmpty() }
        assertEquals("Done", viewModel.tableState.value.cellValues[created.id to status().id])
        viewModel.setFilter(null, null)

        // Nata in un gruppo "Complete" della tabella raggruppata per gruppo.
        viewModel.addGroupRule(board = false, status().id)
        viewModel.setGroupRuleStatusGroups(board = false, status().id, byGroup = true)
        waitFor("la regola") { viewModel.tableGroupLevels().singleOrNull()?.statusGroups == true }
        waitSaved("la regola salvata")
        viewModel.addRowInGroups(listOf(status().id to StatusGroup.IN_PROGRESS.key), templateId = null)
        waitFor("la riga nel gruppo, con la prima etichetta di In progress") {
            val state = viewModel.tableState.value
            state.rows.size == 6 && state.rows.count { state.cellValues[it.id to status().id] == "In progress" } == 2
        }

        // I calcoli: "Complete" e "Percent complete" ci sono solo per la Status.
        assertTrue(Calculation.COMPLETE in calculationsFor(ColumnType.STATUS).values.flatten())
        assertTrue(Calculation.COMPLETE !in calculationsFor(ColumnType.SELECT).values.flatten())
        val complete = options().labelsIn(StatusGroup.COMPLETE).toSet()
        val values = listOf("Done", "Cancelled", "Not started", "")
        assertEquals(CalculationResult.Count(2), calculate(Calculation.COMPLETE, ColumnType.STATUS, values, complete = { it in complete }))
        assertEquals(CalculationResult.Percent(50.0), calculate(Calculation.PERCENT_COMPLETE, ColumnType.STATUS, values, complete = { it in complete }))

        // La casella: spuntata = la prima di Complete, tolta = la prima di To-do.
        assertEquals("Done", statusCheckboxValue(options(), true))
        assertEquals("Not started", statusCheckboxValue(options(), false))
    }
}
