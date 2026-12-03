package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.gabriele.notionlocal.platform.isPc
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.attrs
import com.gabriele.notionlocal.data.widgets.Widget
import com.gabriele.notionlocal.data.widgets.WidgetKind
import com.gabriele.notionlocal.data.widgets.WidgetStore
import com.gabriele.notionlocal.ui.i18n.WidgetStrings
import com.gabriele.notionlocal.ui.theme.DarkSheet
import com.gabriele.notionlocal.ui.theme.NotionGray400

/**
 * **Un widget dentro una pagina** (dal 02/12/2026, chiesto dall'utente: "fai sì che i widget possano essere messi
 * anche nelle pagine"): la stessa scheda della barra laterale (`WidgetCard`), col suo widget (vedi
 * `WidgetStore.addToPage`). Se il blocco arriva da un altro dispositivo, qui il widget nasce da com'era fatto là
 * (`WidgetStore.ensure`). Tenuto premuto, o col tasto destro, apre il menu del blocco.
 *
 * **Si ridimensiona come un'immagine** (dal 02/12/2026, chiesto dall'utente): la maniglia sul bordo destro, col dito
 * o col mouse, ne cambia la larghezza (`BlockAttrs.width`, in frazione della pagina); il widget resta a sinistra e
 * l'altezza segue il contenuto. Due tocchi sulla maniglia lo rimettono largo quanto la pagina. [onResize] null: la
 * pagina è bloccata, e la maniglia non c'è.
 */
@Composable
fun WidgetBlockContent(
    block: BlockEntity,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onResize: ((Float?) -> Unit)? = null
) {
    val ref = block.attrs.widget
    LaunchedEffect(ref) { ref?.let { WidgetStore.ensure(it) } }
    // Nascosto con "Hide widget local only": qui non c'è, sull'altro dispositivo sì.
    if (block.id in WidgetStore.state.hiddenBlockIds) return
    val widget = ref?.let { r -> WidgetStore.state.widgets.find { it.id == r.id } }
    val now by rememberNow(widget != null)
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            // Prima le barre e gli orologi del widget, che hanno il loro menu (sul PC non si aprivano).
            .onRightClickInnerFirst(onLongPress)
            .pointerInput(onLongPress) { detectTapGestures(onLongPress = { onLongPress?.invoke() }) }
    ) {
        val pageWidth = constraints.maxWidth.toFloat()
        val minWidth = with(density) { MIN_WIDGET_WIDTH.toPx() }.coerceAtMost(pageWidth)
        val saved = block.attrs.width?.coerceIn(0.01f, 1f)?.times(pageWidth)?.coerceIn(minWidth, pageWidth) ?: pageWidth
        // Mentre si trascina: la larghezza in pixel; null, quella salvata.
        var dragging by remember(block.id) { mutableStateOf<Float?>(null) }
        val width = dragging ?: saved
        val hover = remember { MutableInteractionSource() }
        val hovered by hover.collectIsHoveredAsState()
        Box(modifier = Modifier.width(with(density) { width.toDp() }).hoverable(hover)) {
            if (widget != null) {
                WidgetCard(
                    widget = widget, index = 0, count = 1, now = now, active = true, inPage = true,
                    onHideHere = { WidgetStore.hideBlockHere(block.id) }
                )
            } else {
                Text(
                    WidgetStrings.widgetElsewhere,
                    color = NotionGray400,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            if (onResize != null && widget != null) {
                // Sul PC si vede col mouse sopra (o mentre la si tira); sul telefono sempre, appena accennata.
                val shown = !isPc || hovered || dragging != null
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = 10.dp)
                        .size(width = 20.dp, height = 56.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics { contentDescription = WidgetStrings.resizeWidget }
                        .pointerInput(pageWidth) {
                            detectTapGestures(onDoubleTap = { onResize(null) })
                        }
                        .pointerInput(pageWidth, minWidth, saved) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragging = saved },
                                onDragEnd = {
                                    dragging?.let { onResize((it / pageWidth).coerceIn(0.01f, 1f)) }
                                    dragging = null
                                },
                                onDragCancel = { dragging = null }
                            ) { change, dx ->
                                change.consume()
                                dragging = ((dragging ?: saved) + dx).coerceIn(minWidth, pageWidth)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (shown) {
                        Box(
                            modifier = Modifier
                                .size(width = 5.dp, height = 40.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(NotionGray400.copy(alpha = if (dragging != null) 0.9f else 0.55f))
                        )
                    }
                }
            }
        }
    }
}

/** Più stretto di così un widget non va: le cifre del Countdown e i giorni del meteo devono starci. */
private val MIN_WIDGET_WIDTH = 200.dp

/**
 * **La scelta del widget** per un blocco nuovo ("/widget"): un tipo da zero, o la copia di uno della barra laterale
 * (con le sue impostazioni: città, barre, countdown…). La barra laterale resta com'è.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetPickerSheet(onPick: (Widget) -> Unit, onDismiss: () -> Unit) {
    val sidebar = WidgetStore.state.sidebarWidgets
    NoteBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DarkSheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SectionTitle(WidgetStrings.newWidget)
            SheetGroup {
                WidgetKind.entries.forEachIndexed { index, kind ->
                    if (index > 0) HorizontalDivider()
                    SettingsRow(
                        icon = Icons.Filled.Widgets,
                        label = WidgetStrings.kindName(kind),
                        value = null,
                        onClick = { onPick(WidgetStore.addToPage(kind)) }
                    )
                }
            }
            if (sidebar.isNotEmpty()) {
                Spacer(modifier = Modifier.size(12.dp))
                SectionTitle(WidgetStrings.copyFromSidebar)
                SheetGroup {
                    sidebar.forEachIndexed { index, widget ->
                        if (index > 0) HorizontalDivider()
                        SettingsRow(
                            icon = Icons.Filled.ContentCopy,
                            label = WidgetStrings.kindName(widget.kind()),
                            value = null,
                            onClick = { onPick(WidgetStore.addToPage(widget.kind(), copyOf = widget.id)) }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        color = NotionGray400,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 6.dp)
    )
}
