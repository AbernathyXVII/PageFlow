package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.ui.i18n.DbStrings
import com.gabriele.notionlocal.ui.i18n.EditorStrings
import com.gabriele.notionlocal.ui.i18n.PostItStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.navigation.diagonalResizeCursor
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// ---------------------------------------------------------------------------
// **I post-it** (dal 15/12/2026, chiesto dall'utente): foglietti gialli sopra
// una pagina o un database, fermi nella finestra mentre il testo scorre. "Add
// post-it" dei tre puntini ne aggiunge uno; il "–" lo chiude in un'icona, che
// col mouse sopra lo riapre finché il mouse resta lì e, cliccata (o toccata
// sul telefono), lo riapre e basta. Si spostano dalla striscia in alto; col
// clic destro (o tenendo premuta la striscia) si eliminano. Non nei peek.
// Dalla v0.159.1 lo stesso menu ne sceglie il colore, e la maniglia
// nell'angolo in basso a destra li allarga o li restringe.
// ---------------------------------------------------------------------------

/**
 * Un post-it: il testo e dove sta, da 0 a 1 nello spazio libero (0 = a sinistra o in alto, 1 = a destra o in
 * basso), così resta al suo posto in finestre di misure diverse; [open] = aperto, se no è un'icona. [w] e [h] sono
 * la sua misura in dp, [color] il nome inglese del colore (quelli di [PostItColors]).
 */
@Serializable
data class PostIt(
    val id: String,
    val text: String = "",
    val x: Float = 1f,
    val y: Float = 0f,
    val open: Boolean = true,
    val w: Float = 200f,
    val h: Float = 200f,
    val color: String = "Yellow"
)

/** Un colore dei post-it: il foglio, la striscia in alto e il testo. */
class PostItColor(val name: String, val paper: Color, val strip: Color, val ink: Color)

/** I colori che si scelgono col clic destro; il primo, il giallo, è quello di partenza. */
val PostItColors = listOf(
    PostItColor("Yellow", Color(0xFFFFE680), Color(0xFFF5D547), Color(0xFF3B3000)),
    PostItColor("Pink", Color(0xFFFFCCE0), Color(0xFFF7A8C8), Color(0xFF4A1029)),
    PostItColor("Green", Color(0xFFCFF0B4), Color(0xFFADDC8A), Color(0xFF1F3A0C)),
    PostItColor("Blue", Color(0xFFC2E5FB), Color(0xFF97CFF1), Color(0xFF0D2E47)),
    PostItColor("Orange", Color(0xFFFFD6A8), Color(0xFFF9B672), Color(0xFF4A2600)),
    PostItColor("Purple", Color(0xFFE3D0F8), Color(0xFFCAABEE), Color(0xFF32124F))
)

private fun colorOf(note: PostIt) = PostItColors.firstOrNull { it.name == note.color } ?: PostItColors.first()

private val postItsJson = Json { ignoreUnknownKeys = true }

/** I post-it di `PageEntity.postItsJson`; un JSON rovinato vale come nessun post-it. */
fun parsePostIts(json: String?): List<PostIt> =
    json?.takeIf { it.isNotBlank() }?.let { runCatching { postItsJson.decodeFromString<List<PostIt>>(it) }.getOrNull() }.orEmpty()

/** Da salvare in `PageEntity.postItsJson`: null senza post-it. */
fun encodePostIts(notes: List<PostIt>): String? = if (notes.isEmpty()) null else postItsJson.encodeToString(notes)

/** Un post-it nuovo, aperto, in alto a destra; quelli dopo un po' più giù, per non coprirsi. */
fun withNewPostIt(notes: List<PostIt>, id: String = UUID.randomUUID().toString()): List<PostIt> =
    notes + PostIt(id = id, y = (notes.size * NEW_NOTE_STEP).coerceAtMost(1f))

/** Per i test: c'è il post-it aperto, o la sua icona. */
const val POST_IT_TAG = "postIt"
const val POST_IT_ICON_TAG = "postItIcon"
const val POST_IT_RESIZE_TAG = "postItResize"

/** Quanto stanno lontani dai bordi della finestra. */
val POST_IT_MARGIN = 12.dp

