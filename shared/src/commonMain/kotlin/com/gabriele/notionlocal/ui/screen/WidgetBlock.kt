package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.gestures.detectTapGestures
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
 */
@Composable
fun WidgetBlockContent(block: BlockEntity, onLongPress: (() -> Unit)?, modifier: Modifier = Modifier) {
    val ref = block.attrs.widget
    LaunchedEffect(ref) { ref?.let { WidgetStore.ensure(it) } }
    val widget = ref?.let { r -> WidgetStore.state.widgets.find { it.id == r.id } }
    val now by rememberNow(widget != null)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onRightClick(onLongPress)
            .pointerInput(onLongPress) { detectTapGestures(onLongPress = { onLongPress?.invoke() }) }
    ) {
        if (widget != null) {
            WidgetCard(widget = widget, index = 0, count = 1, now = now, active = true, inPage = true)
        } else {
            Text(
                WidgetStrings.widgetElsewhere,
                color = NotionGray400,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }
}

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
