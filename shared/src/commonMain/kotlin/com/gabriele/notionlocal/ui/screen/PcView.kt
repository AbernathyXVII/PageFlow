package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.InkStrokeEntity
import com.gabriele.notionlocal.data.export.PdfExport
import com.gabriele.notionlocal.platform.isPc
import kotlin.math.roundToInt

/*
 * **La vista "come sul PC"** (dal 16/12/2026, chiesto dall'utente): un disegno fatto sul PC, su una pagina larga
 * il doppio o il quintuplo del telefono, sul telefono finiva fuori dallo schermo e sopra le cose sbagliate, perché
 * lì la pagina va a capo in altri punti e le righe dei database sono più alte. Nella vista normale del telefono quei
 * tratti non si vedono più; un pulsante in alto apre la pagina com'è sul PC: larga quanto la pagina su cui si è
 * disegnato, con le misure del PC (`PcLook`), rimpicciolita per stare nello schermo, con lo zoom a due dita e lo
 * spostamento di lato. Lì la pagina si guarda e basta.
 *
 * **E al contrario, la vista "come sul telefono"** (dal 17/12/2026, chiesto dall'utente): sul PC un disegno fatto sul
 * telefono finiva sopra le cose sbagliate (testo più piccolo, righe dei database più basse, colonne affiancate). Nella
 * vista normale del PC non si vede; il pulsante col telefono apre la pagina larga quanto quella del telefono, con le
 * sue misure (`PcLook`), al centro e alla sua grandezza, col disegno sopra.
 * In ognuna delle due viste i tratti dell'altro dispositivo, che lì finirebbero fuori posto, non si vedono.
 */

/** Quanto più larga (o più stretta, sul PC) deve essere la pagina di un tratto perché sia dell'altro: un quarto. */
private const val WIDE_RATIO = 1.25f

/** Fin dove si ingrandisce: due volte la pagina del PC. */
private const val MAX_SCALE = 2f

/**
 * Un tratto dell'altro dispositivo, che qui si vede solo nella sua vista: sul telefono disegnato su una pagina molto
 * più larga di [width] (dp, quella di adesso); sul PC su una pagina da telefono (sotto i 600 dp, dove le colonne
 * stanno una sotto l'altra, come nel PDF) molto più stretta. Non si sa: no. [pc]: dove si guarda, il PC o il telefono
 * (nella vista dell'altro, come fa lui: i tratti di questo dispositivo).
 * shortcut: un tratto fatto sul PC in un Side peek sotto i 600 dp passa per uno del telefono (come nel PDF); se
 * capita, servirà salvare nel tratto su quale dispositivo è stato fatto.
 */
fun isOtherStroke(stroke: InkStrokeEntity, width: Float, pc: Boolean = isPc): Boolean {
    val drawn = stroke.pageWidth ?: return false
    if (width <= 0f) return false
    return if (pc) drawn < PdfExport.SIDE_BY_SIDE_MIN_DP && drawn * WIDE_RATIO < width else drawn > width * WIDE_RATIO
}

/** La larghezza della vista dell'altro: quella più usata dai suoi tratti (come il PDF); null se non ce n'è. */
fun otherViewWidthOf(strokes: List<InkStrokeEntity>, width: Float): Dp? =
    strokes.filter { isOtherStroke(it, width) }.groupingBy { kotlin.math.round(it.pageWidth!!) }.eachCount()
        .maxByOrNull { it.value }?.key?.dp

/** Lo zoom e lo spostamento di lato della vista come sul PC, per una pagina larga [width]. */
class PcViewState(val width: Dp) {
    /** 1 = tutta la pagina larga quanto lo schermo (o alla sua grandezza, se ci sta). */
    var zoom by mutableFloatStateOf(1f)

    /** Di quanto la pagina è spostata a sinistra, in px dello schermo. */
    var panX by mutableFloatStateOf(0f)

    // Le misure dell'ultimo giro di disposizione, per i gesti.
    internal var fit = 0f
    internal var screenWidth = 0
    internal var pageWidth = 0
    internal var top = 0

    // Il pezzo di px che avanza arrotondando lo scorrimento: si aggiunge al prossimo.
    private var carry = 0f

    internal val scale: Float get() = fit * zoom

    private fun clampedPan(value: Float) = value.coerceIn(0f, maxOf(0f, pageWidth * scale - screenWidth))

    /** Due dita: lo zoom intorno al punto fra le dita, che resta sotto le dita, e lo spostamento. */
    internal fun transform(centroid: Offset, zoomChange: Float, pan: Offset, list: LazyListState) {
        if (fit <= 0f) return
        val old = scale
        zoom = (zoom * zoomChange).coerceIn(1f, maxOf(1f, MAX_SCALE / fit))
        val new = scale
        panX = clampedPan((panX + centroid.x) / old * new - centroid.x - pan.x)
        // In su e in giù lo scorrimento si chiede per la prossima misura: adesso la lista ha ancora l'altezza di
        // prima e si fermerebbe in fondo (una pagina che entra tutta nello schermo non scorre).
        val y = centroid.y - top
        // La richiesta cambia subito la posizione della lista: la prossima parte da lì.
        carry += y / old - y / new - pan.y / new
        val step = carry.roundToInt()
        carry -= step
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset + step)
    }

    internal fun panBy(dx: Float) {
        panX = clampedPan(panX + dx)
    }

    internal fun placedPan() = clampedPan(panX)
}

/**
 * La pagina larga [PcViewState.width], rimpicciolita per lo schermo: due dita ingrandiscono, un dito di lato la
 * sposta (in su e in giù scorre la lista, [list], come sempre). Comincia [top] più giù, sotto i pulsanti sospesi
 * del telefono: la barra in alto del PC, rimpicciolita, è troppo bassa. Va prima di tutto quello che misura la pagina.
 * Una pagina più stretta dello schermo (quella del telefono sul PC) sta al centro, alla sua grandezza.
 */
fun Modifier.pcViewFrame(state: PcViewState, list: LazyListState, top: Dp): Modifier = this
    .clipToBounds()
    .pointerInput(state, list) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    state.transform(event.calculateCentroid(useCurrent = true), event.calculateZoom(), event.calculatePan(), list)
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    // Sul PC la pagina del telefono ci sta: il mouse che trascina sceglie il testo, come sempre.
    .then(
        if (isPc) Modifier else Modifier.pointerInput(state) {
            detectHorizontalDragGestures { change, dx ->
                change.consume()
                state.panBy(-dx)
            }
        }
    )
    .layout { measurable, constraints ->
        val pageWidth = state.width.roundToPx()
        state.pageWidth = pageWidth
        state.screenWidth = constraints.maxWidth
        state.fit = minOf(1f, constraints.maxWidth.toFloat() / pageWidth)
        state.top = top.roundToPx().coerceAtMost(constraints.maxHeight)
        val scale = state.scale
        val placeable = measurable.measure(Constraints.fixed(pageWidth, ((constraints.maxHeight - state.top) / scale).roundToInt()))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val shown = pageWidth * scale
            val x = if (shown < constraints.maxWidth) ((constraints.maxWidth - shown) / 2).roundToInt() else -state.placedPan().roundToInt()
            placeable.placeWithLayer(x, state.top) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
