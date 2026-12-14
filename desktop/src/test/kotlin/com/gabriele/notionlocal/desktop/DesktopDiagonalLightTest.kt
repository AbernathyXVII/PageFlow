package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.ui.screen.DiagonalHeaderCell
import com.gabriele.notionlocal.ui.screen.LocalHeaderMenuRequest
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * **La luce sui titoli inclinati** (14/12/2026, chiesto dall'utente: «quando clicco con il mouse su PC su una cella
 * della proprietà diagonale venga fuori lo stesso colore di focus come quando si trovano orizzontali»): toccato il
 * titolo, si illumina la striscia inclinata della sua colonna, anche oltre la colonna, e niente fuori da lei.
 */
class DesktopDiagonalLightTest {

    private fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }

    @Test
    fun theTappedStripeLightsUp() {
        val request = mutableStateOf<String?>(null)
        var opened = 0
        val scene = onWindowThread {
            ImageComposeScene(width = 200, height = 100, density = Density(1f)) {
                NotionLocalTheme {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        CompositionLocalProvider(LocalHeaderMenuRequest provides request) {
                            Row { DiagonalHeaderCell("a", 60.dp, 80.dp, open = { opened++ }) { Text("A") } }
                        }
                    }
                }
            }
        }
        // In fondo a sinistra e in alto oltre la colonna (larga 60): dentro la striscia. In alto a sinistra: fuori.
        val inside = listOf(8 to 76, 120 to 10)
        val outside = 5 to 5
        var time = 0L
        fun shot(): Bitmap = onWindowThread { Bitmap.makeFromImage(scene.render(time)) }.also { time += 16_000_000L }
        fun gray(bitmap: Bitmap, at: Pair<Int, Int>) = bitmap.getColor(at.first, at.second).let { (it shr 8) and 0xFF }
        try {
            val before = shot()
            inside.forEach { assertEquals("prima, $it bianco", 255, gray(before, it)) }
            onWindowThread { request.value = "a" }
            val frames = List(45) { shot() }
            File("build/desktop-screenshots").mkdirs()
            File("build/desktop-screenshots", "diagonal_light.png").writeBytes(
                Image.makeFromBitmap(frames[8]).encodeToData(EncodedImageFormat.PNG)!!.bytes
            )
            assertEquals("il menu", 1, opened)
            assertNull("la richiesta presa", request.value)
            inside.forEach { at -> assertTrue("$at si illumina: ${frames.map { gray(it, at) }}", frames.any { gray(it, at) < 250 }) }
            assertTrue("$outside resta bianco: ${frames.map { gray(it, outside) }}", frames.all { gray(it, outside) == 255 })
            // Poi la luce se ne va, come sui titoli dritti.
            inside.forEach { at -> assertEquals("$at torna bianco", 255, gray(frames.last(), at)) }
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
