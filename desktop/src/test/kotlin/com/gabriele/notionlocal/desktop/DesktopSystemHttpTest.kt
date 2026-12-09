package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.widgets.systemGet
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * **Il curl di Windows per le domande che Yahoo rifiuta a Java** (dal 09/12/2026): un file locale al posto di
 * internet, per provare la strada senza rete.
 */
class DesktopSystemHttpTest {

    @Test
    fun curlBringsTheAnswerAndRespectsTheLimit() {
        val file = File.createTempFile("pageflow-answer", ".json").apply { writeText("""{"spark":{"result":[]}}""") }
        try {
            val url = "file:///" + file.absolutePath.replace('\\', '/')
            assertArrayEquals(file.readBytes(), systemGet(url, "application/json", "PageFlow test", 1024))
            assertNull("più grande del limite", systemGet(url, "application/json", "PageFlow test", 4))
            assertNull("un file che non c'è", systemGet(url + ".missing", "application/json", "PageFlow test", 1024))
        } finally {
            file.delete()
        }
    }
}
