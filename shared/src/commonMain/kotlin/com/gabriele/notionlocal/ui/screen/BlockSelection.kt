package com.gabriele.notionlocal.ui.screen

import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.MutableState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextRange
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.LIST_INDENT_TYPES
import com.gabriele.notionlocal.data.entity.heldListType
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job

// ---------------------------------------------------------------------------
// **Più blocchi selezionati col mouse** (dal 10/11/2026, chiesto dall'utente
// sul PC: "selezionare più blocchi di testo con il mouse", "cancellare i
// divider se ci clicco sopra e premo Canc o Backspace"). Trascinando dentro
// un campo si seleziona il suo testo come sempre; uscendo verso altri blocchi
// si selezionano i blocchi interi, come su Notion, col velo blu della pagina
// selezionata (`PageSelection.kt`). Un clic su un divisore lo seleziona.
// Poi Canc o Backspace li eliminano, Ctrl+C e Ctrl+X li copiano e tagliano,
// Esc o un clic altrove li lasciano. Solo col mouse: col dito sul telefono
// non cambia niente.
// ---------------------------------------------------------------------------

/**
 * **Dove sta ogni blocco sullo schermo**, per trovare col mouse quello sotto
 * il puntatore: ogni voce della pagina si segna con le sue coordinate, e un
 * campo di più righe sa dire quale riga c'è a una certa altezza.
 */
class BlockPicker {
    private class Entry(
        val coordinates: LayoutCoordinates,
        val blockAt: (Float) -> String?,
        val lineOf: ((String, LayoutCoordinates) -> LineBounds?)?,
        val extentOf: ((String, LayoutCoordinates) -> LineBounds?)?,
        /** Una riga dentro un'altra voce (una colonna): conta anche da sinistra a destra, e vince sulla voce che la contiene. */
        val nested: Boolean,
        /** Quanto il testo sta più all'interno della voce, a sinistra e a destra (in pixel). */
        val textInset: Float,
        /** Se la voce ha i suoi sei puntini: il gruppo di colonne no (vedi `lineAt`). */
        val handle: Boolean
    )

    private val entries = HashMap<String, Entry>()

    fun put(
        key: String,
        coordinates: LayoutCoordinates,
        blockAt: (Float) -> String?,
        lineOf: ((String, LayoutCoordinates) -> LineBounds?)? = null,
        extentOf: ((String, LayoutCoordinates) -> LineBounds?)? = null,
        nested: Boolean = false,
        textInset: Float = 0f,
        handle: Boolean = true
    ) {
        entries[key] = Entry(coordinates, blockAt, lineOf, extentOf, nested, textInset, handle)
    }

    fun remove(key: String) {
        entries.remove(key)
    }

    /**
     * **Dove il mouse è di chi sta sotto** (dal 23/11/2026): un database nella pagina, anche in
     * una colonna, trascina da sé righe, schede e colonne; premuto lì il rettangolo azzurro non
     * parte (vedi [mouseBlockSelection]).
     */
    private val dragAreas = HashMap<String, LayoutCoordinates>()

    fun putDragArea(key: String, coordinates: LayoutCoordinates) {
        dragAreas[key] = coordinates
    }

    fun removeDragArea(key: String) {
        dragAreas.remove(key)
    }

    fun ownsDragAt(window: Offset): Boolean = dragAreas.values.any { it.isAttached && it.boundsInWindow().contains(window) }

    /**
     * La voce sotto il punto: con [inner] prima le righe dentro le colonne
     * (dal 12/11/2026), che stanno affiancate e quindi contano anche da
     * sinistra a destra; poi le voci della pagina, che contano solo
     * dall'alto al basso (il margine dei sei puntini è ancora loro).
     */
    private fun find(window: Offset, inner: Boolean): Triple<String, Entry, String>? {
        if (inner) {
            for ((key, entry) in entries) {
                if (!entry.nested || !entry.coordinates.isAttached) continue
                val local = entry.coordinates.windowToLocal(window)
                val size = entry.coordinates.size
                if (local.x < 0f || local.x > size.width || local.y < 0f || local.y > size.height) continue
                val id = entry.blockAt(local.y) ?: continue
                return Triple(key, entry, id)
            }
        }
        for ((key, entry) in entries) {
            if (entry.nested || !entry.coordinates.isAttached) continue
            val local = entry.coordinates.windowToLocal(window)
            if (local.y < 0f || local.y > entry.coordinates.size.height) continue
            val id = entry.blockAt(local.y) ?: continue
            return Triple(key, entry, id)
        }
        return null
    }

