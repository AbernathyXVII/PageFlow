package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.ui.theme.DarkBackground
import kotlin.math.abs

// ---------------------------------------------------------------------------
// **Il pallino per riempire, come in Excel** (dal 24/11/2026, chiesto
// dall'utente con le foto di Notion): trascinando in giù (o in su) il pallino
// nell'angolo in basso a destra di una cella, le celle della stessa colonna si
// colorano e, lasciato il mouse, prendono il suo valore. **Col mouse sopra la
// cella, piccolo** (dal 15/12/2026, chiesto dall'utente): prima veniva con Esc,
// e solo nelle celle di testo e numeri; ora Esc smette di scrivere e basta.
// ---------------------------------------------------------------------------

/** C'è solo mentre si vede il pallino: per i test. */
const val CELL_FILL_HANDLE_TAG = "cellFillHandle"

/** Le celle col pallino: i tipi della lista dell'utente (15/12/2026). */
val FILLABLE_TYPES = setOf(
    ColumnType.TEXT, ColumnType.NUMBER, ColumnType.SELECT, ColumnType.MULTI_SELECT, ColumnType.STATUS,
    ColumnType.DATE, ColumnType.PEOPLE, ColumnType.URL, ColumnType.COLOR
)

@Stable
class CellChoice {
    /** La cella col mouse sopra, "riga:colonna" (la chiave delle celle, vedi `CellEditor`); null = nessuna. */
    var hovered by mutableStateOf<String?>(null)

    /** Mentre si trascina il pallino: la cella da cui parte, e quelle che riceveranno il valore. */
    var fillFrom by mutableStateOf<String?>(null)
    var filling by mutableStateOf<Set<String>>(emptySet())

    /** La cella col pallino: quella da cui lo si trascina, o quella col mouse sopra. */
    val handleAt: String? get() = fillFrom ?: hovered

    /** Dove sta ogni cella col pallino che si vede, nella finestra. */
    internal val bounds = HashMap<String, Rect>()

    /** La tabella, che guarda il mouse (vedi [fillHandleHover]). */
    internal var area: LayoutCoordinates? = null

    /**
     * Il mouse in [at] (nella finestra; null = fuori dalla tabella): ha il pallino la cella sotto, ma resta a quella
     * di prima finché il mouse sta sul suo pallino, che sporge sull'angolo per [grab] in ogni verso.
     */
    fun hoverAt(at: Offset?, grab: Float) {
        if (at == null) {
            hovered = null
            return
        }
        val corner = hovered?.let { bounds[it] }?.let { Offset(it.right, it.bottom) }
        if (corner != null && abs(at.x - corner.x) <= grab && abs(at.y - corner.y) <= grab) return
        hovered = bounds.entries.firstOrNull { it.value.contains(at) }?.key
    }

    /** Il valore di una cella, e quello che lo mette in più celle: li dà la tabella (vedi `DatabaseContent`). */
    var valueOf: (String) -> String = { "" }
    var apply: (keys: List<String>, value: String) -> Unit = { _, _ -> }

    /** Le celle della colonna di [from] fra lei e l'altezza [y] della finestra, dall'alto. */
    fun cellsTowards(from: String, y: Float): List<String> {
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
}

val LocalCellChoice = staticCompositionLocalOf<CellChoice?> { null }

/**
 * **Il mouse sulla tabella**: quale cella ha il pallino (vedi [CellChoice.hoverAt]). Lo guarda la tabella intera e non
 * ogni cella, perché per Compose il mouse esce da una cella anche quando va sulla metà del pallino che ne sporge fuori.
 */
fun Modifier.fillHandleHover(choice: CellChoice?): Modifier = if (choice == null) this else this
    .onGloballyPositioned { choice.area = it }
    .pointerInput(choice) {
        val grab = (FILL_HANDLE_GRAB / 2).toPx()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: continue
                // Solo il mouse: col dito o con la penna sospesa sopra il telefono, niente pallino.
                if (change.type != PointerType.Mouse) continue
                val area = choice.area?.takeIf { it.isAttached }
                choice.hoverAt(area?.takeIf { event.type != PointerEventType.Exit }?.localToWindow(change.position), grab)
            }
        }
    }

/**
 * Una cella di tabella col pallino per riempire, se [fillable]: registra dove sta e, col mouse sopra, ha il pallino.
 * Mentre se ne trascina il pallino ha il bordo blu, e quelle che prenderanno il valore il fondo azzurro.
 */
@Composable
fun FillableCell(key: String, fillable: Boolean, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val choice = LocalCellChoice.current
    if (choice == null || !fillable) {
        Box(modifier, content = content)
        return
    }
    DisposableEffect(choice, key) {
        onDispose {
            choice.bounds.remove(key)
            if (choice.hovered == key) choice.hovered = null
        }
    }
    val blue = MaterialTheme.colorScheme.primary
    // Derivati: passando col mouse sulla tabella si ridisegnano solo le due celle che cambiano.
    val handle by remember(choice, key) { derivedStateOf { choice.handleAt == key } }
    val source by remember(choice, key) { derivedStateOf { choice.fillFrom == key } }
    val target by remember(choice, key) { derivedStateOf { key in choice.filling } }
    Box(
        modifier
            // Col pallino sta sopra le celle accanto: il pallino sporge sul suo angolo (anche la sua riga sta sopra le altre).
            .then(if (handle) Modifier.zIndex(1f) else Modifier)
            .onGloballyPositioned { choice.bounds[key] = it.boundsInWindow() }
            .then(if (target) Modifier.background(blue.copy(alpha = 0.14f)) else Modifier)
    ) {
        content()
        // Il bordo sotto il pallino, non sopra.
        if (source) Box(Modifier.matchParentSize().border(2.dp, blue))
        if (handle) FillHandle(choice, key, Modifier.align(Alignment.BottomEnd))
    }
}

/** Il pallino in basso a destra della cella [key]: trascinato in verticale riempie le celle della colonna. */
@Composable
private fun FillHandle(choice: CellChoice, key: String, modifier: Modifier) {
    val blue = MaterialTheme.colorScheme.primary
    var at by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier
            // **Sull'angolo, come in Excel e Notion** (dal 24/11/2026, chiesto dall'utente): metà dentro e metà fuori.
            // Si afferra un po' più largo di com'è disegnato.
            .offset(FILL_HANDLE_GRAB / 2 - 1.dp, FILL_HANDLE_GRAB / 2 - 1.dp)
            .size(FILL_HANDLE_GRAB)
            .testTag(CELL_FILL_HANDLE_TAG)
            .onGloballyPositioned { at = it }
            .pointerInput(choice, key) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    choice.fillFrom = key
                    try {
                        drag(down.id) { change ->
                            val y = at?.takeIf { it.isAttached }?.localToWindow(change.position)?.y
                            if (y != null) choice.filling = choice.cellsTowards(key, y).toSet()
                            change.consume()
                        }
                        val targets = choice.filling.toList()
                        if (targets.isNotEmpty()) choice.apply(targets, choice.valueOf(key))
                    } finally {
                        choice.filling = emptySet()
                        choice.fillFrom = null
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(FILL_HANDLE_SIZE).background(DarkBackground, CircleShape).border(1.dp, blue, CircleShape))
    }
}

/** **Piccolo** (dal 15/12/2026, chiesto dall'utente; prima 9 dp). */
private val FILL_HANDLE_SIZE = 6.dp
private val FILL_HANDLE_GRAB = 12.dp
