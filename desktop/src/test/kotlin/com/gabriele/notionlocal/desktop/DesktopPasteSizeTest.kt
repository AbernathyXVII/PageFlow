package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.entity.RichTextSpan
import com.gabriele.notionlocal.ui.screen.htmlStyleRuns
import com.gabriele.notionlocal.ui.screen.linesMarker
import com.gabriele.notionlocal.ui.screen.matchStyles
import com.gabriele.notionlocal.ui.screen.spansToHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * **Il font size di un testo copiato in PageFlow c'è anche incollato** (01/12/2026, trovato dall'utente: incollando
 * un titolo copiato da un'altra pagina, la sua grandezza non c'era più).
 */
class DesktopPasteSizeTest {
    @Test
    fun theSizeGoesThroughTheClipboard() {
        val spans = listOf(RichTextSpan(text = "Titolo grande", size = 20, font = "GARAMOND"), RichTextSpan(text = " normale"))
        // Come la scrive la copia di PageFlow: l'HTML col corpo, e il segno di PageFlow in fondo.
        val html = spansToHtml(spans) + linesMarker(listOf(null))
        val styles = matchStyles(htmlStyleRuns(html, fromPageFlow = true), "Titolo grande normale")
        assertEquals(1, styles.size)
        assertEquals(20, styles.single().size)
        assertEquals("GARAMOND", styles.single().font)
        assertEquals(0 until 13, styles.single().start until styles.single().end)
        // Da un'altra app (senza il segno) i px non sono il corpo di PageFlow: non si leggono così.
        assertNull(htmlStyleRuns("<span style=\"font-size:20px\">Titolo</span>").singleOrNull()?.size)
    }
}
