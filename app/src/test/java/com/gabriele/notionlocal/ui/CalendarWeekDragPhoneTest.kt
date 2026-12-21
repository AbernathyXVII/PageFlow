package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.CalendarMode
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseCellEntity
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.encodeDateRange
import com.gabriele.notionlocal.data.entity.parseDateRange
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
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
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/**
 * **La settimana a ore sul telefono** (21/12/2026, chiesto dall'utente: "spostare i blocchi degli eventi
 * … in vista Week, come fa Google Calendar"): col dito un blocco si prende tenendolo premuto, poi si
 * trascina a un altro giorno e a un'altra ora, al quarto d'ora; tenuto premuto e lasciato lì, apre le
 * azioni della riga come prima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class CalendarWeekDragPhoneTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    // La griglia si apre un'ora prima di adesso: l'evento sta nell'ora di adesso, così si vede.
    private val hour = LocalDateTime.now().hour.coerceIn(1, 20)

    private fun millis(at: LocalDateTime) = at.atZone(AppSettings.zoneId).toInstant().toEpochMilli()
    private fun local(millis: Long) = Instant.ofEpochMilli(millis).atZone(AppSettings.zoneId).toLocalDateTime()

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        AppDatabase.resetForTests()
        context.getDatabasePath("notion_local.db").delete()
        val db = AppDatabase.getInstance(context)
        db.withTransaction {
            db.pageDao().insert(PageEntity(id = "data", title = "Data", isDatabase = true, databaseLayout = DatabaseLayout.CALENDAR, calendarMode = CalendarMode.WEEK))
            db.databaseDao().insertColumn(DatabaseColumnEntity(id = "quando", pageId = "data", name = "Date", type = ColumnType.DATE, orderIndex = 0))
            db.databaseDao().insertRow(DatabaseRowEntity(id = "r", pageId = "data", title = "Riunione", orderIndex = 0))
            val value = encodeDateRange(millis(monday.atTime(hour, 0)), millis(monday.atTime(hour + 1, 0)), hasTime = true)
            db.databaseDao().insertCell(DatabaseCellEntity(rowId = "r", columnId = "quando", value = value))
        }
    }

    @After
    fun tearDown() {
        // La scrittura della data finisce dopo che la cella è cambiata: si lascia finire prima di chiudere.
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
        AppDatabase.resetForTests()
    }

    private fun color(): String? = runBlocking { AppDatabase.getInstance(context).databaseDao().getRowById("r")?.eventColor }

    /** I colori in cima alle azioni: Tomato, e la data resta quella. */
    private fun pickTomato() {
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Edit event").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Tomato").performClick()
        compose.waitUntil(5_000) { color() == "#D50000" }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Edit event").fetchSemanticsNodes().isEmpty() }
        assertEquals("la data non si è mossa", monday.atTime(hour, 0), start())
    }

    private fun start(): LocalDateTime = runBlocking {
        local(parseDateRange(AppDatabase.getInstance(context).databaseDao().getCell("r", "quando")!!.value)!!.start)
    }

    private fun show() {
        val factory = ViewModelFactory(context)
        compose.setContent {
            NotionLocalTheme {
                DatabaseViewScreen(
                    pageId = "data", factory = factory, onBack = {}, onOpenRowPage = {}, onOpenSearch = {},
                    onOpenUpdates = {}, onOpenPage = {}, onOpenDatabase = {}
                )
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Riunione").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    @Test
    fun holdThenDragToAnotherDayAndQuarter() {
        show()
        compose.onNodeWithText("Riunione").performTouchInput {
            down(center)
            // Fermo per un secondo: è il tocco lungo che lo prende.
            repeat(10) {
                advanceEventTime(100)
                moveBy(Offset.Zero)
            }
            // A destra fino in fondo (domenica) e 80 minuti più giù, a piccoli passi.
            repeat(10) { moveBy(Offset(40f, 8f)) }
            up()
        }
        compose.waitUntil(5_000) { start() != monday.atTime(hour, 0) }
        assertEquals(monday.plusDays(6).atTime(hour + 1, 15), start())
    }

    @Test
    fun holdingWithoutMovingStillOpensTheRowActions() {
        show()
        compose.onNodeWithText("Riunione").performTouchInput {
            down(center)
            repeat(10) {
                advanceEventTime(100)
                moveBy(Offset.Zero)
            }
            up()
        }
        compose.waitForIdle()
        // Le azioni della riga, coi colori in cima (21/12/2026, chiesto dall'utente: "colorare i blocchi … come fa Google Calendar").
        pickTomato()
    }

    /** Anche nel mese: tenendo premuta la barra dell'evento, i colori in cima alle azioni. */
    @Test
    fun theMonthBarIsColoredFromItsActions() {
        show()
        compose.onNodeWithText("Month").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Riunione").performTouchInput { longClick() }
        compose.waitForIdle()
        pickTomato()
    }
}