    /** La voce e il blocco della pagina sotto il punto [window] della finestra, o null fra due voci (per scegliere più blocchi). */
    fun at(window: Offset): Pair<String, String>? = find(window, inner = false)?.let { (key, _, id) -> key to id }

    /** Come [at], ma in un gruppo di colonne la riga sotto il punto, non il gruppo (dal 23/11/2026). */
    fun innerAt(window: Offset): Pair<String, String>? = find(window, inner = true)?.let { (key, _, id) -> key to id }

    /**
     * Il blocco sotto il punto e dove sta la sua prima riga nella finestra,
     * per i sei puntini (`BlockHandle.kt`). Un blocco che non dice di più (un
     * divisore, un'immagine) dice solo dove comincia: la sua "riga" è alta al
     * massimo [islandLine].
     */
    fun lineAt(window: Offset, islandLine: Float): Pair<String, LineBounds>? {
        val (_, entry, id) = find(window, inner = true) ?: return null
        // **Il gruppo di colonne non ha puntini suoi** (dal 13/11/2026, come su Notion;
        // trovato dall'utente: "un'icona dei sei puntini è sbucata dal nulla" a metà di
        // un database in colonna): li hanno le sue righe. Fuori da loro restano quelli di prima.
        if (!entry.handle) return null
        val c = entry.coordinates
        val line = entry.lineOf?.invoke(id, c) ?: LineBounds(0f, minOf(c.size.height.toFloat(), islandLine))
        val origin = c.localToWindow(Offset.Zero)
        return id to LineBounds(origin.y + line.top, origin.y + line.bottom, line.start?.let { origin.x + it })
    }

    /**
     * Il blocco sotto il punto e dove sta **tutto** nella finestra, per
     * trascinarci sopra un altro blocco (`BlockDrag.kt`): dall'alto al basso,
     * e da sinistra a destra dove sta il suo testo (nella pagina, o nella
     * colonna). Un blocco
     * che non dice di più (un divisore, un database) è tutta la sua voce.
     */
    fun blockAt(window: Offset): Pair<String, BlockBox>? {
        val (_, entry, id) = find(window, inner = true) ?: return null
        val c = entry.coordinates
        val box = entry.extentOf?.invoke(id, c) ?: LineBounds(0f, c.size.height.toFloat())
        val origin = c.localToWindow(Offset.Zero)
        return id to BlockBox(origin.y + box.top, origin.y + box.bottom, origin.x + entry.textInset, origin.x + c.size.width - entry.textInset)
    }

    /** Dove sta adesso, dall'alto al basso nella finestra, il blocco [id]; null se non si vede (vedi [blockAt]). */
    fun boundsOf(id: String): LineBounds? {
        for (entry in entries.values) {
            val c = entry.coordinates
            if (entry.nested || !c.isAttached) continue
            val box = entry.extentOf?.invoke(id, c) ?: if (entry.extentOf == null && entry.blockAt(0f) == id) LineBounds(0f, c.size.height.toFloat()) else null
            if (box != null) {
                val origin = c.localToWindow(Offset.Zero)
                return LineBounds(origin.y + box.top, origin.y + box.bottom)
            }
        }
        return null
    }

    /**
     * Le voci della pagina nella finestra: da sinistra a destra dove sta il
     * loro testo, e dove finisce in basso l'ultima che si vede. Null senza voci.
     */
    fun pageExtent(): Triple<Float, Float, Float>? {
        var left = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (entry in entries.values) {
            val c = entry.coordinates
            if (entry.nested || !c.isAttached) continue
            val origin = c.localToWindow(Offset.Zero)
            left = minOf(left, origin.x + entry.textInset)
            right = maxOf(right, origin.x + c.size.width - entry.textInset)
            bottom = maxOf(bottom, origin.y + c.size.height)
        }
        return if (left == Float.MAX_VALUE) null else Triple(left, right, bottom)
    }
}

/** Dove sta un blocco nella finestra, da [top] a [bottom] e da [left] a [right] (vedi `BlockPicker.blockAt`). */
data class BlockBox(val top: Float, val bottom: Float, val left: Float, val right: Float)

/**
 * Dove sta la prima riga di un blocco: dall'alto al basso le sue lettere, e
 * dove comincia da sinistra (null: dove comincia il testo della pagina).
 */
