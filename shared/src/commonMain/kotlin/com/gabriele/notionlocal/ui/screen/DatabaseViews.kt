package com.gabriele.notionlocal.ui.screen

import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.PageParagraph
import com.gabriele.notionlocal.data.entity.inViewOrder
import androidx.compose.runtime.compositionLocalOf
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.ui.i18n.DbStrings
import com.gabriele.notionlocal.ui.i18n.EditorStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.theme.DarkSheet

/**
 * **Le viste di un database** (dal 29/09/2026, come su Notion). Una vista è
 * un modo di guardare lo stesso database: layout, filtro, ordinamento,
 * gruppi, colonne nascoste e grafico suoi. Ogni database ha la sua di
 * partenza (la pagina stessa) e quelle aggiunte col "+" accanto al nome della
 * vista (vedi `PageEntity.viewHostId`).
 */
class DatabaseView(
    val id: String,
    val name: String,
    val layout: DatabaseLayout,
    /**
     * Se è una vista in più. Quella di partenza è il database stesso: dal
     * 08/10/2026 si toglie anche lei, prendendo le impostazioni della vista
     * dopo (vedi `PageRepository.deleteStartingView`).
     */
    val removable: Boolean,
    /** Se il nome è suo: senza, è quello del layout e lo segue. */
    val named: Boolean,
    /**
     * Se si può togliere (dal 21/10/2026): quella di partenza solo se ne resta
     * un'altra con le stesse righe, che prende il suo posto.
     */
    val deletable: Boolean = true,
    /** "Display as" delle schede sul PC, uguale per tutte le viste: vedi `PageParagraph.viewTabDisplay`. */
    val display: String? = null
)

/** "Display as": solo il nome, solo l'icona (vedi `PageParagraph.viewTabDisplay`). */
const val VIEW_TAB_TEXT = "TEXT"
const val VIEW_TAB_ICON = "ICON"

/**
 * **Il menu della scheda di una vista sul PC** (dal 30/11/2026, chiesto dall'utente come su Notion): le sue voci
 * ([entries]) e chi avvisare quando si apre ([onOpen], per caricare i database di "Source"). Lo dà il database
 * (`DatabaseContent`), lo apre la scheda (vedi [ViewTabs]).
 */
class ViewTabMenu(val onOpen: () -> Unit, val entries: (DatabaseView) -> List<PcMenuEntry>)

val LocalViewTabMenu = compositionLocalOf<ViewTabMenu?> { null }

/** Il nome di una vista: il suo, o quello del suo layout. */
fun PageEntity.viewDisplayName(): String =
    viewName ?: (databaseLayout ?: DatabaseLayout.TABLE).displayName()

/** La vista di partenza (il database) e poi le altre, nell'ordine in cui sono nate. */
fun databaseViews(host: PageEntity, extra: List<PageEntity>): List<DatabaseView> {
    val own = host.sourceDatabaseId ?: host.id
    val settings = PageParagraph.parse(host.paragraphJson)
    return (listOf(host.toView(removable = false, settings.viewTabDisplay, deletable = extra.any { it.sourceDatabaseId == own })) +
        extra.map { it.toView(removable = true, settings.viewTabDisplay) }).inViewOrder(settings.viewOrder) { it.id }
}

private fun PageEntity.toView(removable: Boolean, display: String?, deletable: Boolean = true) =
    DatabaseView(
        id, viewDisplayName(), databaseLayout ?: DatabaseLayout.TABLE, removable, named = viewName != null, deletable = deletable,
        display = display
    )

/**
 * **Sul PC le viste in fila** (dal 18/11/2026, chiesto dall'utente, come su Notion): una scheda per
 * vista, con l'icona del layout e il nome, quella davanti evidenziata; un clic la porta davanti.
 * Troppe per lo spazio, scorrono di lato e non coprono mai le icone a destra; un nome lungo si
 * accorcia coi puntini. Le fanno scorrere il trascinamento col mouse, la rotella col mouse sopra, il
 * touchpad e le due frecce ai lati, che ci sono solo quando non ci stanno tutte (dal 03/12/2026,
 * chiesto dall'utente al posto della barra sotto). Lo scorrimento [scroll] vive fuori dalla
 * vista, così passando a un'altra non torna all'inizio, e quella davanti si porta sempre in vista.
 *
 * **Il menu di una vista** (dal 30/11/2026, chiesto dall'utente come su Notion): un clic sulla scheda davanti, o
 * il clic destro su una qualunque, apre le sue voci (vedi [LocalViewTabMenu]). Ogni scheda si mostra col nome e
 * l'icona, o solo con uno dei due ("Display as").
 */
