package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.ui.screen.PageComments
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * **Il commento mandato si vede subito** (11/12/2026, trovato dall'utente nel collaudo: "uno scattino [...] come
 * creasse in ritardo di pochissimi millisecondi la finestra del commento"): il campo se ne andava e il commento
 * arrivava solo col database. Qui la pagina data al commento non cambia mai, come prima che il database risponda:
 * il commento c'è lo stesso al fotogramma dopo l'Invio.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCommentAtOnceTest {
    private val dir: File = Files.createTempDirectory("pageflow-comment-now").toFile()
    private val context = DesktopContext(dir)

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    @Test
    fun theSentCommentShowsBeforeTheDatabaseAnswers() {
        AppSettings.init(context)
        val repository = PageRepository(AppDatabase.getInstance(context))
        val page = PageEntity(id = "p", title = "Pagina")
        runBlocking { repository.createPage(page) }
        val request = mutableIntStateOf(0)
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 600, height = 400, density = Density(1f)) {
                NotionLocalTheme {
                    Box(Modifier.fillMaxSize()) {
                        PageComments(page = page, editable = true, repository = repository, addRequest = request.intValue)
                    }
                }
            }
        }
        var time = 0L
        fun frames(count: Int) = repeat(count) {
            onWindowThread { scene.render(time) }
            time += 100_000_000L
            Thread.sleep(30)
        }
        fun shows(text: String) = onWindowThread {
            scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } == text
            }
        }
        try {
            frames(5)
            request.intValue++
            frames(8)
            "Subito".forEach { char ->
                onWindowThread {
                    val awt = java.awt.event.KeyEvent(java.awt.Canvas(), java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, char)
                    scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = awt))
                }
                frames(1)
            }
            onWindowThread {
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            }
            frames(1)
            assertTrue("il commento si vede subito, senza aspettare il database", shows("Subito"))
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
