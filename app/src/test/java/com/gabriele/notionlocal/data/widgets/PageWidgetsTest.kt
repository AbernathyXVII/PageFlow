package com.gabriele.notionlocal.data.widgets

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** **I widget delle pagine** (dal 02/12/2026): suoi, fuori dalla barra laterale, e rifatti dall'altro dispositivo. */
@RunWith(RobolectricTestRunner::class)
class PageWidgetsTest {

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppSettings.init(context)
        WidgetStore.init(context)
    }

    private fun sidebarIds() = WidgetStore.state.sidebarWidgets.map { it.id }

    @Test
    fun aPageWidgetIsNotInTheSidebarAndACopyKeepsTheSettings() {
        WidgetStore.add(WidgetKind.COUNTER)
        val counter = WidgetStore.state.widgets.last() as CounterWidget
        WidgetStore.renameCounter(counter.id, "Caffè")

        val fresh = WidgetStore.addToPage(WidgetKind.LIFE_PROGRESS)
        val copy = WidgetStore.addToPage(WidgetKind.COUNTER, copyOf = counter.id) as CounterWidget

        assertTrue(counter.id in sidebarIds())
        assertFalse(fresh.id in sidebarIds())
        assertFalse(copy.id in sidebarIds())
        assertTrue(WidgetStore.state.widgets.any { it.id == fresh.id })
        assertEquals("Caffè", copy.name)
        // La copia è sua: cambiarla non cambia quello della barra laterale.
        WidgetStore.changeCounter(copy.id, +1)
        assertEquals(0, (WidgetStore.state.widgets.first { it.id == counter.id } as CounterWidget).value)
    }

    @Test
    fun theOtherDeviceMakesTheWidgetFromTheBlock() {
        val made = CounterWidget(name = "Arrivato")
        val ref = WidgetRef(made.id, WidgetStore.snapshotOf(made))
        WidgetStore.ensure(ref)
        WidgetStore.ensure(ref)
        assertEquals(1, WidgetStore.state.widgets.count { it.id == made.id })
        assertEquals("Arrivato", (WidgetStore.state.widgets.first { it.id == made.id } as CounterWidget).name)
        assertFalse(made.id in sidebarIds())
    }

    @Test
    fun movingInTheSidebarSkipsThePageWidgets() {
        WidgetStore.add(WidgetKind.STOPWATCH)
        val first = WidgetStore.state.widgets.last().id
        WidgetStore.addToPage(WidgetKind.TIMER)
        WidgetStore.add(WidgetKind.STOPWATCH)
        val second = WidgetStore.state.widgets.last().id
        WidgetStore.move(second, -1)
        val order = sidebarIds()
        assertTrue(order.indexOf(second) == order.indexOf(first) - 1)
    }
}