@Composable
fun ViewTabs(
    views: List<DatabaseView>,
    activeId: String,
    scroll: ScrollState,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Dove sta ogni scheda nella fila (inizio, larghezza) e quanto se ne vede, in px.
    val bounds = remember { mutableMapOf<String, Pair<Int, Int>>() }
    val menu = LocalViewTabMenu.current
    var menuFor by remember { mutableStateOf<String?>(null) }
    fun openMenu(id: String) {
        menu?.onOpen?.invoke()
        menuFor = id
    }
    var viewport by remember { mutableIntStateOf(0) }
    LaunchedEffect(activeId, viewport, views.size) {
        val (x, width) = bounds[activeId] ?: return@LaunchedEffect
        if (viewport <= 0) return@LaunchedEffect
        when {
            x < scroll.value -> scroll.animateScrollTo(x)
            x + width > scroll.value + viewport -> scroll.animateScrollTo(x + width - viewport)
        }
    }
    val scope = rememberCoroutineScope()
    val overflow = scroll.maxValue > 0
    // Una freccia ai lati: sposta di tre quarti di quello che si vede; spenta (sbiadita) in fondo.
    @Composable
    fun Arrow(left: Boolean) {
        val enabled = if (left) scroll.value > 0 else scroll.value < scroll.maxValue
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(percent = 50))
                .clickable(enabled = enabled) {
                    val step = (viewport * 0.75f).roundToInt()
                    scope.launch { scroll.animateScrollTo((scroll.value + if (left) -step else step).coerceIn(0, scroll.maxValue)) }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (left) Icons.Filled.KeyboardArrowLeft else Icons.Filled.KeyboardArrowRight,
                contentDescription = if (left) DbStrings.previousViews else DbStrings.nextViews,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.3f)
            )
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (overflow) Arrow(left = true)
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .onSizeChanged { viewport = it.width }
                // **Trascinate col mouse** (dal 03/12/2026, chiesto dall'utente): oltre il primo scatto la fila
                // segue il mouse, e il clic sulla scheda non parte. Col dito ci pensa già `horizontalScroll`.
                .pointerInput(scroll) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.type != PointerType.Mouse || scroll.maxValue == 0) return@awaitEachGesture
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            scroll.dispatchRawDelta(-over)
                        } ?: return@awaitEachGesture
                        horizontalDrag(start.id) { change ->
                            scroll.dispatchRawDelta(-change.positionChange().x)
                            change.consume()
                        }
                    }
                }
                // La rotella su e giù, col mouse sopra, la fa scorrere di lato (quella di lato e il
                // touchpad li prende già `horizontalScroll`, qui sotto).
                .pointerInput(scroll) {
                    awaitPointerEventScope {
                        while (true) {
                            // Prima di `horizontalScroll`, che la rotella su e giù la prende senza muoversi.
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: continue
                            if (event.type != PointerEventType.Scroll || change.isConsumed || scroll.maxValue == 0) continue
                            if (change.scrollDelta.x != 0f || change.scrollDelta.y == 0f) continue
                            scroll.dispatchRawDelta(change.scrollDelta.y * 40.dp.toPx())
                            change.consume()
                        }
                    }
                }
                .horizontalScroll(scroll),
            verticalAlignment = Alignment.CenterVertically
        ) {
            views.forEach { view ->
                val active = view.id == activeId
                val tint = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                Box(modifier = Modifier.onPlaced { bounds[view.id] = it.positionInParent().x.roundToInt() to it.size.width }) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 200.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .then(if (active) Modifier.background(MaterialTheme.colorScheme.surfaceVariant) else Modifier)
                        .onRightClick(if (menu != null) {
                            { openMenu(view.id) }
                        } else {
                            null
                        })
                        .clickable { if (active && menu != null) openMenu(view.id) else onPick(view.id) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (view.display != VIEW_TAB_TEXT) {
                        Icon(
                            view.layout.icon(),
                            // Solo l'icona: il nome lo dice lei.
                            contentDescription = if (view.display == VIEW_TAB_ICON) view.name else null,
                            modifier = Modifier.size(16.dp),
                            tint = tint
                        )
                    }
                    if (view.display == null) Spacer(modifier = Modifier.size(6.dp))
                    if (view.display != VIEW_TAB_ICON) {
                        Text(view.name, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (menu != null && menuFor == view.id) {
                    PcContextMenu(entries = menu.entries(view), onDismiss = { menuFor = null })
                }
                }
                Spacer(modifier = Modifier.size(2.dp))
            }
        }
        if (overflow) Arrow(left = false)
    }
}