class LineBounds(val top: Float, val bottom: Float, val start: Float? = null)

/**
 * Questa voce si segna fra quelle che il mouse può scegliere ([BlockPicker]):
 * [blockAt] dice quale blocco c'è a un'altezza della voce, [lineOf] dove sta
 * la prima riga di un blocco, rispetto alla voce (null: la voce lo dice da
 * sé). Se ne va con lei.
 */
@Composable
fun Modifier.pickableAs(
    key: String,
    lineOf: ((String, LayoutCoordinates) -> LineBounds?)? = null,
    extentOf: ((String, LayoutCoordinates) -> LineBounds?)? = null,
    nested: Boolean = false,
    textInset: Float = 0f,
    handle: Boolean = true,
    blockAt: (Float) -> String?
): Modifier {
    val picker = LocalBlockPicker.current ?: return this
    val latest = rememberUpdatedState(blockAt)
    val latestLine = rememberUpdatedState(lineOf)
    val latestExtent = rememberUpdatedState(extentOf)
    DisposableEffect(picker, key) { onDispose { picker.remove(key) } }
    return onGloballyPositioned { coordinates ->
        picker.put(
            key, coordinates, { y -> latest.value(y) },
            latestLine.value?.let { { id, c -> latestLine.value?.invoke(id, c) } },
            latestExtent.value?.let { { id, c -> latestExtent.value?.invoke(id, c) } },
            nested,
            textInset,
            handle
        )
    }
}

/** I blocchi selezionati (quelli di primo livello) e il colore del velo, per chi li disegna. */
class BlockSelectionLook(val selected: State<Set<String>>, val veil: Color)

val LocalBlockPicker = staticCompositionLocalOf<BlockPicker?> { null }
val LocalBlockSelection = staticCompositionLocalOf<BlockSelectionLook?> { null }

/**
 * **Maiusc+freccia oltre il campo: i blocchi interi** (dal 17/11/2026,
 * trovato dall'utente sul PC: selezionando con Maiusc e le frecce "non posso
 * andare giù o su perché il titolone bugga tutto"): un titolo più grande sta
 * in un campo suo, e la selezione del testo non esce da un campo. Arrivati in
 * cima o in fondo al campo, come in Notion si passa ai blocchi interi: dalla
 * riga [anchor] (dove è cominciata la selezione) a quella dopo (o prima, con
 * [down] falso) di [edge], l'ultima (o la prima) del campo. Vero se è
 * successo; null dove non si può.
 */
val LocalBlockExtend = staticCompositionLocalOf<((anchor: String, edge: String, down: Boolean) -> Boolean)?> { null }

/** I blocchi di [order] da [a] a [b] compresi, in qualunque verso; vuoto se uno dei due non c'è. */
fun blockRange(order: List<String>, a: String, b: String): Set<String> {
    val from = order.indexOf(a)
    val to = order.indexOf(b)
    if (from < 0 || to < 0) return emptySet()
    return order.subList(minOf(from, to), maxOf(from, to) + 1).toSet()
}

/**
 * Il gesto del mouse sulla pagina, guardato prima di tutti e preso solo
 * quando diventa una selezione di blocchi: trascinando fuori dal campo
 * dov'è cominciato, [onSelect] riceve i blocchi dal primo a quello sotto il
 * puntatore ([order], l'ordine della pagina); un clic su un divisore
 * ([selectsOnClick]) seleziona lui; un clic altrove toglie la selezione
 * che c'era ([selected]) e arriva al testo come sempre.
 *
 * **Trascinando vicino al bordo in alto o in basso la pagina scorre da sola**
 * (dal 10/11/2026, chiesto dall'utente: "non mi fa scorrere con il mouse se
 * con esso seleziono il testo"), più veloce quanto più si è vicini al bordo
 * o oltre, con [scrollBy]: anche mentre si seleziona il testo di un campo, e
 * se sotto il puntatore arriva un altro blocco si passa ai blocchi interi.
 * La rotella resta della pagina.
 */
