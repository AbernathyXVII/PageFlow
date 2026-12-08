package com.gabriele.notionlocal.ui.screen

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit

/**
 * Al posto dell'a-capo, nel testo mostrato di un gruppo di righe, dove comincia o finisce una voce
 * con le righe a capo rientrate (vedi [HangingLists]): va a capo perché lì finisce un paragrafo.
 * Uno spazio (U+2000, raro in un testo vero), non un segno invisibile come U+2063: in fondo alla riga
 * non si vede e non la allunga, e Fine e il doppio clic sulla parola si fermano prima di lui, non
 * dopo (sulla riga seguente).
 */
const val HANG_BREAK = '\u2000'

/**
 * Dove finisce una riga nel testo mostrato: l'a-capo o [HANG_BREAK].
 * shortcut: un U+2000 scritto dall'utente in una voce rientrata conta come fine riga (caselle, righe
 * visibili); se capita, segnare il separatore con un'annotazione invece che col carattere.
 */
fun Char.isShownLineBreak(): Boolean = this == '\n' || this == HANG_BREAK

/**
 * `getOffsetForPosition`, ma a destra della fine di una voce rientrata resta sulla sua riga: lì PC e
 * Android danno la posizione dopo [HANG_BREAK], che è già l'inizio della riga sotto (un paragrafo
 * finisce dove comincia il seguente, e nessun separatore lo evita).
 */
fun TextLayoutResult.offsetOnLine(position: Offset): Int {
    val at = getOffsetForPosition(position)
    val text = layoutInput.text
    val past = at > 0 && text[at - 1] == HANG_BREAK && getLineForOffset(at) != getLineForVerticalPosition(position.y)
    return if (past) at - 1 else at
}

/**
 * **Con "Page line" le righe a capo di una voce partono sotto la sua prima lettera** (dal 07/12/2026,
 * chiesto dall'utente: "il testo che va a capo fai sì che sia al di sotto della primissima lettera
 * dopo il 1."): nelle voci di elenchi puntati, numerati e caselle (anche nel posto di un elenco), le
 * righe dopo la prima rientrano quanto il rientro, il segno e lo spazio dopo di lui.
 *
 * Ogni voce diventa un paragrafo col suo `TextIndent`. L'a-capo alla fine di un paragrafo Compose lo
 * disegna come una riga vuota in più (è il motivo di `INDENT_SPACES`): ai confini dei paragrafi lo
 * sostituisce [HANG_BREAK], lungo uguale, così le posizioni del cursore non cambiano. Con l'altezza di
 * riga del campo (`Trim.None`) le righe restano alte e messe come prima, al punto (provato su PC e
 * Android). L'a-capo resta prima di un'ultima riga vuota, che altrimenti sparirebbe.
 */
class HangingLists(private val measurer: TextMeasurer, private val style: TextStyle, private val density: Density) {
    private val widths = HashMap<AnnotatedString, TextUnit>()

    /**
     * Durante un evento del puntatore che cade a destra della fine di una voce rientrata, l'inizio
     * della riga sotto (nel testo mostrato) che Compose ci troverà: la mappa delle posizioni lo
     * riporta in fondo alla voce. -1 fuori da quegli eventi (vedi [hangingTaps]).
     */
    var pullBack = -1
        private set

    /** I clic e i tocchi che il campo traduce da sé, con [offsetOnLine]: si segna [pullBack] per l'evento. */
    fun Modifier.hangingTaps(layout: () -> TextLayoutResult?): Modifier = pointerInput(this@HangingLists) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val l = layout()
                val at = event.changes.firstOrNull()?.position
                pullBack = if (l == null || at == null) -1 else l.getOffsetForPosition(at).takeIf { it != l.offsetOnLine(at) } ?: -1
                // Lo stesso evento, dopo che il campo l'ha usato.
                awaitPointerEvent(PointerEventPass.Final)
                pullBack = -1
            }
        }
    }

    /**
     * [text] con le righe che cominciano in [starts] (il testo vero in [contents]), quelle di [hung]
     * rientrate e quelle con un [aligns] al centro o a destra (dal 08/12/2026, vedi `BlockEntity.textAlign`);
     * le righe sono separate da un a-capo.
     */
    fun apply(
        text: AnnotatedString,
        starts: List<Int>,
        contents: List<Int>,
        hung: List<Boolean>,
        aligns: List<TextAlign?> = emptyList()
    ): AnnotatedString {
        fun styled(i: Int) = hung[i] || aligns.getOrNull(i) != null
        if (starts.indices.none(::styled)) return text
        val last = starts.lastIndex
        fun end(i: Int) = if (i < last) starts[i + 1] - 1 else text.length
        return buildAnnotatedString {
            for (i in 0..last) {
                append(text.subSequence(starts[i], end(i)))
                if (i == last) break
                val keep = !(styled(i) || styled(i + 1)) || (i + 1 == last && starts[last] == text.length)
                if (keep) append(text.subSequence(end(i), end(i) + 1)) else append(HANG_BREAK)
            }
            for (i in 0..last) {
                if (!styled(i)) continue
                val indent = if (hung[i]) TextIndent(restLine = widthOf(text.subSequence(starts[i], contents[i]))) else null
                addStyle(
                    ParagraphStyle(textAlign = aligns.getOrNull(i) ?: TextAlign.Unspecified, textIndent = indent),
                    starts[i],
                    if (i < last) starts[i + 1] else length
                )
            }
        }
    }

    /** Dove comincia il testo dopo [prefix]: gli spazi in fondo non si misurano da soli, si misura fino a una lettera dopo. */
    private fun widthOf(prefix: AnnotatedString): TextUnit = widths.getOrPut(prefix) {
        if (widths.size > 200) widths.clear()
        val layout = measurer.measure(prefix + AnnotatedString("x"), style, softWrap = false, maxLines = 1)
        with(density) { layout.getHorizontalPosition(prefix.length, usePrimaryDirection = true).toSp() }
    }
}

@Composable
fun rememberHangingLists(): HangingLists {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyLarge
    val density = LocalDensity.current
    return remember(measurer, style, density) { HangingLists(measurer, style, density) }
}
