package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.ui.i18n.DbStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.theme.AccentBlue
import com.gabriele.notionlocal.ui.theme.NotionGray400

// ---------------------------------------------------------------------------
// **Le pagine di un database scelte con la casella, come su Notion** (dal
// 25/11/2026, chiesto dall'utente con le foto di Notion, solo sul PC, nella
// tabella): passando col mouse su una riga, nel margine a sinistra della
// tabella compare la casella; spuntata resta, e la riga si fa azzurra. In alto
// a sinistra dei titoli delle colonne la casella che le sceglie tutte (col
// trattino quando ne è scelta solo qualcuna). Con almeno una scelta, al posto
// del nome del database c'è la barra "N selected" col cestino e i tre puntini
// (vedi `DatabaseViewScreen`); trascinando una riga scelta vengono con lei
// tutte le altre (vedi `RowDrag`).
// ---------------------------------------------------------------------------

/** Le righe scelte della tabella; [all] sono quelle che la vista mostra, per "sceglile tutte". */
class RowSelection {
    var selected by mutableStateOf<Set<String>>(emptySet())
    var all by mutableStateOf<List<String>>(emptyList())

    /**
     * Le righe nell'ordine in cui si vedono, per [extendTo]: coi gruppi, gruppo dopo gruppo e senza quelle dei
     * gruppi chiusi (21/12/2026, trovato dall'utente in un database coi gruppi: con l'ordine di [all] il Ctrl + clic prendeva
     * anche righe di altri gruppi). La mette chi mostra la tabella; di suo, [all].
     */
    var shown: () -> List<String> = { all }

    /** La riga spuntata o tolta per ultima: Ctrl + clic sceglie da lei (vedi [extendTo]). */
    private var anchor: String? = null

    fun toggle(rowId: String) {
        selected = if (rowId in selected) selected - rowId else selected + rowId
        anchor = rowId
    }

    /**
     * **Ctrl + clic sulla casella** (dal 11/12/2026, chiesto dall'utente: «se clicco su un file e poi in
     * fondo ne clicco un altro tenendo premuto CTRL, seleziona dal primo [...] fino all'ultimo»): alle righe scelte si
     * aggiungono tutte quelle da [anchor] a [rowId], nell'ordine della vista. Senza [anchor], come un clic.
     */
    fun extendTo(rowId: String) {
        val order = shown()
        val from = anchor?.let { order.indexOf(it) } ?: -1
        val to = order.indexOf(rowId)
        if (from < 0 || to < 0) return toggle(rowId)
        selected = selected + order.subList(minOf(from, to), maxOf(from, to) + 1)
    }

    /** La casella dei titoli, come in Esplora file: le sceglie tutte, e se lo erano già le toglie. */
    fun toggleAll() {
        selected = if (all.isNotEmpty() && all.all { it in selected }) emptySet() else all.toSet()
    }

    /** Quanto è alta una riga: nell'elenco la casella "sceglile tutte" sta una riga sopra la prima (vedi [SelectAllAbove]). */
    var rowHeight by mutableStateOf(0)
}

/** Le righe scelte di questa tabella; null dove non si scelgono (il telefono, le altre viste). */
val LocalRowSelection = staticCompositionLocalOf<RowSelection?> { null }

/** Quanto sono lunghe le linee della tabella: una riga scelta è azzurra fin lì, come la sua linea. */
val LocalTableLineWidth = staticCompositionLocalOf { 0.dp }

/** Lo spazio della casella, nel margine a sinistra della tabella. */
val ROW_SELECT_GUTTER = 26.dp

/** Dove comincia la casella nel suo spazio: staccata dalla riga, e fuori dalla zona dei sei puntini dei blocchi. */
val SELECT_BOX_START = 2.dp

/**
 * Allarga di [width] verso sinistra chi lo porta, senza spostare il resto: misura largo [width]
 * di più e si mette [width] più a sinistra. Chi sta dentro comincia col margine vuoto, dove va la
 * casella; tocchi compresi, perché il margine fa parte di lui.
 */
fun Modifier.bleedStart(width: Dp): Modifier = layout { measurable, constraints ->
    val extra = width.roundToPx()
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra)
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    layout((placeable.width - extra).coerceAtLeast(0), placeable.height) { placeable.place(-extra, 0) }
}

