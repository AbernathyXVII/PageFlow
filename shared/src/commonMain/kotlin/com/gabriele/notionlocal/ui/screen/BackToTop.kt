package com.gabriele.notionlocal.ui.screen

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import kotlin.math.abs
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// **"Back" mentre si scorre** (dal 27/10/2026, chiesto dall'utente): in basso al
// centro lo stesso "Back" dell'indice (`LinkBackButton`), con la freccia in su;
// toccandolo si torna in cima. **Dal 30/11/2026** (chiesto dall'utente) compare
// a ogni scorrimento, in giù o in su, anche di poco e anche in cima, e se ne va
// un secondo dopo che la pagina si è fermata; prima solo scendendo, oltre una
// schermata e mezza e i due terzi della pagina. Mentre si scrive (tastiera
// aperta) non c'è: coprirebbe il testo.
// ---------------------------------------------------------------------------

const val BACK_TO_TOP_TAG = "backToTop"

/** Fermi da tanto (ms), il pulsante se ne va (dal 30/11/2026 un secondo, prima due). */
const val BACK_TO_TOP_IDLE_MS = 1_000L

/** Lo scorrimento deve essere almeno di tanto (px): un tremolio non conta. */
private const val SCROLL_SLOP_PX = 1f

/**
 * Quante volte la pagina è scorsa col dito, la rotella o il trackpad, e con lo
 * slancio che ne segue. Lo scorrimento arriva da `connection`, messa sulla
 * lista, e conta solo col dito sulla pagina o nel suo slancio; la rotella e il
 * trackpad li vede `pointer`. Non conta quello che fa l'app da sé: il cursore
 * portato in vista (la tastiera che si apre, una riga nuova in fondo), il salto
 * di un collegamento, il "Back" stesso.
 */
@Stable
class BackToTop {
    var moves by mutableIntStateOf(0)

    /** Un dito sulla pagina. */
    private var touching = false

    /** Dentro lo slancio di uno scorrimento col dito: anche lui conta. */
    private var flinging = false

    /** Il dito che tocca e lascia la pagina, e la rotella (o il trackpad), che conta subito. */
    val pointer: Modifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                when (event.type) {
                    PointerEventType.Scroll -> if (abs(event.changes.firstOrNull()?.scrollDelta?.y ?: 0f) > 0f) moves++
                    PointerEventType.Press, PointerEventType.Release -> touching = event.changes.any { it.pressed }
                }
            }
        }
    }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if ((touching || flinging) && abs(available.y) > SCROLL_SLOP_PX) moves++
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            flinging = true
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            flinging = false
            return Velocity.Zero
        }
    }
}

@Composable
fun rememberBackToTop(list: LazyListState): BackToTop = remember(list) { BackToTop() }

/**
 * Il pulsante, mentre si scorre e per un secondo dopo; con la tastiera chiusa e
 * [allowed] (niente selezione della pagina, niente "Back" di un collegamento,
 * niente disegno).
 */
@Composable
fun BackToTopButton(state: BackToTop, list: LazyListState, allowed: Boolean, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    // Solo quando cambia sì/no: letta così la tastiera non ridisegna niente mentre sale.
    val keyboardOpen by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val scope = rememberCoroutineScope()
    // Il conto si legge qui dentro, non nel disegno: a ogni passo il pulsante non si rifà. Il primo valore è
    // quello di quando la pagina si apre: lì non si è ancora scorso niente.
    var scrolling by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) {
        snapshotFlow { state.moves }.drop(1).collectLatest {
            scrolling = true
            delay(BACK_TO_TOP_IDLE_MS)
            scrolling = false
        }
    }
    AnimatedVisibility(
        visible = allowed && scrolling && !keyboardOpen,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        BackPill(
            upward = true,
            tag = BACK_TO_TOP_TAG,
            onClick = {
                scrolling = false
                scope.launch { list.animateScrollToItem(0) }
            }
        )
    }
}