fun Modifier.mouseBlockSelection(
    picker: BlockPicker,
    coordinates: () -> LayoutCoordinates?,
    order: () -> List<String>,
    selectsOnClick: (String) -> Boolean,
    /** I blocchi scelti adesso (vuoto: nessuno). */
    selection: () -> Set<String>,
    /**
     * Le righe dentro il gruppo di colonne [group], colonna dopo colonna (dal 23/11/2026, trovato
     * dall'utente: "non posso selezionare i vari blocchi del testo" in due colonne): da una riga a
     * un'altra dello stesso gruppo si scelgono loro, non il gruppo intero. Vuoto: non è un gruppo.
     */
    innerOrder: (group: String) -> List<String> = { emptyList() },
    scrollBy: suspend (Float) -> Unit,
    /** Il rettangolo azzurro, nelle coordinate della pagina (vedi [drawMarquee]); null: niente rettangolo. */
    marquee: MutableState<Rect?>? = null,
    onSelect: (Set<String>?) -> Unit
): Modifier = pointerInput(picker) {
    // Il blocco cliccato per ultimo (e la riga, se è in un gruppo di colonne): Maiusc + clic sceglie da lui.
    var anchor: Pair<String, String?>? = null
    coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            val page = coordinates() ?: return@awaitEachGesture
            fun hit(position: Offset) = runCatching { picker.at(page.localToWindow(position)) }.getOrNull()
            fun innerHit(position: Offset) = runCatching { picker.innerAt(page.localToWindow(position)) }.getOrNull()?.second
            val start = hit(down.position)
            // La riga di partenza, se è dentro un gruppo di colonne.
            val startLine = start?.let { (_, group) -> innerHit(down.position)?.takeIf { it != group && it in innerOrder(group) } }
            /** Fra il blocco di partenza e quello in [position]: le righe del gruppo, se si resta lì dentro. */
            fun rangeTo(position: Offset): Set<String> {
                val now = hit(position) ?: return emptySet()
                val from = start ?: return emptySet()
                if (startLine != null && now.second == from.second) {
                    val line = innerHit(position) ?: return emptySet()
                    return blockRange(innerOrder(from.second), startLine, line)
                }
                return blockRange(order(), from.second, now.second)
            }
            val base = selection()
            val hadSelection = base.isNotEmpty()
            // **Con Ctrl si aggiunge** (dal 23/11/2026, chiesto dall'utente: "più blocchi ma non attaccati
            // l'uno con l'altro"): i blocchi scelti restano, e quelli nuovi si aggiungono.
            val ctrl = currentEvent.keyboardModifiers.isCtrlPressed
            fun choose(ids: Set<String>) = onSelect(if (ctrl) base + ids else ids)
            // **Maiusc + clic, come in Esplora file** (dal 11/12/2026, chiesto dall'utente: un file cliccato, poi
            // un altro più giù, e sono scelti tutti quelli in mezzo): i blocchi dall'ultimo cliccato a questo. Con
            // Ctrl si aggiungono a quelli già scelti. Nello stesso blocco resta la selezione del testo.
            val from = anchor
            val clicked = start?.let { startLine ?: it.second }
            if (currentEvent.keyboardModifiers.isShiftPressed && start != null && from != null && clicked != (from.second ?: from.first) &&
                runCatching { !picker.ownsDragAt(page.localToWindow(down.position)) }.getOrDefault(true)
            ) {
                val (fromBlock, fromLine) = from
                val range = if (fromLine != null && startLine != null && fromBlock == start.second) {
                    blockRange(innerOrder(fromBlock), fromLine, startLine)
                } else {
                    blockRange(order(), fromBlock, start.second)
                }
                if (range.isNotEmpty()) {
                    down.consume()
                    choose(range)
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                    }
                    return@awaitEachGesture
                }
            }
            if (start != null) anchor = start.second to startLine
            if (ctrl && start != null && runCatching { !picker.ownsDragAt(page.localToWindow(down.position)) }.getOrDefault(true)) {
                // Ctrl + clic su un blocco lo aggiunge (o, se c'era già, lo toglie); Ctrl + trascinamento
                // aggiunge i blocchi da lui a quello sotto il puntatore. Il testo non prende il cursore.
                down.consume()
                var dragged = false
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) {
                        val clicked = startLine ?: start.second
                        if (!dragged) onSelect(if (clicked in base) base - clicked else base + clicked)
                        break
                    }
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) dragged = true
                    if (dragged) rangeTo(change.position).takeIf { it.isNotEmpty() }?.let { choose(it) }
                }
                return@awaitEachGesture
            }
            var blocks = false
            var pointer = down.position
            var moved = false

            // **Il rettangolo azzurro, come sul desktop di Windows e del Mac** (dal 17/11/2026, chiesto
            // dall'utente: "selezionare i blocchi di una pagina già ancora da prima di toccarli"): premuto
            // fuori dal testo (nei margini ai lati, o sotto l'ultimo blocco) e trascinando, i blocchi che
            // il rettangolo tocca sono scelti. Si aggancia al primo blocco che tocca, e lo segue mentre la
            // pagina scorre (al bordo o con la rotella): la scelta va da lui a quello verso il puntatore.
            // Dal 19/11/2026 non su un database (l'utente: spostando una pagina "mi appare quel famoso
            // rettangolino", perché la maniglia delle righe sta a sinistra della colonna del testo),
            // dal 23/11/2026 anche dentro le colonne (vedi `BlockPicker.ownsDragAt`).
            val boxing = marquee != null && runCatching {
                val at = page.localToWindow(down.position)
                if (picker.ownsDragAt(at)) return@runCatching false
                val (left, right, bottom) = picker.pageExtent() ?: return@runCatching false
                at.x < left || at.x > right || (start == null && at.y > bottom)
            }.getOrDefault(false)
            var anchor: String? = null
            var anchorDy = 0f
            var startY = down.position.y
            fun topOf(id: String): Float? = runCatching { picker.boundsOf(id) }.getOrNull()?.let { page.windowToLocal(Offset(0f, it.top)).y }
            /** Il primo blocco andando da [fromY] verso [towardY], o null se in mezzo non ce n'è. */
            fun nearest(fromY: Float, towardY: Float): String? {
                val step = if (towardY >= fromY) 4f else -4f
                var y = fromY
                while (if (step > 0) y <= towardY else y >= towardY) {
                    hit(Offset(down.position.x, y))?.let { return it.second }
                    y += step
                }
                return null
            }
            fun followBox(position: Offset) {
                val id = anchor
                if (id == null) {
                    anchor = nearest(startY, position.y)
                    anchor?.let { found -> topOf(found)?.let { anchorDy = startY - it } }
                } else {
                    // Il blocco di partenza si è spostato con la pagina; fuori dallo schermo, il rettangolo parte dal bordo.
                    startY = topOf(id)?.let { it + anchorDy } ?: if (startY < position.y) 0f else size.height.toFloat()
                }
                marquee?.value = Rect(
                    minOf(down.position.x, position.x), minOf(startY, position.y),
                    maxOf(down.position.x, position.x), maxOf(startY, position.y)
                )
                val from = anchor
                val to = hit(position)?.second ?: nearest(position.y, startY)
                val ids = order()
                choose(if (from != null && to != null) blockRange(ids, from, to) else emptySet())
            }

            /**
             * Sotto il puntatore: nella riga dov'è cominciato si seleziona il testo, appena fuori i
             * blocchi interi, **come in Notion** (dal 17/11/2026, scelto dall'utente: prima il testo
             * continuava fino al bordo del campo, e un titolo grande, che sta in un campo suo, faceva
             * passare ai blocchi a metà strada). Poi si resta sui blocchi. Vero se ora si scelgono blocchi.
             */
            fun follow(position: Offset): Boolean {
                if (start == null) return false
                val now = hit(position) ?: return blocks
                // Nello stesso gruppo di colonne conta la riga, non il gruppo: nella stessa riga si seleziona il
                // testo; fra due righe (o fra le colonne) resta com'era, come fra due blocchi della pagina.
                val nowLine = if (startLine != null && now.second == start.second) innerHit(position) ?: return blocks else null
                val sameLine = if (nowLine != null) nowLine == startLine else now.second == start.second
                if (!blocks && sameLine) return false
                blocks = true
                rangeTo(position).takeIf { it.isNotEmpty() }?.let { onSelect(it) }
                return true
            }

            val zone = EDGE_ZONE.toPx()
            fun edgeSpeed(y: Float): Float = edgeScrollStep(y, size.height.toFloat(), zone)
            var edge: Job? = null
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    // La rotella mentre si seleziona fa scorrere la pagina: non è un trascinamento, ma
                    // sotto il puntatore fermo arrivano altre righe, e la selezione le segue (dal 17/11/2026).
                    if (event.type == PointerEventType.Scroll) {
                        launch {
                            delay(EDGE_FRAME_MS * 2)
                            if (boxing) {
                                if (moved) followBox(pointer)
                            } else {
                                follow(pointer)
                            }
                        }
                        continue
                    }
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        // Lasciato il rettangolo: i blocchi restano scelti, e il clic non arriva alla pagina.
                        if (boxing && moved) change.consume()
                        if (!blocks) {
                            when {
                                !moved && start != null && selectsOnClick(start.second) -> {
                                    change.consume()
                                    onSelect(setOf(start.second))
                                }
                                hadSelection -> onSelect(null)
                            }
                        }
                        break
                    }
                    pointer = change.position
                    if ((pointer - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    if (boxing) {
                        if (moved) {
                            blocks = true
                            followBox(pointer)
                            change.consume()
                        }
                    } else if (follow(pointer)) {
                        change.consume()
                    }
                    if (moved && edge?.isActive != true && edgeSpeed(pointer.y) != 0f) {
                        edge = launch {
                            while (true) {
                                val step = edgeSpeed(pointer.y)
                                if (step == 0f) break
                                scrollBy(step)
                                if (boxing) followBox(pointer) else follow(pointer)
                                delay(EDGE_FRAME_MS)
                            }
                        }
                    }
                }
            } finally {
                edge?.cancel()
                marquee?.value = null
            }
        }
    }
}