/** La casella di Notion: vuota col bordo, azzurra con la spunta, o col trattino ([partial]). */
@Composable
fun SelectionCheckbox(
    checked: Boolean,
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    partial: Boolean = false,
    /** Il clic con Ctrl tenuto (solo Ctrl: Maiusc l'utente non lo vuole, 11/12/2026); null: come gli altri. */
    onRangeClick: (() -> Unit)? = null
) {
    val filled = checked || partial
    // Se c'era Ctrl quando il tasto del mouse è sceso: il clic arriva dopo, senza i tasti.
    val range = remember { booleanArrayOf(false) }
    // La casella sta nel margine, fuori dal database: in una pagina il clic è suo, non della scelta dei blocchi
    // (11/12/2026, trovato dall'utente: Ctrl + clic qui sceglieva in blu i blocchi della pagina; vedi `ownsDragAt`).
    val picker = LocalBlockPicker.current
    val area = remember { "row-check-" + nextCheckArea++ }
    DisposableEffect(picker) { onDispose { picker?.removeDragArea(area) } }
    Box(
        modifier = modifier
            .size(16.dp)
            .onGloballyPositioned { picker?.putDragArea(area, it) }
            .clip(RoundedCornerShape(3.dp))
            .then(if (filled) Modifier.background(AccentBlue) else Modifier.border(1.5.dp, NotionGray400, RoundedCornerShape(3.dp)))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) range[0] = event.keyboardModifiers.isCtrlPressed
                    }
                }
            }
            .clickable(role = Role.Checkbox) { if (range[0] && onRangeClick != null) onRangeClick() else onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (filled) {
            Icon(if (partial) Icons.Filled.Remove else Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
    }
}

/** Il nome della zona di ogni casella (vedi [SelectionCheckbox]). */
private var nextCheckArea = 0

/** L'azzurro sopra una riga scelta. */
val SelectedRowTint = AccentBlue.copy(alpha = 0.14f)

/**
 * Davanti ai titoli delle colonne la casella che sceglie tutte le righe della vista ([RowSelection.all]):
 * col mouse sopra i titoli, o con qualcuna già scelta; col trattino se ne sono scelte solo alcune.
 */
@Composable
fun SelectAllGutter(content: @Composable () -> Unit) {
    val selection = LocalRowSelection.current
    if (selection == null) {
        content()
        return
    }
    var hovered by remember { mutableStateOf(false) }
    Box(
        Modifier
            .bleedStart(ROW_SELECT_GUTTER)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        when (awaitPointerEvent().type) {
                            PointerEventType.Enter -> hovered = true
                            PointerEventType.Exit -> hovered = false
                        }
                    }
                }
            }
    ) {
        Box(Modifier.padding(start = ROW_SELECT_GUTTER)) { content() }
        val chosen = selection.selected
        if (hovered || chosen.isNotEmpty()) {
            val all = selection.all.isNotEmpty() && selection.all.all { it in chosen }
            SelectionCheckbox(
                checked = all,
                partial = !all && chosen.isNotEmpty(),
                onClick = selection::toggleAll,
                description = DbStrings.selectAllRows,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = SELECT_BOX_START)
            )
        }
    }
}

/**
 * **La barra delle righe scelte**, al posto del nome del database: "N selected", il cestino
 * ([onDelete]) e i tre puntini col menu ([entries]), come su Notion. **Esc toglie la selezione**
 * ([onClear], dal 25/11/2026, chiesto dall'utente): comparendo, la barra prende la tastiera.
 */
@Composable
fun RowSelectionBar(count: Int, onDelete: () -> Unit, onClear: () -> Unit, entries: List<PcMenuEntry>, modifier: Modifier = Modifier) {
    var menuOpen by remember { mutableStateOf(false) }
    val keys = remember { FocusRequester() }
    // A ogni casella cliccata la tastiera torna qui: il clic su una casella la porta via.
    LaunchedEffect(count) { runCatching { keys.requestFocus() } }
    Row(
        modifier = modifier
            .focusRequester(keys)
            .onPreviewKeyEvent { event ->
                (event.key == Key.Escape && event.type == KeyEventType.KeyDown && !menuOpen).also { if (it) onClear() }
            }
            .focusable()
            .padding(start = 16.dp, top = 6.dp, bottom = 6.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, NotionGray400.copy(alpha = 0.35f), RoundedCornerShape(6.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            DbStrings.selectedCount(count),
            style = MaterialTheme.typography.labelLarge,
            color = AccentBlue,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        VerticalDivider(color = NotionGray400.copy(alpha = 0.35f))
        Box(Modifier.size(30.dp).clickable(onClick = onDelete), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Delete, contentDescription = Strings.delete, tint = NotionGray400, modifier = Modifier.size(18.dp))
        }
        VerticalDivider(color = NotionGray400.copy(alpha = 0.35f))
        Box {
            Box(Modifier.size(30.dp).clickable { menuOpen = true }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = DbStrings.moreOptions, tint = NotionGray400, modifier = Modifier.size(18.dp))
            }
            if (menuOpen) PcContextMenu(entries, onDismiss = { menuOpen = false })
        }
    }
}

/**
 * **Nell'elenco la casella che le sceglie tutte sta sopra la prima** (dal 25/11/2026, chiesto
 * dall'utente: "stessa distanza dalle altre ma messa sopra"): l'elenco non ha i titoli delle colonne.
 * Non prende posto: si mette una riga più su dell'elenco, nel margine, sopra la casella della prima
 * riga. Come quella dei titoli nella tabella, si vede solo col mouse sopra di lei, o con qualcuna già
 * scelta (dal 26/11/2026, chiesto dall'utente: col mouse su un punto qualsiasi dell'elenco compariva).
 */
@Composable
fun SelectAllAbove() {
    val selection = LocalRowSelection.current ?: return
    val height = selection.rowHeight
    if (height <= 0) return
    var hovered by remember { mutableStateOf(false) }
    Box(
        Modifier
            .layout { measurable, _ ->
                val gutter = ROW_SELECT_GUTTER.roundToPx()
                val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(gutter, height))
                layout(0, 0) { placeable.place(-gutter, -height) }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        when (awaitPointerEvent().type) {
                            PointerEventType.Enter -> hovered = true
                            PointerEventType.Exit -> hovered = false
                        }
                    }
                }
            }
    ) {
        val chosen = selection.selected
        if (hovered || chosen.isNotEmpty()) {
            val all = selection.all.isNotEmpty() && selection.all.all { it in chosen }
            SelectionCheckbox(
                checked = all,
                partial = !all && chosen.isNotEmpty(),
                onClick = selection::toggleAll,
                description = DbStrings.selectAllRows,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = SELECT_BOX_START)
            )
        }
    }
}
