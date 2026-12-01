package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.RichTextSpan
import com.gabriele.notionlocal.data.entity.spliceSpans
import com.gabriele.notionlocal.ui.i18n.FindStrings

/**
 * **"Find in page" e "Replace"** (dal 01/12/2026, chiesto dall'utente fra le funzioni che mancavano: in una pagina
 * di migliaia di righe non c'era modo di saltare da una parola all'altra, né di cambiarla ovunque come in Word).
 * Sul PC Ctrl+F e Ctrl+H, sul telefono la voce del menu ⋯ della pagina. Le parole trovate si colorano nel testo
 * (vedi [markFound]), quella su cui si è più forte; la pagina ci scorre (vedi `jumpToBlockCore`).
 */
data class FindMatch(val blockId: String, val start: Int, val end: Int)

/** I blocchi col testo da cercare: le righe, gli elenchi, le caselle, i toggle, i riquadri, le citazioni, il codice. */
private val FINDABLE = setOf(
    BlockType.PARAGRAPH, BlockType.BULLET_LIST_ITEM, BlockType.NUMBERED_LIST_ITEM, BlockType.CHECKBOX, BlockType.TOGGLE,
    BlockType.CALLOUT, BlockType.QUOTE, BlockType.CODE, BlockType.NOTIFICATION
)

/**
 * Le volte che [query] compare nei blocchi della pagina, senza badare a maiuscole e minuscole, **nell'ordine in cui
 * si leggono**: le righe in cima alla pagina nel loro ordine, e quelle dentro un blocco (toggle, colonne…) subito
 * dopo di lui.
 */
fun findMatches(blocks: List<BlockEntity>, query: String, textOf: (BlockEntity) -> String): List<FindMatch> {
    if (query.isEmpty()) return emptyList()
    val byId = blocks.associateBy { it.id }
    val out = ArrayList<FindMatch>()
    for (id in readingOrder(blocks)) {
        val block = byId.getValue(id)
        if (block.type !in FINDABLE) continue
        val text = textOf(block)
        var at = text.indexOf(query, ignoreCase = true)
        while (at >= 0) {
            out += FindMatch(block.id, at, at + query.length)
            at = text.indexOf(query, at + query.length, ignoreCase = true)
        }
    }
    return out
}

/** I blocchi nell'ordine in cui si leggono: quelli in cima nel loro ordine, quelli dentro un blocco subito dopo di lui. */
fun readingOrder(blocks: List<BlockEntity>): List<String> {
    val children = blocks.groupBy { it.parentBlockId }
    val out = ArrayList<String>(blocks.size)
    fun visit(parentId: String?) {
        for (block in children[parentId].orEmpty().sortedBy { it.orderIndex }) {
            out += block.id
            visit(block.id)
        }
    }
    visit(null)
    return out
}

/** Quanto la barra copre la pagina: la riga trovata si ferma sotto di lei (vedi `jumpToBlockFrom`). */
val FIND_BAR_HEIGHT = 96.dp

/** Il testo con le parti [ranges] cambiate in [replacement], ognuna con la formattazione che aveva (vedi `spliceSpans`). */
fun replaceRanges(spans: List<RichTextSpan>, ranges: List<IntRange>, replacement: String): List<RichTextSpan> =
    ranges.sortedByDescending { it.first }.fold(spans) { current, range -> spliceSpans(current, range.first, range.last + 1, replacement) }

/** Dove sta la parola corrente dopo averla sostituita: la prima trovata da lì in avanti (o la prima della pagina). */
fun nextAfterReplace(matches: List<FindMatch>, replaced: FindMatch, replacementLength: Int, order: List<String>): Int {
    val blockAt = order.indexOf(replaced.blockId)
    val index = matches.indexOfFirst { m ->
        val at = order.indexOf(m.blockId)
        at > blockAt || (at == blockAt && m.start >= replaced.start + replacementLength)
    }
    return if (index >= 0) index else 0
}

