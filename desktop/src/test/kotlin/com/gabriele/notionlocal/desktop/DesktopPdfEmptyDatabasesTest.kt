package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.export.ExportFormat
import com.gabriele.notionlocal.data.export.ExportOptions
import com.gabriele.notionlocal.data.export.defaultPdfBackend
import com.gabriele.notionlocal.data.export.exportToFile
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Files

/**
 * **Il PDF di una pagina con quattro database vuoti** (11/12/2026, trovato dall'utente nel collaudo: "ci mette
 * tantissimo tempo, anche per pagine con quattro database vuoti"): ognuno aspettava i 6 secondi interi, perché la
 * tabella vuota appena letta era uguale a quella di partenza. Ora tutto il PDF ci mette un paio di secondi.
 */
class DesktopPdfEmptyDatabasesTest {
    private val dir = Files.createTempDirectory("pageflow-pdfempty").toFile()
    private val context = DesktopContext(dir)

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    @Test
    fun fourEmptyDatabasesDoNotWaitSixSecondsEach() = runBlocking<Unit> {
        assumeTrue("servono i caratteri di Windows", defaultPdfBackend() != null)
        AppSettings.init(context)
        val factory = ViewModelFactory(context)
        val repo = factory.pageRepository
        repo.createPage(PageEntity(id = "prova", title = "Quattro database"))
        for (i in 1..4) {
            repo.createPage(PageEntity(id = "db$i", title = "Database $i", isDatabase = true, parentId = "prova", databaseLayout = DatabaseLayout.TABLE))
            repo.saveBlock(BlockEntity(id = "b$i", pageId = "prova", type = BlockType.DATABASE_LINK, linkedPageId = "db$i", orderIndex = i))
        }
        val start = System.nanoTime()
        val pdf = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF), "Untitled")
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("il PDF c'è", pdf != null)
        // Prima 24 secondi (4 × 6); ora circa 2, con margine per il PC carico.
        assertTrue("$ms ms", ms < 12_000)
    }
}
