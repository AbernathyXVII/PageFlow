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
import com.gabriele.notionlocal.data.entity.RelativeDate
import com.gabriele.notionlocal.data.entity.days
import com.gabriele.notionlocal.data.entity.parseDateRange
import com.gabriele.notionlocal.data.entity.value
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

/**
 * **I filtri per data relativi** (01/12/2026, per il diario): "Today", "Last 7 days"… si contano da oggi, e una
 * pagina nuova nella vista filtrata prende la data di oggi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RelativeDateFilterTest {

    private lateinit var db: AppDatabase
    private lateinit var viewModel: DatabaseViewModel
    private val journal = PageEntity(title = "Journal", isDatabase = true, databaseLayout = DatabaseLayout.TABLE)
    private val date = DatabaseColumnEntity(pageId = journal.id, name = "Date", type = ColumnType.DATE, orderIndex = 0)

    private fun day(offset: Long): String =
        LocalDate.now(AppSettings.zoneId).plusDays(offset).atStartOfDay(AppSettings.zoneId).toInstant().toEpochMilli().toString()

    @Before
    fun setUp() = runBlocking<Unit> {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val pages = PageRepository(db)
        pages.createPage(journal)
        val rows = DatabaseRepository(db)
        rows.addColumn(date)
        listOf("today" to 0L, "three days ago" to -3L, "ten days ago" to -10L, "in two days" to 2L).forEachIndexed { i, (title, offset) ->
            val row = DatabaseRowEntity(pageId = journal.id, title = title, orderIndex = i)
            rows.addRow(row)
            rows.setCellValue(row.id, date.id, day(offset))
        }
        viewModel = DatabaseViewModel(rows, pages)
        viewModel.load(journal.id)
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
    fun theDaysMoveWithToday() {
        // Una settimana dal lunedì alla domenica, un mese dal primo all'ultimo giorno.
        val wednesday = LocalDate.of(2026, 12, 2)
        assertEquals(LocalDate.of(2026, 11, 30) to LocalDate.of(2026, 12, 6), RelativeDate.THIS_WEEK.days(wednesday))
        assertEquals(LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 31), RelativeDate.THIS_MONTH.days(wednesday))
        assertEquals(LocalDate.of(2026, 11, 26) to wednesday, RelativeDate.LAST_7_DAYS.days(wednesday))

        viewModel.setFilter(date.id, RelativeDate.LAST_7_DAYS.value)
        waitFor("gli ultimi 7 giorni") { shown() == setOf("today", "three days ago") }
        viewModel.setFilter(date.id, RelativeDate.NEXT_7_DAYS.value)
        waitFor("i prossimi 7 giorni") { shown() == setOf("today", "in two days") }
        viewModel.setFilter(date.id, RelativeDate.TODAY.value)
        waitFor("oggi") { shown() == setOf("today") }

        // Una pagina nuova nella vista di oggi nasce con la data di oggi, e si vede.
        viewModel.addRow(title = "new entry", templateId = null)
        waitFor("la pagina nuova") { shown() == setOf("today", "new entry") }
        val created = viewModel.tableState.value.rows.single { it.title == "new entry" }
        val start = parseDateRange(viewModel.tableState.value.cellValues[created.id to date.id].orEmpty())!!.start
        assertEquals(LocalDate.now(AppSettings.zoneId), Instant.ofEpochMilli(start).atZone(AppSettings.zoneId).toLocalDate())
    }
}