/** Quello che si cerca adesso nella pagina, e la parola su cui si è: le righe lo colorano (vedi [markFound]). */
class FindMarks(val query: String, val current: FindMatch?)

val LocalFindMarks = compositionLocalOf<FindMarks?> { null }

private val FOUND = SpanStyle(background = Color(0x66FFC107))
private val FOUND_CURRENT = SpanStyle(background = Color(0xCCFF9800))

/** Colora le volte che si trova la parola nel testo [text] della riga [blockId], che nel testo disegnato comincia a [offset]. */
fun AnnotatedString.Builder.markFound(find: FindMarks?, blockId: String?, text: String, offset: Int) {
    if (find == null || find.query.isEmpty()) return
    var at = text.indexOf(find.query, ignoreCase = true)
    while (at >= 0) {
        val current = find.current?.let { it.blockId == blockId && it.start == at } == true
        addStyle(if (current) FOUND_CURRENT else FOUND, offset + at, offset + at + find.query.length)
        at = text.indexOf(find.query, at + find.query.length, ignoreCase = true)
    }
}

/**
 * La barra in cima alla pagina: il campo, "3/12", su e giù, la chiusura; con [onToggleReplace] (null se la pagina non
 * si scrive) la freccia che apre la riga di "Replace". Invio va alla prossima, Maiusc+Invio alla precedente, Esc
 * chiude. [focusTick] cambia quando la si riapre con la tastiera: il campo riprende il cursore.
 */
@Composable
fun FindInPageBar(
    query: String,
    onQueryChange: (String) -> Unit,
    count: Int,
    index: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    replaceOpen: Boolean,
    onToggleReplace: (() -> Unit)?,
    replacement: String,
    onReplacementChange: (String) -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    focusTick: Int,
    modifier: Modifier = Modifier
) {
    val findFocus = remember { FocusRequester() }
    LaunchedEffect(focusTick) { runCatching { findFocus.requestFocus() } }
    val keys = Modifier.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.Escape -> {
                onClose()
                true
            }
            Key.Enter, Key.NumPadEnter -> {
                if (event.isShiftPressed) onPrevious() else onNext()
                true
            }
            else -> false
        }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onToggleReplace != null) {
                    IconButton(onClick = onToggleReplace, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (replaceOpen) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                            contentDescription = FindStrings.showReplace,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.padding(horizontal = 7.dp).size(18.dp))
                }
                FindField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = FindStrings.findInPage,
                    imeAction = ImeAction.Search,
                    onAction = onNext,
                    modifier = Modifier.weight(1f).focusRequester(findFocus).then(keys)
                )
                Text(
                    when {
                        query.isEmpty() -> ""
                        count == 0 -> FindStrings.noResults
                        else -> "${index + 1}/$count"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                IconButton(onClick = onPrevious, enabled = count > 0, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = FindStrings.previous, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onNext, enabled = count > 0, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = FindStrings.next, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = FindStrings.close, modifier = Modifier.size(18.dp))
                }
            }
            if (replaceOpen && onToggleReplace != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(32.dp))
                    FindField(
                        value = replacement,
                        onValueChange = onReplacementChange,
                        placeholder = FindStrings.replaceWith,
                        imeAction = ImeAction.Done,
                        onAction = onReplace,
                        modifier = Modifier.weight(1f).onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                onClose()
                                true
                            } else if (event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)) {
                                onReplace()
                                true
                            } else {
                                false
                            }
                        }
                    )
                    TextButton(onClick = onReplace, enabled = count > 0) { Text(FindStrings.replace) }
                    TextButton(onClick = onReplaceAll, enabled = count > 0) { Text(FindStrings.replaceAll) }
                }
            }
        }
    }
}

@Composable
private fun FindField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    imeAction: ImeAction,
    onAction: () -> Unit,
    modifier: Modifier
) {
    Box(
        modifier = modifier
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AutoCaps {
            BasicTextField(
                value = value,
                onValueChange = { onValueChange(it.replace("\n", "")) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(onAny = { onAction() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