/** Il rettangolo azzurro di [mouseBlockSelection], sopra la pagina: un velo di [color] e il suo bordo. */
fun Modifier.drawMarquee(marquee: State<Rect?>, color: Color): Modifier = drawWithContent {
    drawContent()
    val box = marquee.value ?: return@drawWithContent
    drawRect(color.copy(alpha = 0.15f), topLeft = box.topLeft, size = box.size)
    drawRect(color.copy(alpha = 0.7f), topLeft = box.topLeft, size = box.size, style = Stroke(width = 1.dp.toPx()))
}

/**
 * Di quanto scorre da sola la pagina alta [height] a ogni giro, col puntatore
 * all'altezza [y]: verso l'alto (meno) o il basso entro [zone] dal bordo, più
 * veloce quanto più ci si avvicina, il doppio oltre. 0 lontano dai bordi.
 */
fun edgeScrollStep(y: Float, height: Float, zone: Float): Float = when {
    y < zone -> -EDGE_MAX_STEP * ((zone - y) / zone).coerceAtMost(2f)
    y > height - zone -> EDGE_MAX_STEP * ((y - (height - zone)) / zone).coerceAtMost(2f)
    else -> 0f
}

/** Quanto vicino al bordo comincia lo scorrimento da soli, e quanto al massimo per giro (raddoppia oltre il bordo). */
internal val EDGE_ZONE = 48.dp
private const val EDGE_MAX_STEP = 18f
internal const val EDGE_FRAME_MS = 16L

