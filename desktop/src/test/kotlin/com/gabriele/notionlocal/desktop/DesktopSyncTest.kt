package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.buildAppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.VersionReason
import com.gabriele.notionlocal.data.notify.ReminderAlarms
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.sync.SyncConfirm
import com.gabriele.notionlocal.data.sync.SyncDatabase
import com.gabriele.notionlocal.data.sync.SyncDiscovery
import com.gabriele.notionlocal.data.sync.SyncException
import com.gabriele.notionlocal.data.sync.SyncPrompts
import com.gabriele.notionlocal.data.sync.SyncServer
import com.gabriele.notionlocal.data.sync.SyncResult
import com.gabriele.notionlocal.data.sync.SyncSession
import com.gabriele.notionlocal.data.sync.SyncSide
import com.gabriele.notionlocal.data.sync.SyncStore
import com.gabriele.notionlocal.data.sync.WifiSync
import com.gabriele.notionlocal.platform.DesktopContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files

/**
 * **La sincronizzazione Wi‑Fi** (dal 10/11/2026) fra due PageFlow finti sullo
 * stesso PC, ognuno col suo database e la sua cartella, attraverso una vera
 * connessione (127.0.0.1): l'abbinamento col codice, le pagine e i file
 * nuovi dalle due parti, le modifiche, un conflitto (vince l'ultima, l'altra
 * resta nella cronologia) e una pagina cancellata (dall'altra parte va nel
 * cestino). Alla fine, una sincronizzazione senza novità non manda niente.
 */
class DesktopSyncTest {
    private class Device(name: String) {
        val dir: File = Files.createTempDirectory("pageflow-sync-$name").toFile()
        val db: AppDatabase = buildAppDatabase(DesktopContext(dir))
        val repo = PageRepository(db)
        val files = File(dir, "page-images").apply { mkdirs() }
        val side = SyncSide(db, files, SyncStore(File(dir, "sync.json")), name)
        val codes = ArrayList<String>()
        val confirm = SyncConfirm { _, code -> codes += code; true }

        suspend fun page(id: String, vararg lines: String) {
            repo.createPage(PageEntity(id = id, title = id))
            lines.forEachIndexed { i, text -> repo.saveBlock(BlockEntity(id = "$id-$i", pageId = id, textJson = """[{"text":"$text"}]""", orderIndex = i)) }
        }

        suspend fun texts(pageId: String): List<String> =
            db.blockDao().getBlocksForPageOnce(pageId).sortedBy { it.orderIndex }.map { it.textJson.substringAfter("\"text\":\"").substringBefore("\"") }

        suspend fun setText(pageId: String, index: Int, text: String) {
            val block = db.blockDao().getBlocksForPageOnce(pageId).single { it.orderIndex == index }
            repo.saveBlock(block.copy(textJson = """[{"text":"$text"}]"""))
        }
    }

    private val phone = Device("telefono")
    private val pc = Device("pc")

    @After
    fun tearDown() {
        phone.db.close()
        pc.db.close()
    }

    private fun sync(): Pair<SyncResult, SyncResult?> = runBlocking {
        ServerSocket(0).use { server ->
            val answered = async(Dispatchers.IO) { SyncSession.serve(pc.side, server.accept(), pc.confirm) }
            val result = SyncSession.runClient(phone.side, "127.0.0.1", server.localPort, phone.confirm)
            result to answered.await()
        }
    }