/** Più piccolo di così non si fa: ci si deve ancora scrivere. */
val POST_IT_MIN_SIZE = 120.dp
private val ICON_SIZE = 28.dp
private val STRIP_HEIGHT = 26.dp
private val GRIP_SIZE = 18.dp
private const val NEW_NOTE_STEP = 0.08f
private const val TEXT_SAVE_MS = 400L

/**
 * I post-it di [page], sopra quello che c'è sotto: [modifier] dà lo spazio dove possono stare. [addRequest] cambia
 * a ogni "Add post-it" dei tre puntini: allora ne nasce uno, col cursore dentro. Senza [editable] (pagina bloccata
 * o nel cestino) si leggono e basta.
 */
@Composable
fun PostItLayer(page: PageEntity, editable: Boolean, repository: PageRepository, addRequest: Int, modifier: Modifier = Modifier) {
    val saved = remember(page.postItsJson) { parsePostIts(page.postItsJson) }
    // Quello appena cambiato si vede subito, senza aspettare il database; arrivato lì, vale di nuovo il database.
    var local by remember(page.id) { mutableStateOf<List<PostIt>?>(null) }
    LaunchedEffect(page.postItsJson) { if (local != null && local?.let(::encodePostIts) == page.postItsJson) local = null }
    val notes = local ?: saved
    val scope = rememberCoroutineScope()
    // In fila: due cambi di fila (un clic che apre e il "–" che chiude) arrivano al database nel loro ordine.
    val writes = remember { Mutex() }
    fun save(next: List<PostIt>) {
        local = next
        scope.launch { writes.withLock { repository.setPostIts(page.id, encodePostIts(next)) } }
    }
    // Letto quando serve, non quando si è disegnato: così il secondo di due cambi di fila parte dal primo.
    fun latest() = local ?: saved
    var focusId by remember(page.id) { mutableStateOf<String?>(null) }
    var lastRequest by remember(page.id) { mutableIntStateOf(addRequest) }
    LaunchedEffect(addRequest) {
        if (addRequest == lastRequest) return@LaunchedEffect
        lastRequest = addRequest
        val id = UUID.randomUUID().toString()
        focusId = id
        save(withNewPostIt(latest(), id))
    }
    if (notes.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxSize()) {
        val space = DpSize(maxWidth, maxHeight)
        notes.forEach { note ->
            key(note.id) {
                PostItNote(
                    note = note,
                    space = space,
                    editable = editable,
                    focus = note.id == focusId,
                    onFocused = { focusId = null },
                    update = { change -> save(latest().map { if (it.id == note.id) change(it) else it }) },
                    onDelete = { save(latest().filter { it.id != note.id }) }
                )
            }
        }
    }
}