/** I tasti della selezione: cosa fare, o null se il tasto non le serve. */
enum class SelectionKey { DELETE, COPY, CUT, ALL, CLOSE }

fun selectionKeyOf(event: KeyEvent): SelectionKey? {
    if (event.type != KeyEventType.KeyDown) return null
    return when {
        event.key == Key.Delete || event.key == Key.Backspace -> SelectionKey.DELETE
        event.key == Key.Escape -> SelectionKey.CLOSE
        event.isCtrlPressed && event.key == Key.C -> SelectionKey.COPY
        event.isCtrlPressed && event.key == Key.X -> SelectionKey.CUT
        event.isCtrlPressed && event.key == Key.A -> SelectionKey.ALL
        else -> null
    }
}

/**
 * **Ctrl+Z e Ctrl+Y (o Ctrl+Maiusc+Z) sono l'Annulla della pagina** (dal
 * 11/11/2026, trovato dall'utente sul PC: "CTRL + Z non funziona
 * correttamente"). Il campo di testo di Compose ha un annulla suo, che
 * conosce solo il testo del campo: rimetteva un testo vecchio del gruppo di
 * righe, che la pagina riscriveva sui blocchi, e non sapeva niente di
 * divisori o blocchi eliminati. Vero per Annulla, falso per Ripristina, null
 * per gli altri tasti.
 */
fun undoKeyOf(event: KeyEvent): Boolean? {
    if (event.type != KeyEventType.KeyDown || !event.isCtrlPressed) return null
    return when {
        event.key == Key.Z && !event.isShiftPressed -> true
        event.key == Key.Y || (event.key == Key.Z && event.isShiftPressed) -> false
        else -> null
    }
}

