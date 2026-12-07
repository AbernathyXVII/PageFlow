package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * **Le colonne si spostano con Ctrl + trascinamento** (dal 07/12/2026, chiesto dall'utente: "tenendo
 * prima premuto CTRL e con il tasto sinistro del mouse le posso spostare"): sulla riga dei titoli,
 * col tasto sinistro giù su una colonna mentre Ctrl è premuto, la colonna si colora e una linea dice
 * dove andrà; lasciata, va lì ([onMove] col salto, come "Move left" e "Move right"). Senza Ctrl il
 * clic apre il menu come sempre.
 *
 * [columns]: le colonne da sinistra, Name compresa, con la loro larghezza, separate da [separator].
 * [frozenScroll]: di quanto è spostata la prima colonna ferma (null se non c'è). Con [slanted] il
 * punto scende a 45° fino al fondo della riga, come i tocchi (vedi `diagonalHeaderTaps`).
 */
@Composable
fun Modifier.ctrlDragColumns(
    columns: List<Pair<String, Dp>>,
    separator: Dp,
    frozenScroll: (() -> Int)?,
    slanted: Boolean,
    onMove: (key: String, delta: Int) -> Unit
): Modifier {
    // La colonna presa e il posto dove andrà (0 = prima di tutte).
    var aim by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val latestColumns by rememberUpdatedState(columns)
    val latestFrozen by rememberUpdatedState(frozenScroll)
    val latestMove by rememberUpdatedState(onMove)
    val color = MaterialTheme.colorScheme.primary
    fun stripes(px: (Dp) -> Float) =
        ColumnStripes(latestColumns.map { px(it.second) }, px(separator), latestFrozen?.invoke()?.toFloat())
    return pointerInput(separator, slanted) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val event = currentEvent
            if (down.type != PointerType.Mouse || !event.buttons.isPrimaryPressed || !event.keyboardModifiers.isCtrlPressed) {
                return@awaitEachGesture
            }
            fun xOf(position: Offset) = if (slanted) position.x - (size.height - position.y) else position.x
            val stripes = stripes { it.toPx() }
            val from = stripes.columnAt(xOf(down.position)) ?: return@awaitEachGesture
            val keys = latestColumns.map { it.first }
            // Prima dei figli: il clic non apre il menu e il bordo non si allarga.
            down.consume()
            var dragged = false
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) {
                        val gap = aim?.second
                        if (gap != null) {
                            val delta = if (gap > from) gap - from - 1 else gap - from
                            if (delta != 0) latestMove(keys[from], delta)
                        }
                        break
                    }
                    if (!dragged && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) dragged = true
                    if (dragged) aim = from to stripes.gapAt(xOf(change.position))
                }
            } finally {
                aim = null
            }
        }
    }.drawWithContent {
        drawContent()
        val (from, gap) = aim ?: return@drawWithContent
        val stripes = stripes { it.toPx() }
        drawRect(color.copy(alpha = 0.12f), topLeft = Offset(stripes.left(from), 0f), size = Size(stripes.width(from), size.height))
        val x = stripes.lineAt(gap)
        drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
    }
}

/**
 * Dove stanno le colonne nella riga, in pixel: [widths] da sinistra, separate da [separator]; la
 * prima spostata di [frozenShift] se è ferma (sopra quelle che le scorrono sotto).
 */
class ColumnStripes(private val widths: List<Float>, private val separator: Float, private val frozenShift: Float?) {
    private val lefts = widths.runningFold(0f) { left, width -> left + width + separator }

    fun left(index: Int): Float = lefts[index] + if (index == 0 && frozenShift != null) frozenShift else 0f

    fun width(index: Int): Float = widths[index]

    /** La colonna sotto [x], col separatore alla sua destra; null fuori (il "+"). */
    fun columnAt(x: Float): Int? {
        if (frozenShift != null && widths.isNotEmpty() && x >= left(0) && x < left(0) + widths[0] + separator) return 0
        return widths.indices.firstOrNull { x >= lefts[it] && x < lefts[it + 1] }
    }

    /** Il posto dove va una colonna lasciata in [x]: quante colonne hanno il centro prima di lei. */
    fun gapAt(x: Float): Int {
        if (widths.isEmpty() || x < center(0)) return 0
        return widths.indices.count { center(it) < x }
    }

    /** Il centro della parte che si vede: una colonna mezza sotto quella ferma conta da dove esce. */
    private fun center(index: Int): Float {
        val right = left(index) + widths[index]
        val start = if (frozenShift != null && index > 0) maxOf(left(index), left(0) + widths[0] + separator) else left(index)
        return if (start < right) (start + right) / 2 else (left(index) + right) / 2
    }

    /** Dove disegnare la linea del posto [gap]: a destra della colonna prima, mai sotto quella ferma. */
    fun lineAt(gap: Int): Float {
        if (gap == 0) return left(0)
        val x = left(gap - 1) + widths[gap - 1] + separator / 2
        return if (frozenShift != null) maxOf(x, left(0) + widths[0] + separator / 2) else x
    }
}
