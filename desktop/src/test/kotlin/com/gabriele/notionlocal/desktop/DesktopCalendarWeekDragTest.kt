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
import com.gabriele.notionlocal.data.entity.encodeDateRange
import com.gabriele.notionlocal.data.entity.parseDateRange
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

    private fun range() = runBlocking {
        parseDateRange(AppDatabase.getInstance(context).databaseDao().getCell("r", "quando")?.value.orEmpty())!!
    }

    private fun scene(): ImageComposeScene {
        val factory = ViewModelFactory(context)
        val owner = ScreenOwner()
        val scene = onWindowThread {
            ImageComposeScene(width = 1100, height = 1800, density = Density(1f)) {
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
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
