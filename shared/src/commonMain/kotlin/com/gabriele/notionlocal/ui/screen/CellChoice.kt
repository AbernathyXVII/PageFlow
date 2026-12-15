package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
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
// colorano e, lasciato il mouse, prendono il suo valore. **Col mouse sopra,
// piccolo** (dal 15/12/2026, chiesto dall'utente): prima veniva con Esc, e solo
// nelle celle di testo e numeri; ora Esc smette di scrivere e basta. Si vede solo
// col mouse proprio sull'angolo, non passando sulla cella (v0.157.8).
// ---------------------------------------------------------------------------

/** C'è solo mentre si vede il pallino: per i test. */
const val CELL_FILL_HANDLE_TAG = "cellFillHandle"

/** Le celle col pallino: i tipi della lista dell'utente (15/12/2026), e le caselle (v0.157.9). */
val FILLABLE_TYPES = setOf(
    ColumnType.TEXT, ColumnType.NUMBER, ColumnType.SELECT, ColumnType.MULTI_SELECT, ColumnType.STATUS,
    ColumnType.DATE, ColumnType.PEOPLE, ColumnType.URL, ColumnType.COLOR, ColumnType.CHECKBOX
)

@Stable
class CellChoice {
    /** La cella col mouse sopra, "riga:colonna" (la chiave delle celle, vedi `CellEditor`); null = nessuna. */
    var hovered by mutableStateOf<String?>(null)

    /** Mentre si trascina il pallino: la cella da cui parte, e quelle che riceveranno il valore. */
    var fillFrom by mutableStateOf<String?>(null)
    var filling by mutableStateOf<Set<String>>(emptySet())

    /** Il mouse è sul pallino di [hovered]: lì la striscia per allungare la riga non c'è (vedi `RowEdgeGrab`). */
    var onHandle by mutableStateOf(false)

    /** La cella col pallino: quella da cui lo si trascina, o quella col mouse sul suo angolo. */
    val handleAt: String? get() = fillFrom ?: hovered?.takeIf { onHandle }

    /** Dove sta ogni cella col pallino che si vede, nella finestra. */
    internal val bounds = HashMap<String, Rect>()

    /** La tabella, che guarda il mouse (vedi [fillHandleHover]). */
    internal var area: LayoutCoordinates? = null

    /**
     * Il mouse in [at] (nella finestra; null = fuori dalla tabella): ha il pallino la cella sotto. **Vicino
     * all'angolo in basso a destra di una cella** (per [grab] in ogni verso, dove sta il pallino) ce l'ha lei, anche
     * col mouse appena fuori: prima quella che ce l'ha già.
     */
    fun hoverAt(at: Offset?, grab: Float) {
        if (at == null) {
            hovered = null
            onHandle = false
            return
        }
        fun near(key: String) = bounds[key]?.let { abs(at.x - it.right) <= grab && abs(at.y - it.bottom) <= grab } == true
        val corner = hovered?.takeIf(::near) ?: bounds.keys.firstOrNull(::near)
        onHandle = corner != null
        hovered = corner ?: bounds.entries.firstOrNull { it.value.contains(at) }?.key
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
 * **Il mouse sulla tabella**: quale cella ha il pallino (vedi [CellChoice.hoverAt]) e, premuto lì, il riempimento
 * ([fill]). Lo fa la tabella intera, prima delle celle e delle righe: per Compose il mouse esce da una cella anche
 * quando va sulla metà del pallino che ne sporge fuori, e sopra la metà dentro c'è la striscia per allungare la riga
 * (dal 15/12/2026, chiesto dall'utente: «capita quasi sempre che invece resta comparsa l'icona» di quella).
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
                val from = choice.hovered
                if (event.type == PointerEventType.Press && event.buttons.isPrimaryPressed && choice.onHandle && from != null && area != null) {
                    // Preso qui, prima di tutti: né la striscia della riga né la cella lo vedono.
                    change.consume()
                    fill(choice, from, area, change.id)
                }
            }
        }
    }

/** Il pallino trascinato: le celle fra la sua e il mouse si colorano e, lasciato il mouse, prendono il suo valore. */
private suspend fun AwaitPointerEventScope.fill(choice: CellChoice, from: String, area: LayoutCoordinates, pointer: PointerId) {
    choice.fillFrom = from
    try {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == pointer } ?: break
            change.consume()
            if (!change.pressed) break
            if (area.isAttached) choice.filling = choice.cellsTowards(from, area.localToWindow(change.position).y).toSet()
        }
        val targets = choice.filling.toList()
        if (targets.isNotEmpty()) choice.apply(targets, choice.valueOf(from))
    } finally {
        choice.filling = emptySet()
        choice.fillFrom = null
    }
}

/**
 * Una cella di tabella col pallino per riempire, se [fillable]: registra dove sta e, col mouse sul suo angolo, ha il pallino.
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
        if (handle) FillHandle(Modifier.align(Alignment.BottomEnd))
    }
}

/**
 * Il pallino in basso a destra della cella: solo disegnato, lo si trascina con [fillHandleHover]. Largo quanto lo si
 * afferra, col cerchio piccolo in mezzo.
 */
@Composable
private fun FillHandle(modifier: Modifier) {
    val blue = MaterialTheme.colorScheme.primary
    Box(
        modifier
            // **Sull'angolo, come in Excel e Notion** (dal 24/11/2026, chiesto dall'utente): metà dentro e metà fuori.
            .offset(FILL_HANDLE_GRAB / 2 - 1.dp, FILL_HANDLE_GRAB / 2 - 1.dp)
            .size(FILL_HANDLE_GRAB)
            .testTag(CELL_FILL_HANDLE_TAG),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(FILL_HANDLE_SIZE).background(DarkBackground, CircleShape).border(1.dp, blue, CircleShape))
    }
}

/** **Piccolo** (dal 15/12/2026, chiesto dall'utente; prima 9 dp). */
private val FILL_HANDLE_SIZE = 6.dp
private val FILL_HANDLE_GRAB = 12.dp
