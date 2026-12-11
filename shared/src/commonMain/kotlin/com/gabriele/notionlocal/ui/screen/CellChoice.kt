package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.gabriele.notionlocal.ui.theme.DarkBackground

// ---------------------------------------------------------------------------
// **La cella scelta e il pallino per riempire, come in Excel** (dal 24/11/2026,
// chiesto dall'utente con le foto di Notion): scrivendo in una cella di una
// tabella, Esc la lascia scelta, col bordo blu e un pallino nell'angolo in
// basso a destra; trascinando il pallino in giù (o in su), le celle della
// stessa colonna si colorano e, lasciato il mouse, prendono il suo valore.
// Con la cella scelta le frecce si spostano, Invio (o F2) torna a scriverci,
// Canc la svuota, Esc o un clic altrove la lasciano.
// ---------------------------------------------------------------------------

/** C'è solo mentre si vede il pallino della cella scelta: per i test. */
const val CELL_FILL_HANDLE_TAG = "cellFillHandle"

@Stable
class CellChoice {
    /** La cella scelta, "riga:colonna" (la chiave delle celle, vedi `CellEditor`); null = nessuna. */
    var chosen by mutableStateOf<String?>(null)

    /** Mentre si trascina il pallino: le celle che riceveranno il valore. */
    var filling by mutableStateOf<Set<String>>(emptySet())

    /** Dove sta ogni cella che si vede, nella finestra. */
    internal val bounds = HashMap<String, Rect>()

    /** Il valore di una cella, e quello che lo mette in più celle: li dà la tabella (vedi `DatabaseContent`). */
    var valueOf: (String) -> String = { "" }
    var apply: (keys: List<String>, value: String) -> Unit = { _, _ -> }

    /** Si comincia a scrivere nella cella: lo sa `CellGrid`. Falso se lì non si scrive. */
    var edit: (String) -> Boolean = { false }

    /**
     * **Le celle scelte con Ctrl + clic, come in Esplora file** (dal 11/12/2026, chiesto dall'utente: cliccata una
     * cella, Ctrl + clic su un'altra sceglie tutte quelle in mezzo): il rettangolo fra le due, colorato. Canc le
     * svuota, Ctrl+C le copia (righe a capo, celle separate da Tab, come da Excel), Esc o un clic altrove le lascia.
     */
    var range by mutableStateOf<Set<String>>(emptySet())

    /** L'ultima cella cliccata senza Ctrl (o raggiunta con le frecce): il rettangolo parte da lei. */
    internal var anchor: String? = null

    /** Le righe nell'ordine della vista, e chi copia il testo: li dà la tabella (vedi `DatabaseContent`). */
    var rowOrder: () -> List<String> = { emptyList() }
    var copy: (String) -> Unit = {}

    /**
     * Il rettangolo fra le celle [from] e [to]: le righe fra le loro nell'ordine della vista (anche quelle scorse
     * fuori dallo schermo), le colonne fra le loro come stanno da sinistra a destra.
     * shortcut: con le righe in gruppi conta l'ordine della vista senza gruppi; se serve, l'ordine dei gruppi.
     */
    fun cellsBetween(from: String, to: String): Set<String> {
        val rows = rowOrder()
        val r1 = rows.indexOf(from.substringBefore(':'))
        val r2 = rows.indexOf(to.substringBefore(':'))
        // La x di una colonna da una sua cella che si vede: quella di partenza può essere scorsa via.
        fun xOf(column: String) = bounds.entries.firstOrNull { it.key.substringAfter(':') == column }?.value
        val a = xOf(from.substringAfter(':'))
        val b = xOf(to.substringAfter(':'))
        if (r1 < 0 || r2 < 0 || a == null || b == null) return emptySet()
        val left = minOf(a.left, b.left)
        val right = maxOf(a.right, b.right)
        val columns = bounds.entries.filter { it.value.center.x in left..right }
            .sortedBy { it.value.left }.map { it.key.substringAfter(':') }.distinct()
        return rows.subList(minOf(r1, r2), maxOf(r1, r2) + 1).flatMap { row -> columns.map { "$row:$it" } }.toCollection(LinkedHashSet())
    }

    /** Il testo delle celle scelte, come lo copia Excel: una riga per riga, le celle separate da Tab. */
    fun rangeText(): String = range.groupBy { it.substringBefore(':') }.values.joinToString("\n") { cells -> cells.joinToString("\t") { valueOf(it) } }

    /** Lascia la cella e le celle scelte. */
    fun clear() {
        chosen = null
        range = emptySet()
    }

    /** Le celle della colonna della cella scelta fra lei e l'altezza [y] della finestra, dall'alto. */
    fun cellsTowards(y: Float): List<String> {
        val from = chosen ?: return emptyList()
        val box = bounds[from] ?: return emptyList()
        val column = from.substringAfter(':')
        return bounds.entries.filter { (key, cell) ->
            key != from && key.substringAfter(':') == column && when {
                y > box.bottom -> cell.top >= box.bottom - 1f && cell.top < y
                y < box.top -> cell.bottom <= box.top + 1f && cell.bottom > y
                else -> false
            }
        }.sortedBy { it.value.top }.map { it.key }
    }

