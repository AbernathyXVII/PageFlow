package com.gabriele.notionlocal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import com.gabriele.notionlocal.ui.screen.RowSelection
import com.gabriele.notionlocal.ui.screen.SelectionCheckbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * **Ctrl + clic sulle caselle delle righe** (11/12/2026, chiesto dall'utente): spuntata una riga, Ctrl + clic su
 * un'altra sceglie anche tutte quelle in mezzo, nell'ordine della vista. Maiusc + clic no: è un clic come gli altri.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DesktopCheckboxCtrlClickTest {

    @Test
    fun ctrlExtendsFromTheLastCheckedRow() {
        val selection = RowSelection().apply { all = listOf("a", "b", "c", "d", "e") }
        selection.toggle("b")
        selection.extendTo("d")
        assertEquals(setOf("b", "c", "d"), selection.selected)
        // Verso l'alto, e si aggiungono a quelle che c'erano.
        selection.toggle("e")
        selection.extendTo("a")
        assertEquals(setOf("a", "b", "c", "d", "e"), selection.selected)
        // Senza una riga di partenza è un clic come gli altri.
        val fresh = RowSelection().apply { all = listOf("a", "b") }
        fresh.extendTo("b")
        assertEquals(setOf("b"), fresh.selected)
    }

    @Test
    fun onlyCtrlMakesTheCheckboxTickARange() {
        val clicks = mutableListOf<String>()
        fun <T> onWindowThread(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
        val scene = onWindowThread {
            ImageComposeScene(width = 100, height = 100, density = Density(1f)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SelectionCheckbox(checked = false, onClick = { clicks += "clic" }, description = "riga", onRangeClick = { clicks += "ctrl" })
                }
            }
        }
        fun click(keys: PointerKeyboardModifiers) = onWindowThread {
            val at = Offset(50f, 50f)
            scene.sendPointerEvent(PointerEventType.Move, at, type = PointerType.Mouse, keyboardModifiers = keys)
            scene.sendPointerEvent(PointerEventType.Press, at, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = true), keyboardModifiers = keys, button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, at, type = PointerType.Mouse, buttons = PointerButtons(), keyboardModifiers = keys, button = PointerButton.Primary)
            scene.render()
        }
        try {
            onWindowThread { scene.render() }
            click(PointerKeyboardModifiers())
            click(PointerKeyboardModifiers(isCtrlPressed = true))
            click(PointerKeyboardModifiers(isShiftPressed = true))
            assertEquals(listOf("clic", "ctrl", "clic"), clicks)
        } finally {
            onWindowThread { scene.close() }
        }
    }
}
