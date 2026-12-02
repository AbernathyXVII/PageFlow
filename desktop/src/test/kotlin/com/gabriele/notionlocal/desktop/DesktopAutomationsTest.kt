package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.automations.DesktopAutomations
import com.gabriele.notionlocal.data.buttons.ButtonStep
import com.gabriele.notionlocal.data.entity.AutomationConfig
import com.gabriele.notionlocal.data.entity.AutomationEntity
import com.gabriele.notionlocal.data.entity.AutomationTrigger
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.Repeat
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * **Le automazioni a orario sul PC** (dal 02/12/2026): quelle che cambiano i dati aspettano tre minuti dopo l'ora
 * (il telefono potrebbe averle già fatte, e la sincronizzazione lo porta), poi partono una volta sola.
 */
class DesktopAutomationsTest {
    private val dir = Files.createTempDirectory("pageflow-automations").toFile()
    private val context = DesktopContext(dir)
    private val zone = ZoneId.of("Europe/Rome")
    private val at2130 = ZonedDateTime.of(2026, 12, 2, 21, 30, 0, 0, zone)

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun setUp(): Pair<AppDatabase, AutomationEntity> = runBlocking {
        AppSettings.init(context)
        val db = AppDatabase.getInstance(context)
        val diary = PageEntity(title = "Diario", isDatabase = true)
        PageRepository(db).createPage(diary)
        val automation = AutomationEntity(
            databaseId = diary.id,
            configJson = AutomationConfig.encode(
                AutomationConfig(
                    trigger = AutomationTrigger.Schedule(repeat = Repeat.DAILY, minute = 21 * 60 + 30),
                    actions = listOf(ButtonStep.AddPage(title = "Giornata"))
                )
            ),
            createdAt = at2130.minusDays(1).toInstant().toEpochMilli()
        )
        db.automationDao().upsert(automation)
        db to automation
    }

    private fun rows(db: AppDatabase, databaseId: String) = runBlocking { db.databaseDao().getRowsForPageOnce(databaseId).size }

    @Test
    fun aDataAutomationWaitsThenRunsOnce() = runBlocking {
        val (db, automation) = setUp()
        DesktopAutomations.runDue(context, at2130.plusMinutes(1))
        assertEquals("ancora nell'attesa", 0, rows(db, automation.databaseId))
        DesktopAutomations.runDue(context, at2130.plusMinutes(4))
        assertEquals(1, rows(db, automation.databaseId))
        DesktopAutomations.runDue(context, at2130.plusMinutes(5))
        assertEquals("niente doppioni", 1, rows(db, automation.databaseId))
    }

    @Test
    fun whenThePhoneDidItTheComputerDoesNot() = runBlocking {
        val (db, automation) = setUp()
        // La sincronizzazione ha portato "l'ultima volta" del telefono, alle 21:30 e 10 secondi.
        db.automationDao().setLastRun(automation.id, at2130.plusSeconds(10).toInstant().toEpochMilli())
        DesktopAutomations.runDue(context, at2130.plusMinutes(4))
        assertEquals(0, rows(db, automation.databaseId))
    }
}