    /** La cella accanto alla scelta nel verso ([dx], [dy]); null se non ce n'è. */
    fun next(dx: Int, dy: Int): String? {
        val from = chosen?.let { bounds[it] } ?: return null
        return bounds.entries.filter { (key, b) ->
            key != chosen && when {
                dy > 0 -> b.top >= from.bottom - 1f && b.center.x in from.left..from.right
                dy < 0 -> b.bottom <= from.top + 1f && b.center.x in from.left..from.right
                dx > 0 -> b.left >= from.right - 1f && b.center.y in from.top..from.bottom
                else -> b.right <= from.left + 1f && b.center.y in from.top..from.bottom
            }
        }.minByOrNull { (_, b) -> (b.center - from.center).getDistance() }?.key
    }

    /** I tasti con la cella scelta; vero se il tasto era suo. */
    fun onKey(event: KeyEvent): Boolean {
        val key = chosen ?: return false
        if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.C && range.isNotEmpty()) {
            copy(rangeText())
            return true
        }
        if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed) return false
        fun moveTo(cell: String?) {
            if (cell == null) return
            chosen = cell
            anchor = cell
            range = emptySet()
        }
        when (event.key) {
            Key.Escape -> clear()
            Key.DirectionUp -> moveTo(next(0, -1))
            Key.DirectionDown -> moveTo(next(0, 1))
            Key.DirectionLeft -> moveTo(next(-1, 0))
            Key.DirectionRight -> moveTo(next(1, 0))
            Key.Enter, Key.NumPadEnter, Key.F2 -> {
                chosen = null
                edit(key)
            }
            Key.Delete, Key.Backspace -> apply(range.ifEmpty { setOf(key) }.toList(), "")
            else -> return false
        }
        return true
    }
}

val LocalCellChoice = staticCompositionLocalOf<CellChoice?> { null }

/**
 * I tasti della cella scelta li prende un punto invisibile col fuoco, come le celle scelte delle tabelle semplici;
 * perso il fuoco (un clic su un'altra cella, fuori dalla tabella) la scelta se ne va.
 */
@Composable
fun CellChoiceKeys(choice: CellChoice) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(choice.chosen != null) { if (choice.chosen != null) runCatching { focus.requestFocus() } }
    Box(
        Modifier
            .size(1.dp)
            .focusRequester(focus)
            .onFocusChanged { if (!it.isFocused) choice.clear() }
            .focusable()
            .onKeyEvent { choice.onKey(it) }
    )
}

/** Una cella di tabella che si può scegliere: registra dove sta, e scelta ha il bordo blu e il pallino. */
@Composable
fun ChoosableCell(key: String, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val choice = LocalCellChoice.current
    if (choice == null) {
        Box(modifier, content = content)
        return
    }
    DisposableEffect(choice, key) { onDispose { choice.bounds.remove(key) } }
    val blue = MaterialTheme.colorScheme.primary
    val chosen = choice.chosen == key
    Box(
        modifier
            // Scelta, sta sopra le celle accanto: il pallino sporge sul suo angolo (anche la sua riga sta sopra le altre).
            .then(if (chosen) Modifier.zIndex(1f) else Modifier)
            .onGloballyPositioned { choice.bounds[key] = it.boundsInWindow() }
            // Ctrl + clic dopo un clic su un'altra cella: le celle fra le due (vedi `CellChoice.range`). Il clic non arriva
            // alla cella, che non si apre; un clic senza Ctrl dice da dove partire.
            .pointerInput(choice, key) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                    val from = choice.anchor
                    if (!currentEvent.keyboardModifiers.isCtrlPressed || from == null || from == key) {
                        choice.anchor = key
                        choice.range = emptySet()
                        return@awaitEachGesture
                    }
                    down.consume()
                    choice.range = choice.cellsBetween(from, key)
                    choice.chosen = from
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                    }
                }
            }
            .then(if (key in choice.filling || key in choice.range) Modifier.background(blue.copy(alpha = 0.14f)) else Modifier)
            .then(if (chosen) Modifier.border(2.dp, blue) else Modifier)
    ) {
        content()
        if (chosen) FillHandle(choice, Modifier.align(Alignment.BottomEnd))
    }
}

/** Il pallino in basso a destra della cella scelta: trascinato in verticale riempie le celle della colonna. */
@Composable
private fun FillHandle(choice: CellChoice, modifier: Modifier) {
    val blue = MaterialTheme.colorScheme.primary
    var at by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier
            // **Sull'angolo, come in Excel e Notion** (dal 24/11/2026, chiesto dall'utente): metà dentro e metà fuori.
            .offset(FILL_HANDLE_SIZE / 2 - 1.dp, FILL_HANDLE_SIZE / 2 - 1.dp)
            .size(FILL_HANDLE_SIZE)
            .background(DarkBackground, CircleShape)
            .border(1.5.dp, blue, CircleShape)
            .testTag(CELL_FILL_HANDLE_TAG)
            .onGloballyPositioned { at = it }
            .pointerInput(choice) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    drag(down.id) { change ->
                        val y = at?.takeIf { it.isAttached }?.localToWindow(change.position)?.y
                        if (y != null) choice.filling = choice.cellsTowards(y).toSet()
                        change.consume()
                    }
                    val from = choice.chosen
                    val targets = choice.filling.toList()
                    choice.filling = emptySet()
                    if (from != null && targets.isNotEmpty()) choice.apply(targets, choice.valueOf(from))
                }
            }
    )
}

private val FILL_HANDLE_SIZE = 9.dp
