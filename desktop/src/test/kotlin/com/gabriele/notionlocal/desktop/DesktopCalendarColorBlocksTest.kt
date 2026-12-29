package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.CalendarMode
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseCellEntity
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.Recurrence
import com.gabriele.notionlocal.data.entity.RecurrenceFreq
import com.gabriele.notionlocal.data.entity.encodeDateRange
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.repository.PageRepository.DuplicateTarget
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/**
 * **"Color blocks as" del calendario** (29/12/2026, chiesto dall'utente: "come faccio nella vista Board con l'opzione
 * Color columns … il blocco degli eventi … con lo stesso colore di un select o di una cella a scelta"): nel menu ≡,
 * sotto "Date property", si sceglie "One by one" o una proprietà Select o Color cell. Scelta "Priority", ogni blocco ha
 * il colore del suo tag — tutte le volte di un evento che si ripete, quello di tutto il giorno e le barre del mese — e la
 * tavolozza dei colori a mano sparisce; con "Shade" il colore della Color cell; tornando a "One by one" ritorna il colore
 * scelto a mano, che non si è perso.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCalendarColorBlocksTest {
    private val dir: File = Files.createTempDirectory("pageflow-colorblocks").toFile()
    private val context = DesktopContext(dir)
    private val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    private fun millis(at: LocalDateTime) = at.atZone(AppSettings.zoneId).toInstant().toEpochMilli()

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        val db = AppDatabase.getInstance(context)
        val dao = db.databaseDao()
        db.pageDao().insert(PageEntity(id = "data", title = "Data", isDatabase = true, databaseLayout = DatabaseLayout.CALENDAR, calendarMode = CalendarMode.WEEK))
        dao.insertColumn(DatabaseColumnEntity(id = "quando", pageId = "data", name = "Date", type = ColumnType.DATE, orderIndex = 0))
        dao.insertColumn(
            DatabaseColumnEntity(
                id = "pri", pageId = "data", name = "Priority", type = ColumnType.SELECT, orderIndex = 1,
                optionsJson = """[{"label":"Low","color":"$GREEN"},{"label":"Medium","color":"$YELLOW"},{"label":"High","color":"$RED"}]"""
            )
        )
        dao.insertColumn(DatabaseColumnEntity(id = "tinta", pageId = "data", name = "Shade", type = ColumnType.COLOR, orderIndex = 2))
        // Lunedì dalle 10 alle 11, col blu scelto a mano; High e, nella Color cell, Banana.
        dao.insertRow(DatabaseRowEntity(id = "r", pageId = "data", title = "Riunione", orderIndex = 0, eventColor = BLUE))
        dao.insertCell(DatabaseCellEntity(rowId = "r", columnId = "quando", value = encodeDateRange(millis(monday.atTime(10, 0)), millis(monday.atTime(11, 0)), hasTime = true)))
        dao.insertCell(DatabaseCellEntity(rowId = "r", columnId = "pri", value = "High"))
        dao.insertCell(DatabaseCellEntity(rowId = "r", columnId = "tinta", value = BANANA))
        // Ogni giorno dalle 12 alle 13, da una settimana fa: Low, e nessuna Color cell.
        dao.insertRow(DatabaseRowEntity(id = "c", pageId = "data", title = "Corsa", orderIndex = 1))
        val daily = encodeDateRange(millis(monday.minusWeeks(1).atTime(12, 0)), millis(monday.minusWeeks(1).atTime(13, 0)), hasTime = true, recurrence = Recurrence(RecurrenceFreq.DAILY))
        dao.insertCell(DatabaseCellEntity(rowId = "c", columnId = "quando", value = daily))
        dao.insertCell(DatabaseCellEntity(rowId = "c", columnId = "pri", value = "Low"))
        // Mercoledì tutto il giorno: Medium.
        dao.insertRow(DatabaseRowEntity(id = "f", pageId = "data", title = "Ferie", orderIndex = 2))
        dao.insertCell(DatabaseCellEntity(rowId = "f", columnId = "quando", value = encodeDateRange(millis(monday.plusDays(2).atStartOfDay()))))
        dao.insertCell(DatabaseCellEntity(rowId = "f", columnId = "pri", value = "Medium"))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
    private var time = 0L

    private fun ImageComposeScene.frames(count: Int) = repeat(count) {
        onWindowThread { render(time) }
        time += 100_000_000L
        Thread.sleep(30)
    }

    private fun ImageComposeScene.shot(name: String): Bitmap {
        val bitmap = onWindowThread { Bitmap.makeFromImage(render(time)) }
        File("build/desktop-screenshots").mkdirs()
        File("build/desktop-screenshots", "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        return bitmap
    }

    private fun ImageComposeScene.nodes(): List<Pair<String, Rect>> = onWindowThread {
        semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
            (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(""))?.let { it to node.boundsInRoot }
        }
    }

    /** Solo quelli sullo schermo: le settimane accanto sono già montate, fuori dai bordi. */
    private fun ImageComposeScene.visible(text: String) =
        nodes().filter { it.first == text && it.second.width > 0f && it.second.left >= 0f && it.second.right <= WIDTH && it.second.bottom <= HEIGHT }

    private fun ImageComposeScene.mouse(type: PointerEventType, at: Offset, pressed: Boolean, right: Boolean = false) = onWindowThread {
        sendPointerEvent(
            type, at, type = PointerType.Mouse,
            buttons = when {
                !pressed -> PointerButtons()
                right -> PointerButtons(isSecondaryPressed = true)
                else -> PointerButtons(isPrimaryPressed = true)
            },
            button = if (type == PointerEventType.Move) null else if (right) PointerButton.Secondary else PointerButton.Primary
        )
    }

    private fun ImageComposeScene.click(text: String, right: Boolean = false) {
        val at = nodes().lastOrNull { it.first == text }?.second?.center ?: throw AssertionError("manca \"$text\": ${nodes().map { it.first }}")
        mouse(PointerEventType.Move, at, pressed = false)
        mouse(PointerEventType.Press, at, pressed = true, right = right)
        mouse(PointerEventType.Release, at, pressed = false, right = right)
        frames(10)
    }

    private fun ImageComposeScene.escape() {
        onWindowThread {
            sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
            sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyUp))
        }
        frames(10)
    }

    private fun ImageComposeScene.waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError(what)
            frames(1)
        }
        frames(5)
    }

    /** Il colore dentro i blocchi col nome [text], subito a sinistra del nome (come in `DesktopCalendarWeekDragTest`). */
    private fun ImageComposeScene.blockColors(text: String, name: String): List<Int> {
        val bitmap = shot(name)
        return visible(text).map { (_, at) -> bitmap.getColor(at.left.toInt() - 2, at.center.y.toInt()) and 0xFFFFFF }
    }

    private fun near(pixel: Int, hex: String): Boolean {
        val rgb = hex.removePrefix("#").toInt(16)
        return listOf(16, 8, 0).all { shift -> abs((pixel shr shift and 0xFF) - (rgb shr shift and 0xFF)) <= 12 }
    }

    private fun ImageComposeScene.assertBlocks(text: String, hex: String, name: String, atLeast: Int = 1) {
        val colors = blockColors(text, name)
        assertTrue("\"$text\" si vede almeno $atLeast volte: ${colors.size}", colors.size >= atLeast)
        assertTrue("\"$text\" è $hex: ${colors.map { Integer.toHexString(it) }}", colors.all { near(it, hex) })
    }

    private fun page() = runBlocking { AppDatabase.getInstance(context).pageDao().getById("data")!! }

    /** Dal menu ≡, "Color blocks as" e poi [choice]; Esc chiude il riquadro. */
    private fun ImageComposeScene.colorBlocksAs(choice: String, column: String?) {
        click("Database settings")
        shot("color_blocks_menu")
        val root = nodes().map { it.first }
        assertTrue("la voce sotto Date property: $root", "Color blocks as" in root && "Date property" in root)
        click("Color blocks as")
        shot("color_blocks_choices")
        val offered = nodes().map { it.first }
        assertTrue("le scelte: $offered", offered.containsAll(listOf("One by one", "Priority", "Shade")))
        assertTrue("non la data: $offered", "Date" !in offered)
        click(choice)
        waitFor("scelta \"$choice\"") { page().calendarColorColumnId == column }
        escape()
    }

    @Test
    fun theBlocksTakeTheColorOfTheChosenProperty() {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = WIDTH.toInt(), height = HEIGHT.toInt(), density = Density(1f)) {
                CompositionLocalProvider(LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                    NotionLocalTheme {
                        Box(Modifier.fillMaxSize()) {
                            DatabaseViewScreen(
                                pageId = "data", factory = factory, onBack = {}, onOpenRowPage = {}, onOpenSearch = {},
                                onOpenUpdates = {}, onOpenPage = {}, onOpenDatabase = {}
                            )
                        }
                    }
                }
            }
        }
        try {
            scene.frames(40)
            // "One by one", come prima: il blu scelto a mano, e gli altri del colore di sempre.
            scene.assertBlocks("Riunione", BLUE, "color_blocks_one_by_one")
            assertTrue("la corsa non è verde", scene.blockColors("Corsa", "color_blocks_one_by_one").none { near(it, GREEN) })

            scene.colorBlocksAs("Priority", "pri")
            scene.assertBlocks("Riunione", RED, "color_blocks_priority")
            scene.assertBlocks("Corsa", GREEN, "color_blocks_priority", atLeast = 7)
            scene.assertBlocks("Ferie", YELLOW, "color_blocks_priority")
            // Le barre del mese: almeno una settimana di corse verdi. Solo quelle del mese mostrato, perché i giorni degli
            // altri mesi sono scuriti; la riunione e le ferie possono cadere lì, a seconda di quando gira la prova.
            scene.click("Month")
            scene.frames(20)
            val month = scene.blockColors("Corsa", "color_blocks_priority_month")
            assertTrue("corse verdi nel mese: ${month.map { Integer.toHexString(it) }}", month.count { near(it, GREEN) } >= 7)
            scene.click("Week")
            scene.frames(20)

            // Il clic destro: le azioni della riga senza la tavolozza, che qui non cambierebbe niente.
            scene.click("Riunione", right = true)
            val actions = scene.nodes().map { it.first }
            assertTrue("le azioni: $actions", "Edit event" in actions && "Tomato" !in actions)
            scene.escape()

            // La Color cell: Banana per la riunione, e il colore di sempre per la corsa che non ne ha.
            scene.colorBlocksAs("Shade", "tinta")
            scene.assertBlocks("Riunione", BANANA, "color_blocks_shade")
            assertTrue("la corsa non è più verde", scene.blockColors("Corsa", "color_blocks_shade").none { near(it, GREEN) })

            // Di nuovo "One by one": il blu scelto a mano non si era perso.
            scene.colorBlocksAs("One by one", null)
            scene.assertBlocks("Riunione", BLUE, "color_blocks_back")
            assertEquals(BLUE, runBlocking { AppDatabase.getInstance(context).databaseDao().getRowById("r")?.eventColor })
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /** Copiato il database, la copia colora i blocchi con la sua "Priority", non con quella dell'originale. */
    @Test
    fun aCopiedDatabaseColorsWithItsOwnProperty() = runBlocking {
        val db = AppDatabase.getInstance(context)
        db.pageDao().update(db.pageDao().getById("data")!!.copy(calendarColorColumnId = "pri"))
        val repo = PageRepository(db)
        // Un database che non sta in nessuna pagina si copia in fondo alla Home, che qui va creata.
        db.pageDao().insert(PageEntity(id = repo.homeId(), title = "Home"))
        val copyId = repo.duplicatePage("data", DuplicateTarget.NextToOriginal, "copy") { it }!!
        val priority = db.databaseDao().getColumnsForPageOnce(copyId).single { it.name == "Priority" }
        assertTrue("una colonna nuova", priority.id != "pri")
        assertEquals(priority.id, db.pageDao().getById(copyId)!!.calendarColorColumnId)
    }

    private companion object {
        const val WIDTH = 1100f
        const val HEIGHT = 1800f
        const val BLUE = "#039BE5"
        const val BANANA = "#F6BF26"
        const val GREEN = "#3F6F55"
        const val YELLOW = "#89692C"
        const val RED = "#984F49"
    }
}