    /**
     * **Il telefono trova il PC da solo**: il PC che aspetta (`SyncServer`)
     * risponde alla domanda mandata a tutta la rete, e la sincronizzazione
     * parte all'indirizzo e alla porta della risposta. Il codice sul PC lo
     * conferma chi guarda `SyncPrompts`, come la finestra di PageFlow.
     */
    @Test
    fun thePhoneFindsThePcOnTheNetwork() = runBlocking<Unit> {
        pc.page("lavoro", "riunione")
        assertTrue(SyncServer.start(pc.side))
        val answering = launch(Dispatchers.IO) {
            SyncPrompts.current.collect { request -> request?.answer?.complete(true) }
        }
        try {
            val found = SyncDiscovery.search(waitMs = 1_500).single { it.name == "pc" }
            val result = SyncSession.runClient(phone.side, found.host, found.port, phone.confirm)
            assertEquals(1, result.received)
            assertEquals(listOf("riunione"), phone.texts("lavoro"))
            assertEquals("telefono", pc.side.store.load().peers.single().name)
        } finally {
            answering.cancel()
            SyncServer.stop()
        }
    }

    /**
     * **Il tasto "Sincronizza col telefono" del PC** (chiesto dall'utente il
     * 10/11/2026): il PC lo chiede al telefono abbinato, all'indirizzo
     * dell'ultima volta, e il telefono che ascolta parte da solo e porta a
     * casa la pagina nuova del PC.
     */
    @Test
    fun thePcAsksThePhoneToSync() = runBlocking<Unit> {
        sync()
        assertEquals("127.0.0.1", pc.side.store.load().peers.single().address)
        pc.page("nuova", "ciao")
        assertTrue(SyncServer.start(pc.side))
        WifiSync.listenForPc(phone.side)
        try {
            assertTrue(SyncServer.askPhones(pc.side))
            val done = withTimeout(30_000) { WifiSync.status.first { it is WifiSync.Status.Done || it is WifiSync.Status.Failed } }
            assertTrue("$done", done is WifiSync.Status.Done)
            assertEquals(listOf("ciao"), phone.texts("nuova"))
        } finally {
            WifiSync.stopListening()
            SyncServer.stop()
        }
    }

    /**
     * **"Sync automatically"** (01/12/2026, chiesto dall'utente): partita da sola, la sincronizzazione non abbina
     * mai un PC che non ci conosce (sul PC non si apre la finestra del codice); col PC abbinato porta a casa
     * quello che è cambiato là, senza chiedere niente.
     */
    @Test
    fun theAutomaticSyncNeverAsksForTheCode() = runBlocking<Unit> {
        pc.page("lavoro", "riunione")
        assertTrue(SyncServer.start(pc.side))
        val asked = ArrayList<String>()
        val watching = launch(Dispatchers.IO) { SyncPrompts.current.collect { request -> request?.let { asked += it.code; it.answer.complete(false) } } }
        try {
            // Mai abbinati: da sola non trova "il suo" PC, e non prova con gli altri.
            WifiSync.start(phone.side, auto = true)
            val first = withTimeout(30_000) { WifiSync.status.first { it is WifiSync.Status.Done || it is WifiSync.Status.Failed } }
            assertEquals(WifiSync.Status.Failed(WifiSync.Problem.NOT_FOUND), first)
            // Anche andando dritta al PC che aspetta: si ferma prima del codice.
            val found = SyncDiscovery.search(waitMs = 1_500).single { it.name == "pc" }
            val refused = runCatching { SyncSession.runClient(phone.side, found.host, found.port, phone.confirm, allowPairing = false) }
            assertEquals(SyncException.Reason.PAIRING_LOST, (refused.exceptionOrNull() as? SyncException)?.reason)
            assertTrue("il telefono non ha visto il codice: ${phone.codes}", phone.codes.isEmpty())
            assertTrue("il PC non ha chiesto il codice: $asked", asked.isEmpty())

            // Abbinati col tasto, una pagina nuova sul PC arriva da sola.
            sync()
            pc.page("nuova", "ciao")
            WifiSync.start(phone.side, auto = true)
            val second = withTimeout(30_000) {
                WifiSync.status.first { it is WifiSync.Status.Done || (it is WifiSync.Status.Failed && it != first) }
            }
            assertTrue("$second", second is WifiSync.Status.Done)
            assertEquals(listOf("ciao"), phone.texts("nuova"))
            assertTrue("e mai il codice: $asked", asked.isEmpty())
        } finally {
            watching.cancel()
            WifiSync.stopListening()
            SyncServer.stop()
        }
    }

