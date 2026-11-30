package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.PageParagraph
import com.gabriele.notionlocal.data.entity.PageVersionEntity
import com.gabriele.notionlocal.data.entity.VersionReason
import com.gabriele.notionlocal.data.entity.isWorkspaceRoot
import com.gabriele.notionlocal.data.measurePages
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.PageSizesDialog
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Eliminare un Workspace e il peso delle pagine** (30/11/2026, chiesto dall'utente).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class DesktopWorkspacesAndSizesTest {
    private val dir: File = Files.createTempDirectory("pageflow-workspaces").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase
    private lateinit var repo: PageRepository

    @Before
    fun setUp() {
        AppSettings.init(context)
        db = AppDatabase.getInstance(context)
        repo = PageRepository(db)
        runBlocking { repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space")) }
    }

    @After
    fun tearDown() {
        AppSettings.currentWorkspaceId = null
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    /**
     * Eliminato, un Workspace non c'è più fra i Workspace: la sua pagina principale è nel cestino di quello
     * principale (e da lì si ripristina come pagina), e il suo template passa a quello principale. Quello
     * principale non si elimina.
     */
    @Test
    fun aDeletedWorkspaceGoesToTheMainTrash() = runBlocking {
        val id = repo.createWorkspace("Lavoro")
        val template = PageEntity(title = "Modello", isTemplate = true, paragraphJson = PageParagraph.encode(PageParagraph(workspaceId = id)))
        db.pageDao().insert(template)
        AppSettings.currentWorkspaceId = id

        assertFalse("quello principale non si elimina", repo.deleteWorkspace(PageEntity.ROOT_PAGE_ID))
        assertTrue(repo.deleteWorkspace(id))

        assertEquals(listOf(PageEntity.ROOT_PAGE_ID), repo.workspaces().map { it.id })
        val root = db.pageDao().getById(id)!!
        assertNotNull("nel cestino", root.trashedAt)
        assertFalse("non più un Workspace", root.isWorkspaceRoot)
        assertEquals("nel cestino di quello principale", PageEntity.ROOT_PAGE_ID, repo.workspaceOf(root))
        assertNull("si torna a quello principale", AppSettings.currentWorkspaceId)
        assertNull("il template passa a quello principale", PageParagraph.parse(db.pageDao().getById(template.id)!!.paragraphJson).workspaceId)

        // Ripristinata, è una pagina in fondo al menu principale.
        repo.restoreFromTrash(id)
        assertNull(db.pageDao().getById(id)!!.trashedAt)
        assertTrue(db.blockDao().getBlocksForPageOnce(PageEntity.ROOT_PAGE_ID).any { it.linkedPageId == id })
    }

    /** Il peso conta testo, celle e cronologia della pagina, e i file che usa sul disco; dalla più pesante. */
    @Test
    fun theSizeCountsTextHistoryAndFiles() = runBlocking {
        val store = PageImageStore(context)
        val image = "prova.bin"
        store.fileFor(image).apply { parentFile?.mkdirs() }.writeBytes(ByteArray(5_000) { 1 })
        repo.createPage(PageEntity(id = "piccola", title = "Piccola"))
        repo.saveBlock(BlockEntity(id = "t", pageId = "piccola", textJson = """[{"text":"ciao"}]""", orderIndex = 0))
        repo.createPage(PageEntity(id = "grande", title = "Grande"))
        repo.saveBlock(BlockEntity(id = "f", pageId = "grande", type = BlockType.IMAGE, textJson = "[]", attrsJson = BlockAttrs.encode(BlockAttrs(file = image)), orderIndex = 0))
        repo.saveBlock(BlockEntity(id = "tab", pageId = "grande", type = BlockType.TABLE, tableRows = 1, tableCols = 1, orderIndex = 1))
        repo.setTableCellText("tab", 0, 0, "x".repeat(300))
        db.pageVersionDao().insert(PageVersionEntity(pageId = "grande", at = 1L, reason = VersionReason.CLOSED, title = "Grande", lines = 1, words = 1, hash = "h", content = ByteArray(700)))

        val sizes = measurePages(db, store)
        val big = sizes.first()
        assertEquals("la più pesante per prima", "grande", big.page.id)
        assertEquals("il file dell'immagine", store.fileFor(image).length(), big.fileBytes)
        assertTrue("la cella e la cronologia: ${big.dataBytes}", big.dataBytes >= 300 + 700)
        val small = sizes.single { it.page.id == "piccola" }
        assertEquals(0L, small.fileBytes)
        assertTrue("il testo, in byte: ${small.dataBytes}", small.dataBytes >= """[{"text":"ciao"}]""".length)

        // La finestra di Settings si apre e mostra le pagine (30/11/2026, trovato dall'utente: sul PC si bloccava,
        // "Asking for intrinsic measurements of SubcomposeLayout layouts is not supported").
        val scene = runBlocking(Dispatchers.Main) {
            ImageComposeScene(width = 900, height = 800, density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context) {
                    // Il conto già fatto qui sopra: qui si prova la finestra, che con l'elenco dentro si bloccava.
                    NotionLocalTheme { PageSizesDialog(onDismiss = {}, measure = { sizes }) }
                }
            }
        }
        try {
            var labels = emptyList<String>()
            val end = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < end && "Grande" !in labels) {
                labels = runBlocking(Dispatchers.Main) {
                    scene.render(System.nanoTime())
                    scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                        .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { t -> t.text } }
                }
                Thread.sleep(50)
            }
            assertTrue("le pagine nella finestra: $labels", "Grande" in labels && "Piccola" in labels)
            assertTrue("e il loro peso: $labels", labels.any { it.endsWith("KB") || it.endsWith("B") })
        } finally {
            runBlocking(Dispatchers.Main) { scene.close() }
        }
    }
}