/**
 * **Toccando il nome della vista**: l'elenco delle viste, per passare da una
 * all'altra. Il layout della vista di adesso si cambia dalle impostazioni
 * ("Layout"). Dai tre puntini di una vista: **"Edit view"** (dal 08/10/2026,
 * la si mette davanti e si aprono le sue impostazioni), "Rename" e "Delete
 * view" — anche per quella di partenza, purché ne resti un'altra. In fondo
 * se ne aggiunge una. Con la vista bloccata ("Lock view") si guarda soltanto.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewsSheet(
    views: List<DatabaseView>,
    activeId: String,
    canEdit: Boolean,
    onPick: (String) -> Unit,
    onEdit: (DatabaseView) -> Unit,
    onRename: (DatabaseView) -> Unit,
    onDelete: (DatabaseView) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
    /** Su (-1) o giù (+1) di un posto (dal 02/12/2026). */
    onMove: (DatabaseView, Int) -> Unit = { _, _ -> }
) {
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
                .navigationBarsPadding()
        ) {
            Text(
                DbStrings.views,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            SheetGroup {
                views.forEachIndexed { index, view ->
                    if (index > 0) HorizontalDivider()
                    ViewRow(
                        view = view,
                        active = view.id == activeId,
                        canEdit = canEdit,
                        // L'ultima vista che resta non si toglie.
                        canDelete = views.size > 1 && view.deletable,
                        onPick = { onPick(view.id) },
                        onEdit = { onEdit(view) },
                        onRename = { onRename(view) },
                        onDelete = { onDelete(view) },
                        onMoveUp = if (index > 0) { { onMove(view, -1) } } else null,
                        onMoveDown = if (index < views.lastIndex) { { onMove(view, +1) } } else null
                    )
                }
            }
            Spacer(modifier = Modifier.size(12.dp))
            SheetGroup {
                SettingsRow(
                    icon = Icons.Filled.Add,
                    label = DbStrings.addView,
                    value = null,
                    enabled = canEdit,
                    onClick = onAdd
                )
            }
            Spacer(modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ViewRow(
    view: DatabaseView,
    active: Boolean,
    canEdit: Boolean,
    canDelete: Boolean,
    onPick: () -> Unit,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            view.layout.icon(),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.size(14.dp))
        Text(
            view.name,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
        if (active) {
            Icon(
                Icons.Filled.Check,
                contentDescription = DbStrings.selected,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }, enabled = canEdit) {
                Icon(
                    Icons.Filled.MoreHoriz,
                    contentDescription = DbStrings.viewOptions,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (canEdit) 1f else 0.35f)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(DbStrings.editView) },
                    leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    }
                )
                DropdownMenuItem(
                    text = { Text(EditorStrings.rename) },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    }
                )
                // **Spostarla** (dal 02/12/2026, chiesto dall'utente): l'ordine vale anche per le schede del PC.
                DropdownMenuItem(
                    text = { Text(EditorStrings.moveUp) },
                    leadingIcon = { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null) },
                    enabled = onMoveUp != null,
                    onClick = {
                        menuOpen = false
                        onMoveUp?.invoke()
                    }
                )
                DropdownMenuItem(
                    text = { Text(EditorStrings.moveDown) },
                    leadingIcon = { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null) },
                    enabled = onMoveDown != null,
                    onClick = {
                        menuOpen = false
                        onMoveDown?.invoke()
                    }
                )
                if (canDelete) {
                    DropdownMenuItem(
                        text = { Text(DbStrings.deleteView, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

/**
 * **"+" accanto al nome della vista: una vista nuova**, come la finestra
 * "New view" di Notion — il nome e il layout; "Done" la crea e la mette
 * davanti. Le altre impostazioni partono da zero e si cambiano dopo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewViewSheet(
    /** Il database delle righe di questa vista di partenza: la sorgente di suo. */
    ownSource: String,
    /** I database fra cui scegliere la sorgente (vedi DatabaseViewModel.loadDatabases). */
    loadDatabases: ((List<PageRepository.LinkableDatabase>) -> Unit) -> Unit,
    /** Nome, layout e, per le righe di un altro database, il suo id. */
    onCreate: (String, DatabaseLayout, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var layout by remember { mutableStateOf(DatabaseLayout.TABLE) }
    // **"Data source"** (dal 21/10/2026, come su Notion): di suo le righe di
    // questo database; toccando la voce, l'elenco degli altri.
    var source by remember { mutableStateOf(ownSource) }
    var choosingSource by remember { mutableStateOf(false) }
    var databases by remember { mutableStateOf<List<PageRepository.LinkableDatabase>?>(null) }
    LaunchedEffect(Unit) { loadDatabases { databases = it } }
    val sourceName = databases?.find { it.page.id == source }?.page?.title?.ifBlank { null } ?: Strings.untitled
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
                .navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    DbStrings.newView,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDismiss) { Text(Strings.cancel) }
                TextButton(onClick = { onCreate(name, layout, source.takeIf { it != ownSource }) }) { Text(Strings.done) }
            }
            Spacer(modifier = Modifier.size(8.dp))
            AutoCaps {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.replace("\n", "") },
                    singleLine = true,
                    placeholder = { Text(DbStrings.viewName) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.size(12.dp))
            SheetGroup {
                SettingsRow(
                    icon = Icons.Filled.TableChart,
                    label = DbStrings.dataSource,
                    value = if (databases == null) null else sourceName,
                    onClick = { choosingSource = !choosingSource }
                )
                if (choosingSource) {
                    databases?.forEach { item ->
                        HorizontalDivider()
                        DatabaseChoiceRow(
                            title = item.page.title.ifBlank { Strings.untitled },
                            place = item.place,
                            selected = item.page.id == source,
                            onClick = {
                                source = item.page.id
                                choosingSource = false
                            }
                        )
                    }
                }
            }
            Text(
                DbStrings.dataSourceHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 12.dp)
            )
            // Gli stessi riquadri di "Layout" nelle impostazioni.
            DatabaseLayout.entries.chunked(3).forEach { rowLayouts ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowLayouts.forEach { candidate ->
                        LayoutChoice(
                            layout = candidate,
                            isSelected = candidate == layout,
                            onClick = { layout = candidate },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(3 - rowLayouts.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
            Spacer(modifier = Modifier.size(24.dp))
        }
    }
}

/**
 * Il nuovo nome di una vista; vuoto, torna quello del suo layout. Lasciato
 * com'era su una vista senza nome suo, resta senza: il nome continua a
 * seguire il layout.
 */
@Composable
fun RenameViewDialog(
    current: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(TextFieldValue(current, TextRange(0, current.length))) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val confirm = { onConfirm(value.text) }
    FitAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(EditorStrings.rename) },
        text = {
            AutoCaps {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.copy(text = it.text.replace("\n", "")) },
                    singleLine = true,
                    placeholder = { Text(DbStrings.viewName) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
        },
        confirmButton = { TextButton(onClick = confirm) { Text(Strings.done) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Strings.cancel) } }
    )
}

/** Prima di togliere una vista: le sue impostazioni non tornano. */
@Composable
fun DeleteViewDialog(
    name: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    FitAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${DbStrings.deleteView} “$name”") },
        text = { Text(DbStrings.deleteViewMessage) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(Strings.delete, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Strings.cancel) } }
    )
}