    /**
     * **Una pagina nuova nel menu principale da tutte e due le parti**: il
     * menu è cambiato di qua e di là, e si unisce riga per riga: tutti e due
     * i menu hanno tutti e due i collegamenti, uno dopo l'altro, senza
     * conflitti. Un altro giro non cambia più niente.
     */
    @Test
    fun newPagesOnBothSidesKeepTheirPlace() = runBlocking<Unit> {
        for (device in listOf(phone, pc)) device.repo.createPage(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space", updatedAt = 1))
        sync()
        phone.page("idea", "una cosa")
        phone.repo.saveBlock(BlockEntity(pageId = PageEntity.ROOT_PAGE_ID, type = BlockType.PAGE_LINK, linkedPageId = "idea", orderIndex = 0))
        pc.page("lista", "un'altra")
        pc.repo.saveBlock(BlockEntity(pageId = PageEntity.ROOT_PAGE_ID, type = BlockType.PAGE_LINK, linkedPageId = "lista", orderIndex = 0))
        pc.db.pageDao().update(pc.db.pageDao().getById(PageEntity.ROOT_PAGE_ID)!!.copy(updatedAt = System.currentTimeMillis() + 60_000))
        val (round, _) = sync()
        assertEquals(0, round.conflicts)
        for (device in listOf(phone, pc)) {
            val links = device.db.blockDao().getBlocksForPageOnce(PageEntity.ROOT_PAGE_ID).sortedBy { it.orderIndex }.mapNotNull { it.linkedPageId }
            assertEquals(listOf("idea", "lista"), links)
        }
        val (again, _) = sync()
        assertEquals(0, again.sent)
        assertEquals(0, again.received)
    }

    /**
     * **La stessa pagina cambiata da tutte e due le parti si unisce riga per
     * riga** (chiesto dall'utente il 10/11/2026): sul telefono una riga
     * cambiata e una cancellata, sul PC un'altra riga cambiata e una nuova in
     * fondo. Dopo, tutti e due hanno tutte le modifiche, e niente conflitti.
     */
    @Test
    fun aPageChangedOnBothSidesKeepsEveryChange() = runBlocking<Unit> {
        phone.page("spesa", "latte", "pane", "uova")
        sync()
        phone.setText("spesa", 0, "latte di soia")
        phone.db.blockDao().delete(phone.db.blockDao().getBlocksForPageOnce("spesa").single { it.orderIndex == 2 })
        pc.setText("spesa", 1, "pane nero")
        pc.repo.saveBlock(BlockEntity(id = "spesa-3", pageId = "spesa", textJson = """[{"text":"caffè"}]""", orderIndex = 3))
        val (merged, _) = sync()
        assertEquals(0, merged.conflicts)
        assertEquals(listOf("latte di soia", "pane nero", "caffè"), phone.texts("spesa"))
        assertEquals(listOf("latte di soia", "pane nero", "caffè"), pc.texts("spesa"))
        assertEquals(SyncDatabase.manifest(phone.db).mapValues { it.value.hash }, SyncDatabase.manifest(pc.db).mapValues { it.value.hash })
    }

    /**
     * **Una notifica nata sul PC suona anche sul telefono** (30/11/2026, trovato dall'utente: "Download Kiwix data"
     * non è arrivata): arrivata con la sincronizzazione, la sveglia si rimette (`ReminderAlarms`); prima restava
     * ferma alle notifiche di prima. Un giro senza novità non la tocca.
     */
    @Test
    fun aNotificationFromThePcSetsTheAlarmHere() = runBlocking<Unit> {
        sync()
        var reschedules = 0
        ReminderAlarms.register { reschedules++ }
        try {
            pc.repo.createPage(PageEntity(id = "kiwix", title = "Kiwix"))
            pc.repo.saveBlock(
                BlockEntity(id = "kiwix-n", pageId = "kiwix", type = BlockType.NOTIFICATION, textJson = """[{"text":"Download Kiwix data"}]""",
                    orderIndex = 0, notifyAt = System.currentTimeMillis() + 3_600_000)
            )
            sync()
            assertEquals(BlockType.NOTIFICATION, phone.db.blockDao().getBlocksForPageOnce("kiwix").single().type)
            assertTrue("la sveglia rimessa dopo la sincronizzazione", reschedules >= 1)
            val before = reschedules
            sync()
            assertEquals("niente di nuovo, niente sveglia", before, reschedules)
        } finally {
            ReminderAlarms.register {}
        }
    }

    @Test
    fun phoneAndPcEndUpWithTheSamePages() = runBlocking<Unit> {
        phone.page("spesa", "latte", "pane")
        File(phone.files, "foto.img").writeBytes(ByteArray(200_000) { (it % 251).toByte() })
        pc.page("lavoro", "riunione")
        File(pc.files, "nota.m4a").writeBytes(byteArrayOf(1, 2, 3))

        // La prima volta: l'abbinamento, e lo stesso codice sui due schermi.
        val (first, served) = sync()
        assertEquals(1, phone.codes.size)
        assertEquals(phone.codes, pc.codes)
        assertEquals("pc", first.otherName)
        assertNotNull(served)
        assertEquals(listOf("latte", "pane"), pc.texts("spesa"))
        assertEquals(listOf("riunione"), phone.texts("lavoro"))
        assertTrue(File(pc.files, "foto.img").readBytes().contentEquals(File(phone.files, "foto.img").readBytes()))
        assertEquals(3, File(phone.files, "nota.m4a").length())
        assertEquals(SyncDatabase.manifest(phone.db).mapValues { it.value.hash }, SyncDatabase.manifest(pc.db).mapValues { it.value.hash })

        // Una modifica per parte: ognuna arriva dall'altra.
        phone.setText("spesa", 1, "pane integrale")
        pc.setText("lavoro", 0, "riunione alle 10")
        val (second, _) = sync()
        assertEquals(1, phone.codes.size)
        assertEquals(1, second.sent)
        assertEquals(1, second.received)
        assertEquals(listOf("latte", "pane integrale"), pc.texts("spesa"))
        assertEquals(listOf("riunione alle 10"), phone.texts("lavoro"))

        // Tutte e due cambiano la stessa riga: vince l'ultima, e la prima resta nella cronologia.
        phone.setText("spesa", 0, "latte di soia")
        phone.db.pageDao().update(phone.db.pageDao().getById("spesa")!!.copy(updatedAt = 1_000))
        pc.setText("spesa", 0, "latte intero")
        pc.db.pageDao().update(pc.db.pageDao().getById("spesa")!!.copy(updatedAt = System.currentTimeMillis() + 60_000))
        val (third, _) = sync()
        // La riga, e la pagina stessa (qui le è stata cambiata a mano l'ora dell'ultima modifica).
        assertEquals(2, third.conflicts)
        assertEquals(listOf("latte intero", "pane integrale"), phone.texts("spesa"))
        assertEquals(listOf("latte intero", "pane integrale"), pc.texts("spesa"))
        val history = phone.db.pageVersionDao().observeForPage("spesa").first()
        assertTrue("la versione del telefono resta nella cronologia", history.any { it.reason == VersionReason.BEFORE_SYNC })

        // Cancellata per sempre sul telefono: sul PC va nel cestino.
        phone.repo.moveToTrash("lavoro")
        phone.repo.deletePermanently("lavoro")
        sync()
        assertNull(phone.db.pageDao().getById("lavoro"))
        assertNotNull(pc.db.pageDao().getById("lavoro")?.trashedAt)

        // Niente di nuovo: niente da mandare, e il cestino del PC non torna sul telefono.
        val (quiet, _) = sync()
        assertEquals(0, quiet.sent)
        assertEquals(0, quiet.received)
        assertNull(phone.db.pageDao().getById("lavoro"))
    }
}
