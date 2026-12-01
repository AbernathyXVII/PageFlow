package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.buttons.selectOptions
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.NAME_COLUMN_KEY
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.notify.ReminderWords
import com.gabriele.notionlocal.data.notify.loadReminders
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.repository.copyLink
import com.gabriele.notionlocal.data.repository.suggestCopyMap
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZoneId

/**
 * **"Link to"** (01/12/2026, chiesto dall'utente: i turni di pulizia anche nel calendario principale, senza
 * riscriverli): la copia nasce coi valori scelti e resta collegata all'originale.
 */
class DesktopLinkToTest {
    private val dir: File = Files.createTempDirectory("pageflow-linkto").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase
    private lateinit var rows: DatabaseRepository

    private val quando = DatabaseColumnEntity(id = "quando", pageId = "pulizia", name = "Quando", type = ColumnType.DATE, orderIndex = 0)
    private val cosa = DatabaseColumnEntity(
        id = "cosa", pageId = "pulizia", name = "Cosa", type = ColumnType.MULTI_SELECT, orderIndex = 1,
        optionsJson = """[{"label":"Carta","color":"#2E7D32"},{"label":"Organico","color":"#6D4C41"}]"""
    )
    private val fatto = DatabaseColumnEntity(id = "fatto", pageId = "pulizia", name = "Done", type = ColumnType.CHECKBOX, orderIndex = 2)
    private val date = DatabaseColumnEntity(id = "date", pageId = "cal", name = "Date", type = ColumnType.DATE, orderIndex = 0)
    private val done = DatabaseColumnEntity(id = "done", pageId = "cal", name = "Done", type = ColumnType.CHECKBOX, orderIndex = 1)
    private val tags = DatabaseColumnEntity(id = "tags", pageId = "cal", name = "Cosa", type = ColumnType.MULTI_SELECT, orderIndex = 2)

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        db = AppDatabase.getInstance(context)
        rows = DatabaseRepository(db)
        val pages = PageRepository(db)
        pages.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
        pages.createPage(PageEntity(id = "pulizia", title = "Turni", isDatabase = true, isSimpleDatabase = true, databaseLayout = DatabaseLayout.TABLE))
        pages.createPage(
            PageEntity(id = "cal", title = "Calendario", isDatabase = true, isSimpleDatabase = true, databaseLayout = DatabaseLayout.CALENDAR, calendarDateColumnId = "date")
        )
        listOf(quando, cosa, fatto, date, done, tags).forEach { rows.addColumn(it) }
        rows.addRow(DatabaseRowEntity(id = "r1", pageId = "pulizia", title = "17.11.2026", orderIndex = 0))
        rows.addRow(DatabaseRowEntity(id = "r2", pageId = "pulizia", title = "20.11.2026", orderIndex = 1))
        rows.setCellValue("r1", "quando", "1794870000000||t||n")
        rows.setCellValue("r1", "cosa", "Carta|Organico")
        rows.setCellValue("r2", "quando", "1795129200000")
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private suspend fun row(id: String) = db.databaseDao().getRowById(id)
    private suspend fun cell(rowId: String, columnId: String) = db.databaseDao().getCell(rowId, columnId)?.value
    private suspend fun copies() = db.databaseDao().getRowsForPageOnce("cal")

    @Test
    fun theCopyFollowsTheOriginalAndBack() = runBlocking {
        // Proposta: Name da Name, la data del calendario dalla data, le proprietà con lo stesso nome e tipo.
        val suggested = suggestCopyMap(listOf(quando, cosa, fatto), listOf(date, done, tags), null, "date")
        assertEquals(mapOf(NAME_COLUMN_KEY to NAME_COLUMN_KEY, "date" to "quando", "done" to "fatto", "tags" to "cosa"), suggested)

        // Name da "Cosa": il nome della copia sono i suoi tag, come si leggono.
        val map = suggested + (NAME_COLUMN_KEY to "cosa")
        assertEquals(2, rows.linkRows("pulizia", listOf("r1", "r2"), "cal", map, "Turni"))
        val link = db.databaseDao().getColumnsForPageOnce("cal").single { it.copyLink() != null }
        assertEquals("Turni", link.name)
        val copy = copies().single { cell(it.id, link.id) == "r1" }
        assertEquals("1794870000000||t||n", cell(copy.id, "date"))
        assertTrue("il nome dai tag: ${copy.title}", copy.title.contains("Carta") && copy.title.contains("Organico"))
        assertEquals("Carta|Organico", cell(copy.id, "tags"))
        // I tag che il calendario non aveva, col loro colore.
        assertEquals("#2E7D32", db.databaseDao().getColumnById("tags")!!.selectOptions().single { it.label == "Carta" }.color)

        // Cambia l'originale: cambia la copia.
        rows.setCellValue("r1", "quando", "1795474800000||t||n")
        assertEquals("1795474800000||t||n", cell(copy.id, "date"))
        rows.setCellValue("r1", "cosa", "Vetro")
        assertEquals("Vetro", row(copy.id)!!.title)

        // Spuntata nel calendario: spuntata anche l'originale. Il nome della copia non torna indietro (un altro tipo).
        rows.setCheckbox(copy.id, "done", "true")
        assertEquals("true", cell("r1", "fatto"))
        rows.setRowTitle(copy.id, "Vetro e plastica")
        assertEquals("Vetro", cell("r1", "cosa"))
        // "Activate all" sull'originale arriva alla copia.
        val other = copies().single { cell(it.id, link.id) == "r2" }
        rows.setAllChecked(listOf("r2"), "fatto", true)
        assertEquals("true", cell(other.id, "done"))

        // Collegate di nuovo: nessuna copia in più.
        assertEquals(0, rows.linkRows("pulizia", listOf("r1"), "cal", map, "Turni"))
        assertEquals(2, copies().size)

        // La notifica la manda solo l'originale.
        val words = ReminderWords("Untitled", "starts", "ends")
        val fires = loadReminders(db, ZoneId.of("Europe/Rome"), 0L, Long.MAX_VALUE / 4, words)
        assertTrue("dall'originale: ${fires.map { it.rowId }}", fires.any { it.rowId == "r1" })
        assertTrue("non dalla copia: ${fires.map { it.rowId }}", fires.none { it.rowId == copy.id })

        // Eliminata una copia, l'originale resta; eliminato l'originale, la sua copia se ne va.
        rows.deleteRow(other)
        assertNotNull(row("r2"))
        rows.deleteRow(row("r1")!!)
        assertNull(row(copy.id))
        assertTrue(copies().isEmpty())
    }
}
