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
import com.gabriele.notionlocal.data.entity.RecurrenceEnd
import com.gabriele.notionlocal.data.entity.RecurrenceFreq
import com.gabriele.notionlocal.data.entity.encodeDateRange
import com.gabriele.notionlocal.data.entity.parseDateRange
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.navigation.LocalShortcuts
import com.gabriele.notionlocal.ui.navigation.Shortcuts
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/**
 * **La settimana a ore e i blocchi trascinati col mouse** (21/12/2026, chiesto dall'utente: "spostare i
 * blocchi degli eventi nel calendario in vista Week, come fa Google Calendar … quarto d'ora per quarto
 * d'ora"): un evento di lunedì dalle 10 alle 11, trascinato in fondo a destra e giù di 80 minuti, finisce
 * domenica alle 11:15 — il quarto d'ora più vicino — e dura ancora un'ora.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCalendarWeekDragTest {
    private val dir: File = Files.createTempDirectory("pageflow-weekdrag").toFile()
    private val context = DesktopContext(dir)
    private val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    private class ScreenOwner : LifecycleOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore = ViewModelStore()
    }

    private fun millis(at: LocalDateTime) = at.atZone(AppSettings.zoneId).toInstant().toEpochMilli()
    private fun local(millis: Long) = Instant.ofEpochMilli(millis).atZone(AppSettings.zoneId).toLocalDateTime()

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        val db = AppDatabase.getInstance(context)
        db.pageDao().insert(PageEntity(id = "data", title = "Data", isDatabase = true, databaseLayout = DatabaseLayout.CALENDAR, calendarMode = CalendarMode.WEEK))
        db.databaseDao().insertColumn(DatabaseColumnEntity(id = "quando", pageId = "data", name = "Date", type = ColumnType.DATE, orderIndex = 0))
        db.databaseDao().insertRow(DatabaseRowEntity(id = "r", pageId = "data", title = "Riunione", orderIndex = 0))
        val value = encodeDateRange(millis(monday.atTime(10, 0)), millis(monday.atTime(11, 0)), hasTime = true)
        db.databaseDao().insertCell(DatabaseCellEntity(rowId = "r", columnId = "quando", value = value))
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

    private fun ImageComposeScene.shot(name: String) {
        val bitmap = onWindowThread { Bitmap.makeFromImage(render(time)) }
        File("build/desktop-screenshots").mkdirs()
        File("build/desktop-screenshots", "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun ImageComposeScene.nodes(): List<Pair<String, Rect>> = onWindowThread {
        semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.mapNotNull { node ->
            (node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(""))?.let { it to node.boundsInRoot }
        }
    }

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

    private fun range(row: String = "r") = runBlocking {
        parseDateRange(AppDatabase.getInstance(context).databaseDao().getCell(row, "quando")?.value.orEmpty())!!
    }

    private fun color() = runBlocking { AppDatabase.getInstance(context).databaseDao().getRowById("r")?.eventColor }
    private fun rows() = runBlocking { AppDatabase.getInstance(context).databaseDao().getRowsForPageOnce("data") }

    // I tasti della finestra del PC, come in `DesktopCellFillTest`.
    private val window = Shortcuts()
    private fun ImageComposeScene.ctrl(k: Key): Boolean =
        onWindowThread { window.windowKey(KeyEvent(k, KeyEventType.KeyDown, isCtrlPressed = true)) }.also { frames(10) }

    private fun ImageComposeScene.waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError(what)
            frames(1)
        }
        frames(5)
    }

    /** Solo quelli sullo schermo: le settimane accanto sono già montate, fuori dai bordi. */
    private fun ImageComposeScene.visible(text: String) = nodes().filter { it.first == text && it.second.width > 0f && it.second.left >= 0f && it.second.right <= 1100f }

    private fun ImageComposeScene.click(text: String) {
        val at = nodes().lastOrNull { it.first == text }?.second?.center ?: throw AssertionError("manca \"$text\": ${nodes().map { it.first }}")
        mouse(PointerEventType.Move, at, pressed = false)
        mouse(PointerEventType.Press, at, pressed = true)
        mouse(PointerEventType.Release, at, pressed = false)
        frames(10)
    }

    private fun ImageComposeScene.drag(from: Offset, to: Offset) {
        mouse(PointerEventType.Move, from, pressed = false)
        mouse(PointerEventType.Press, from, pressed = true)
        for (step in 1..10) {
            mouse(PointerEventType.Move, from + (to - from) * (step / 10f), pressed = true)
            frames(1)
        }
        mouse(PointerEventType.Release, to, pressed = false)
        frames(10)
    }

    private fun scene(): ImageComposeScene {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 1100, height = 1800, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalPlatformContext provides context, LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner,
                    LocalShortcuts provides window
                ) {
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
        return scene
    }

    @Test
    fun aBlockDraggedToAnotherDayAndTimeSnapsToTheQuarter() {
        val scene = scene()
        try {
            scene.frames(40)
            scene.shot("calendar_week")
            val block = scene.nodes().singleOrNull { it.first == "Riunione" }?.second
                ?: throw AssertionError("manca il blocco: ${scene.nodes().map { it.first }}")
            val from = block.center
            scene.mouse(PointerEventType.Move, from, pressed = false)
            scene.mouse(PointerEventType.Press, from, pressed = true)
            // A piccoli passi, come una mano: in fondo a destra (domenica) e 80 minuti più giù.
            val to = Offset(scene.nodes().maxOf { it.second.right } - 5f, from.y + 80f)
            for (step in 1..10) {
                scene.mouse(PointerEventType.Move, from + (to - from) * (step / 10f), pressed = true)
                scene.frames(1)
            }
            scene.frames(3)
            scene.shot("calendar_week_drag")
            assertTrue("mentre si trascina si vede già l'ora nuova: ${scene.nodes().map { it.first }}", scene.nodes().any { it.first.contains("11:15") })
            assertEquals("e il blocco resta, sbiadito, al suo posto", 2, scene.nodes().count { it.first == "Riunione" })
            val faded = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
            val trace = faded.getColor(block.left.toInt() + 3, block.center.y.toInt() + 12) and 0xFF
            val empty = faded.getColor(block.left.toInt() + 3, block.top.toInt() + 200) and 0xFF
            assertTrue("il blocco sbiadito si vede ($trace contro $empty)", trace > empty)
            scene.mouse(PointerEventType.Release, to, pressed = false)
            scene.frames(10)
            scene.shot("calendar_week_dropped")

            val moved = range()
            assertEquals(monday.plusDays(6).atTime(11, 15), local(moved.start))
            assertEquals("la stessa durata", monday.plusDays(6).atTime(12, 15), local(moved.end!!))
            assertTrue("sempre con l'ora", moved.hasTime)
            val dropped = scene.nodes().single { it.first == "Riunione" }.second
            assertTrue("il blocco è nella colonna di domenica, a destra: $dropped", dropped.left > block.right + 500)

            // Ctrl+Z lo rimette dov'era e Ctrl+Y di nuovo dove l'ho lasciato (21/12/2026, chiesto dall'utente).
            assertTrue(scene.ctrl(Key.Z))
            scene.waitFor("Ctrl+Z: di nuovo lunedì alle 10") { local(range().start) == monday.atTime(10, 0) }
            assertEquals(monday.atTime(11, 0), local(range().end!!))
            assertTrue(scene.ctrl(Key.Y))
            scene.waitFor("Ctrl+Y: di nuovo domenica alle 11:15") { local(range().start) == monday.plusDays(6).atTime(11, 15) }
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /**
     * **Il colore dal clic destro** (21/12/2026, chiesto dall'utente: "colorare i blocchi degli eventi …
     * come fa Google Calendar"): il clic destro su un blocco apre le azioni con i colori in cima; scelto
     * Tomato, la finestra si chiude e il blocco è rosso.
     */
    @Test
    fun rightClickColorsTheBlock() {
        val scene = scene()
        try {
            scene.frames(40)
            val block = scene.nodes().single { it.first == "Riunione" }.second
            scene.mouse(PointerEventType.Move, block.center, pressed = false)
            scene.mouse(PointerEventType.Press, block.center, pressed = true, right = true)
            scene.mouse(PointerEventType.Release, block.center, pressed = false, right = true)
            scene.frames(10)
            scene.shot("calendar_week_colors")
            val tomato = scene.nodes().singleOrNull { it.first == "Tomato" }?.second
                ?: throw AssertionError("mancano i colori: ${scene.nodes().map { it.first }}")
            scene.mouse(PointerEventType.Move, tomato.center, pressed = false)
            scene.mouse(PointerEventType.Press, tomato.center, pressed = true)
            scene.mouse(PointerEventType.Release, tomato.center, pressed = false)
            scene.frames(15)
            scene.shot("calendar_week_tomato")
            assertEquals("#D50000", runBlocking { AppDatabase.getInstance(context).databaseDao().getRowById("r")?.eventColor })
            assertTrue("la finestra si è chiusa", scene.nodes().none { it.first == "Tomato" })
            val bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }
            val pixel = bitmap.getColor(block.left.toInt() - 2, block.center.y.toInt())
            assertTrue("il blocco è rosso: ${Integer.toHexString(pixel)}", (pixel shr 16 and 0xFF) > 180 && (pixel shr 8 and 0xFF) < 60)

            // Anche il colore: Ctrl+Z quello di sempre, Ctrl+Y di nuovo Tomato (chiesto dall'utente).
            assertTrue(scene.ctrl(Key.Z))
            scene.waitFor("Ctrl+Z: il colore di sempre") { color() == null }
            assertTrue(scene.ctrl(Key.Y))
            scene.waitFor("Ctrl+Y: di nuovo Tomato") { color() == "#D50000" }
        } finally {
            onWindowThread { scene.close() }
        }
    }

    /**
     * **Un evento che si ripete, trascinato** (21/12/2026, chiesto dall'utente: "non posso spostare quelli futuri", e
     * scelto "come Google"): ogni mercoledì dalle 18 alle 19, da una settimana fa. Trascinata a giovedì la volta di
     * questa settimana, si chiede quali volte spostare: "Cancel" la lascia dov'era; "This event" ne fa una riga a parte
     * e la regola salta il mercoledì, finché Ctrl+Z non toglie la copia; "This and following events" finisce la regola
     * martedì e una copia riparte giovedì; "All events" fa ogni giovedì.
     */
    @Test
    fun aRepeatingEventAsksWhichTimesToMove() {
        val wednesday = monday.plusDays(2)
        val thursday = monday.plusDays(3)
        val rule = Recurrence(RecurrenceFreq.WEEKLY, weekdays = setOf(DayOfWeek.WEDNESDAY))
        val original = encodeDateRange(
            millis(wednesday.minusWeeks(1).atTime(18, 0)), millis(wednesday.minusWeeks(1).atTime(19, 0)), hasTime = true, recurrence = rule
        )
        runBlocking {
            val dao = AppDatabase.getInstance(context).databaseDao()
            dao.insertRow(DatabaseRowEntity(id = "c", pageId = "data", title = "Corsa", orderIndex = 1))
            dao.insertCell(DatabaseCellEntity(rowId = "c", columnId = "quando", value = original))
        }
        fun stored() = runBlocking { AppDatabase.getInstance(context).databaseDao().getCell("c", "quando")!!.value }
        fun copyRow() = rows().singleOrNull { it.id != "r" && it.id != "c" }
        val scene = scene()
        try {
            scene.frames(40)
            fun dragToThursday() {
                val block = scene.visible("Corsa").singleOrNull()?.second
                    ?: throw AssertionError("una volta sola in questa settimana: ${scene.visible("Corsa")}")
                scene.drag(block.center, block.center + Offset(150f, 0f))
                assertTrue("si chiede quali volte: ${scene.nodes().map { it.first }}", scene.nodes().any { it.first == "Edit recurring event" })
            }

            dragToThursday()
            scene.shot("calendar_week_repeat_dialog")
            listOf("This event", "This and following events", "All events").forEach { label ->
                assertTrue("manca \"$label\"", scene.nodes().any { it.first == label })
            }
            scene.click("Cancel")
            scene.frames(10)
            assertEquals("Cancel: niente cambia", original, stored())
            assertEquals("e il blocco torna al suo posto", 1, scene.visible("Corsa").size)

            // "This event" (già scelta): una riga a parte giovedì, e la regola salta questo mercoledì.
            dragToThursday()
            scene.click("OK")
            scene.waitFor("la copia di giovedì") { copyRow()?.let { range(it.id).start } == millis(thursday.atTime(18, 0)) }
            val copy = range(copyRow()!!.id)
            assertEquals(millis(thursday.atTime(19, 0)), copy.end)
            assertNull("la copia non si ripete", copy.recurrence)
            assertEquals("con lo stesso nome", "Corsa", copyRow()!!.title)
            assertEquals(setOf(wednesday), range("c").recurrence!!.skipped)
            assertEquals("la regola parte sempre da una settimana fa", millis(wednesday.minusWeeks(1).atTime(18, 0)), range("c").start)
            scene.shot("calendar_week_repeat_this")
            assertTrue("e la si vede giovedì: ${scene.visible("Corsa")}", scene.visible("Corsa").single().second.left > 52f + 150f * 3)
            // Ctrl+Z toglie la copia e rimette la regola; Ctrl+Y le rifà.
            assertTrue(scene.ctrl(Key.Z))
            scene.waitFor("Ctrl+Z: niente copia") { copyRow() == null && stored() == original }
            assertTrue(scene.ctrl(Key.Y))
            scene.waitFor("Ctrl+Y: di nuovo la copia") { copyRow() != null && range("c").recurrence!!.skipped == setOf(wednesday) }
            assertTrue(scene.ctrl(Key.Z))
            scene.waitFor("di nuovo com'era") { copyRow() == null && stored() == original }

            // "This and following events": la regola finisce martedì, la copia ogni giovedì da questo.
            dragToThursday()
            scene.click("This and following events")
            scene.click("OK")
            scene.waitFor("la copia da giovedì in poi") { copyRow() != null }
            assertEquals(RecurrenceEnd.OnDate(wednesday.minusDays(1).toEpochDay()), range("c").recurrence!!.end)
            val following = range(copyRow()!!.id)
            assertEquals(millis(thursday.atTime(18, 0)), following.start)
            assertEquals(setOf(DayOfWeek.THURSDAY), following.recurrence!!.weekdays)
            assertEquals(RecurrenceEnd.Never, following.recurrence!!.end)
            assertTrue(scene.ctrl(Key.Z))
            scene.waitFor("di nuovo com'era") { copyRow() == null && stored() == original }

            // "All events": ogni giovedì, da una settimana fa, senza copie.
            dragToThursday()
            scene.click("All events")
            scene.click("OK")
            scene.waitFor("ogni giovedì") { range("c").recurrence!!.weekdays == setOf(DayOfWeek.THURSDAY) }
            assertEquals(millis(thursday.minusWeeks(1).atTime(18, 0)), range("c").start)
            assertNull("nessuna copia", copyRow())
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
