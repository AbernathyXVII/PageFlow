package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.widgets.WidgetKind
import com.gabriele.notionlocal.data.widgets.WidgetRef
import com.gabriele.notionlocal.data.widgets.WidgetStore
import com.gabriele.notionlocal.ui.screen.WidgetBlockContent
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** **Un widget nella pagina si ridimensiona** (dal 02/12/2026): la larghezza salvata, e la maniglia che la cambia. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h2400dp-xhdpi")
class WidgetBlockResizeTest {

    /** I widget che questo test aggiunge allo store, che è uno per tutta la JVM: tolti dopo, così non disturbano gli altri test. */
    private val before = mutableSetOf<String>()

    @Before
    fun rememberWidgets() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        com.gabriele.notionlocal.data.settings.AppSettings.init(context)
        com.gabriele.notionlocal.data.widgets.WidgetStore.init(context)
        before += com.gabriele.notionlocal.data.widgets.WidgetStore.state.widgets.map { it.id }
    }

    @After
    fun removeOwnWidgets() {
        com.gabriele.notionlocal.data.widgets.WidgetStore.state.widgets.filter { it.id !in before }
            .forEach { com.gabriele.notionlocal.data.widgets.WidgetStore.remove(it.id) }
    }

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theSavedWidthIsUsedAndTheHandleChangesIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppSettings.init(context)
        WidgetStore.init(context)
        val counter = WidgetStore.addToPage(WidgetKind.COUNTER)
        val block = BlockEntity(
            pageId = "page",
            type = BlockType.WIDGET,
            attrsJson = BlockAttrs.encode(BlockAttrs(widget = WidgetRef(counter.id), width = 0.75f))
        )
        val resized = mutableListOf<Float?>()
        compose.setContent {
            NotionLocalTheme {
                WidgetBlockContent(block = block, onLongPress = null, modifier = Modifier.width(400.dp), onResize = { resized += it })
            }
        }
        // La scheda è larga i tre quarti della pagina: il suo nome sta entro i 300 punti.
        val title = compose.onAllNodesWithText("Counter").onFirst().getBoundsInRoot()
        assertTrue("il widget dovrebbe stare nei primi 300 punti", title.right.value <= 300f)

        compose.onNodeWithContentDescription("Resize the widget").performTouchInput { swipeLeft(startX = centerX, endX = centerX - 200f) }
        compose.waitForIdle()
        assertEquals(1, resized.size)
        assertTrue("più stretto di prima: ${resized.single()}", resized.single()!! < 0.75f)
    }
}