/** Ctrl+A nei campi della pagina: tutta la pagina (non solo il pezzo di testo). */
fun isSelectAll(event: KeyEvent): Boolean = event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.A

/**
 * **Ctrl+A: prima il blocco, poi la pagina** (dal 18/11/2026, chiesto dall'utente, come su Notion):
 * il campo col cursore ci mette [inField], che sceglie il testo del suo blocco e dice sì; se è già
 * tutto scelto (o il blocco è vuoto) dice no, e Ctrl+A sceglie tutta la pagina come prima.
 */
class BlockSelectAll {
    var inField: (() -> Boolean)? = null

    /**
     * Il blocco del database dentro la pagina col cursore in una sua cella, o null. Lì i tasti restano della cella
     * (dal 11/12/2026, chiesto dall'utente: Ctrl+A in una cella sceglieva tutta la pagina col database in una
     * colonna o in un toggle; fuori ci pensava già la voce della pagina).
     */
    var database: String? = null
}

val LocalBlockSelectAll = staticCompositionLocalOf<BlockSelectAll?> { null }

/**
 * Nel testo [text] scelto da [from] a [to]: il blocco (la riga) del cursore da scegliere tutto, o
 * null se è già tutto scelto, è vuoto o la scelta va già oltre.
 */
fun ownLineToSelect(text: String, from: Int, to: Int): IntRange? {
    val start = text.lastIndexOf('\n', from - 1) + 1
    val end = text.indexOf('\n', from).let { if (it < 0) text.length else it }
    if (start == end || to > end || (from <= start && to >= end)) return null
    return start until end
}

/**
 * Nel testo [body] di un gruppo di righe (una riga per blocco di [lines]), il blocco della riga di [at]
 * con le sue righe di Maiusc+Invio (vedi `heldListType`): da dove a dove sceglierlo.
 */
fun clickedBlockText(body: String, at: Int, lines: List<BlockEntity>): IntRange {
    val starts = listOf(0) + body.indices.filter { body[it] == '\n' }.map { it + 1 }
    val line = starts.indexOfLast { it <= at }.coerceAtLeast(0)
    fun level(i: Int) = lines.getOrNull(i)?.indentLevel
    var first = line
    while (lines.getOrNull(first)?.heldListType != null && level(first - 1) == level(first) &&
        lines.getOrNull(first - 1)?.let { it.heldListType != null || it.type in LIST_INDENT_TYPES } == true) first--
    var last = first
    if (lines.getOrNull(first)?.let { it.heldListType != null || it.type in LIST_INDENT_TYPES } == true) {
        while (lines.getOrNull(last + 1)?.heldListType != null && level(last + 1) == level(first)) last++
    }
    val end = starts.getOrNull(last + 1)?.minus(1) ?: body.length
    return starts.getOrElse(first) { body.length }.coerceAtMost(end) until end
}

/**
 * **Tre clic scelgono un blocco solo** (dal 08/12/2026, trovato dall'utente: "invece che selezionarmi
 * tutto il blocco singolo … mi seleziona più blocchi diversi"): al terzo clic veloce Compose sceglie
 * fino agli a-capo più vicini, ma accanto alle voci rientrate l'a-capo è `HANG_BREAK` e la scelta
 * prendeva le righe sopra e sotto. Dopo che il campo ha usato il clic, se ha scelto qualcosa,
 * [onThird] riceve la scelta di prima (del doppio clic, sulla riga giusta) per rimettere il blocco.
 */
fun Modifier.thirdClickBlock(selection: () -> TextRange, onThird: (TextRange) -> Unit): Modifier = pointerInput(Unit) {
    // Come conta Compose (`ClicksCounter`): entro il doppio clic e a meno della soglia del mouse.
    val slop = viewConfiguration.touchSlop * 0.125f
    var clicks = 0
    var lastTime = 0L
    var lastAt = Offset.Zero
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull() ?: continue
            if (event.type != PointerEventType.Press || !event.buttons.isPrimaryPressed || change.type != PointerType.Mouse) continue
            val near = change.uptimeMillis - lastTime < viewConfiguration.doubleTapTimeoutMillis && (change.position - lastAt).getDistance() < slop
            clicks = if (near) clicks + 1 else 1
            lastTime = change.uptimeMillis
            lastAt = change.position
            if (clicks < 3) continue
            val before = selection()
            awaitPointerEvent(PointerEventPass.Final)
            if (!selection().collapsed) onThird(before)
        }
    }
}