/** Un post-it, aperto o in icona, in [space] (dove possono stare i post-it). */
@Composable
private fun PostItNote(
    note: PostIt,
    space: DpSize,
    editable: Boolean,
    focus: Boolean,
    onFocused: () -> Unit,
    update: ((PostIt) -> PostIt) -> Unit,
    onDelete: () -> Unit
) {
    val density = LocalDensity.current
    val colors = colorOf(note)
    // La sua misura, mai più grande della finestra.
    val width = note.w.dp.coerceAtMost(space.width).coerceAtLeast(POST_IT_MIN_SIZE)
    val height = note.h.dp.coerceAtMost(space.height).coerceAtLeast(POST_IT_MIN_SIZE)
    val spacePx = with(density) { Offset(space.width.toPx(), space.height.toPx()) }
    val sizePx = with(density) { Offset(width.toPx(), height.toPx()) }
    val minPx = with(density) { POST_IT_MIN_SIZE.toPx() }
    // Lo spazio dove può stare il suo angolo in alto a sinistra.
    val roomPx = Offset((spacePx.x - sizePx.x).coerceAtLeast(0f), (spacePx.y - sizePx.y).coerceAtLeast(0f))
    val base = Offset(note.x.coerceIn(0f, 1f) * roomPx.x, note.y.coerceIn(0f, 1f) * roomPx.y)
    // Mentre lo si sposta: di quanto, dal suo posto.
    var drag by remember(note.id) { mutableStateOf<Offset?>(null) }
    val at = drag?.let { Offset((base.x + it.x).coerceIn(0f, roomPx.x), (base.y + it.y).coerceIn(0f, roomPx.y)) } ?: base
    // Mentre lo si allarga dalla maniglia: di quanto. L'angolo in alto a sinistra resta fermo, il bordo destro e
    // quello di sotto non escono dalla finestra.
    var grow by remember(note.id) { mutableStateOf<Offset?>(null) }
    val shownSize = grow?.let {
        Offset(
            (sizePx.x + it.x).coerceIn(minPx, maxOf(minPx, spacePx.x - at.x)),
            (sizePx.y + it.y).coerceIn(minPx, maxOf(minPx, spacePx.y - at.y))
        )
    } ?: sizePx
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    // Chiuso col "–": col mouse ancora sopra resta icona, finché il mouse non esce.
    var closedUnder by remember { mutableStateOf(false) }
    LaunchedEffect(hovered) { if (!hovered) closedUnder = false }
    val shown = note.open || drag != null || grow != null || (hovered && !closedUnder)
    val isOpen by rememberUpdatedState(note.open)
    val change by rememberUpdatedState(update)
    val current by rememberUpdatedState(at)
    val currentRoom by rememberUpdatedState(roomPx)
    val currentSize by rememberUpdatedState(shownSize)
    val currentSpace by rememberUpdatedState(spacePx)
    var menu by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val openMenu: (() -> Unit)? = if (editable) ({ menu = true }) else null
    // Chiuso, l'icona sta dove c'era l'angolo in alto a destra: lì sotto c'è il "–" appena cliccato.
    val iconShift = with(density) { (width - ICON_SIZE).toPx() }
    Box(
        Modifier
            .offset { IntOffset((at.x + if (shown) 0f else iconShift).roundToInt(), at.y.roundToInt()) }
            .hoverable(hover)
            // Cliccato (l'icona, o il post-it aperto col mouse sopra): resta aperto. Non col tasto destro, e non col
            // dito tenuto giù: quella è la pressione lunga del menu.
            .then(
                if (editable) {
                    Modifier.pointerInput(note.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture
                            val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
                            val long = down.type == PointerType.Touch && up.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                            if (!long && !isOpen) change { it.copy(open = true) }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        if (shown) {
            val shape = RoundedCornerShape(3.dp)
            val noteSize = with(density) { DpSize(shownSize.x.toDp(), shownSize.y.toDp()) }
            Box(Modifier.size(noteSize).shadow(6.dp, shape).clip(shape).background(colors.paper).testTag(POST_IT_TAG)) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(STRIP_HEIGHT)
                            .background(colors.strip)
                            .onRightClick(openMenu)
                            .onLongPressFirst(openMenu)
                            .then(
                                if (editable) {
                                    Modifier.pointerInput(note.id) {
                                        fun place() {
                                            if (drag == null) return
                                            val end = current
                                            drag = null
                                            val space = currentRoom
                                            change {
                                                it.copy(
                                                    x = if (space.x > 0f) end.x / space.x else 0f,
                                                    y = if (space.y > 0f) end.y / space.y else 0f,
                                                    open = true
                                                )
                                            }
                                        }
                                        detectDragGestures(
                                            onDragStart = { drag = Offset.Zero },
                                            onDragEnd = { place() },
                                            onDragCancel = { place() },
                                            onDrag = { pointer, amount ->
                                                pointer.consume()
                                                drag = (drag ?: Offset.Zero) + amount
                                            }
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(Modifier.weight(1f))
                        if (editable) {
                            IconButton(
                                onClick = {
                                    closedUnder = true
                                    change { it.copy(open = false) }
                                },
                                modifier = Modifier.size(STRIP_HEIGHT)
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = PostItStrings.close, tint = colors.ink, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    PostItText(note, colors.ink, editable, focus, onFocused, update)
                }
                if (editable) {
                    // La maniglia nell'angolo in basso a destra: trascinata, lo allarga o lo restringe.
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(GRIP_SIZE)
                            .diagonalResizeCursor()
                            .testTag(POST_IT_RESIZE_TAG)
                            .pointerInput(note.id) {
                                fun resized() {
                                    if (grow == null) return
                                    val end = currentSize
                                    val corner = current
                                    val window = currentSpace
                                    grow = null
                                    fun share(at: Float, free: Float) = if (free > 0f) (at / free).coerceIn(0f, 1f) else 0f
                                    change {
                                        it.copy(
                                            w = end.x.toDp().value,
                                            h = end.y.toDp().value,
                                            // Lo spazio libero è cambiato con la misura: il suo posto si riconta da lì.
                                            x = share(corner.x, window.x - end.x),
                                            y = share(corner.y, window.y - end.y)
                                        )
                                    }
                                }
                                detectDragGestures(
                                    onDragStart = { grow = Offset.Zero },
                                    onDragEnd = { resized() },
                                    onDragCancel = { resized() },
                                    onDrag = { pointer, amount ->
                                        pointer.consume()
                                        grow = (grow ?: Offset.Zero) + amount
                                    }
                                )
                            }
                            .drawBehind {
                                // Tre righine in diagonale, come nell'angolo delle finestre.
                                val ink = colors.ink.copy(alpha = 0.45f)
                                val stroke = 1.2.dp.toPx()
                                for (step in 1..3) {
                                    val d = size.width * step / 4f
                                    drawLine(ink, Offset(size.width - d, size.height - 2f), Offset(size.width - 2f, size.height - d), stroke)
                                }
                            }
                    )
                }
            }
        } else {
            val shape = RoundedCornerShape(4.dp)
            Box(
                Modifier
                    .size(ICON_SIZE)
                    .shadow(3.dp, shape)
                    .clip(shape)
                    .background(colors.paper)
                    .onRightClick(openMenu)
                    .onLongPressFirst(openMenu)
                    .testTag(POST_IT_ICON_TAG),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = PostItStrings.postIt, tint = colors.ink, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Text(
                EditorStrings.color,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp)
            )
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PostItColors.forEach { option ->
                    val picked = option.name == colors.name
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(option.paper)
                            .border(if (picked) 2.dp else 1.dp, if (picked) option.ink else option.strip, CircleShape)
                            .clickable {
                                menu = false
                                change { it.copy(color = option.name) }
                            }
                            .semantics { contentDescription = DbStrings.tagColorName(option.name) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (picked) Icon(Icons.Filled.Check, contentDescription = null, tint = option.ink, modifier = Modifier.size(14.dp))
                    }
                }
            }
            DropdownMenuItem(
                text = { Text(PostItStrings.delete, color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = {
                    menu = false
                    // Vuoto se ne va subito; con qualcosa scritto, prima la domanda.
                    if (note.text.isBlank()) onDelete() else asking = true
                }
            )
        }
    }
    if (asking) {
        FitAlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(PostItStrings.deleteQuestion) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    onDelete()
                }) { Text(Strings.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(Strings.cancel) } }
        )
    }
}

/** Il testo del post-it: si salva poco dopo l'ultimo tasto, o uscendo dal campo. */
@Composable
private fun PostItText(note: PostIt, ink: Color, editable: Boolean, focus: Boolean, onFocused: () -> Unit, update: ((PostIt) -> PostIt) -> Unit) {
    var text by remember(note.id) { mutableStateOf(note.text) }
    var focused by remember { mutableStateOf(false) }
    val change by rememberUpdatedState(update)
    val stored by rememberUpdatedState(note.text)
    // Cambiato da un'altra parte (la sincronizzazione), mentre qui non si scrive.
    LaunchedEffect(note.text) { if (!focused) text = note.text }
    LaunchedEffect(text) {
        if (text == stored) return@LaunchedEffect
        delay(TEXT_SAVE_MS)
        val typed = text
        change { it.copy(text = typed) }
    }
    val requester = remember { FocusRequester() }
    LaunchedEffect(focus) {
        if (!focus) return@LaunchedEffect
        // Il campo appena nato può non esserci ancora al primo giro.
        repeat(3) {
            delay(50)
            runCatching { requester.requestFocus() }
        }
        // Solo la prima volta: riaperto dopo, il post-it non si prende il cursore.
        onFocused()
    }
    Box(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
        if (text.isEmpty() && editable) {
            Text(PostItStrings.hint, style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.45f))
        }
        AutoCaps {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                readOnly = !editable,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = ink),
                cursorBrush = SolidColor(ink),
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(requester)
                    .onFocusChanged {
                        if (focused && !it.isFocused && text != stored) {
                            val typed = text
                            change { note -> note.copy(text = typed) }
                        }
                        focused = it.isFocused
                    }
            )
        }
    }
}
