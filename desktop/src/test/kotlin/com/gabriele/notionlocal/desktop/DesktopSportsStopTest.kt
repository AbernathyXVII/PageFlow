package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.widgets.SportCompetition
import com.gabriele.notionlocal.data.widgets.SportsUpdates
import com.gabriele.notionlocal.data.widgets.SportsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **La freccia dello sport si ferma** (dal 10/12/2026, trovato dall'utente sul telefono: girava a lungo senza poterla
 * fermare): uno scaricamento appeso smette quando la si tocca, e la freccia torna ferma.
 */
class DesktopSportsStopTest {
    @Test
    fun aStuckDownloadStopsWhenTheArrowIsTouched() = runBlocking(Dispatchers.Main) {
        val competition = SportCompetition(id = "stuck", sport = "soccer", league = "ita.1", name = "Serie A")
        val widget = SportsWidget(id = "stop-test", competitions = listOf(competition))
        var ended = false
        // Una domanda che non risponde mai, come con una rete bloccata.
        SportsUpdates.launchFor(competition.id) {
            try {
                awaitCancellation()
            } finally {
                ended = true
            }
        }
        yield()
        assertTrue("la freccia non gira", SportsUpdates.busy(widget))
        SportsUpdates.stop(widget)
        yield()
        assertFalse("la freccia gira ancora", SportsUpdates.busy(widget))
        assertTrue("lo scaricamento non è stato lasciato", ended)
    }
}
