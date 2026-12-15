package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.ui.i18n.PostItStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// **I post-it** (dal 15/12/2026, chiesto dall'utente): foglietti gialli sopra
// una pagina o un database, fermi nella finestra mentre il testo scorre. "Add
// post-it" dei tre puntini ne aggiunge uno; il "–" lo chiude in un'icona, che
// col mouse sopra lo riapre finché il mouse resta lì e, cliccata (o toccata
// sul telefono), lo riapre e basta. Si spostano dalla striscia in alto; col
// clic destro (o tenendo premuta la striscia) si eliminano. Non nei peek.
// ---------------------------------------------------------------------------

/**
 * Un post-it: il testo e dove sta, da 0 a 1 nello spazio libero (0 = a sinistra o in alto, 1 = a destra o in
 * basso), così resta al suo posto in finestre di misure diverse; [open] = aperto, se no è un'icona.
 */
@Serializable
data class PostIt(val id: String, val text: String = "", val x: Float = 1f, val y: Float = 0f, val open: Boolean = true)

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

/** Quanto stanno lontani dai bordi della finestra. */
val POST_IT_MARGIN = 12.dp

private val NOTE_SIZE = 200.dp
private val ICON_SIZE = 28.dp
private val STRIP_HEIGHT = 26.dp
private const val NEW_NOTE_STEP = 0.08f
private const val TEXT_SAVE_MS = 400L
private val Paper = Color(0xFFFFE680)
private val PaperStrip = Color(0xFFF5D547)
private val Ink = Color(0xFF3B3000)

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
        val room = DpSize((maxWidth - NOTE_SIZE).coerceAtLeast(0.dp), (maxHeight - NOTE_SIZE).coerceAtLeast(0.dp))
        notes.forEach { note ->
            key(note.id) {
                PostItNote(
                    note = note,
                    room = room,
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

/** Un post-it, aperto o in icona, in [room] (lo spazio dove può stare il suo angolo in alto a sinistra). */
@Composable
private fun PostItNote(
    note: PostIt,
    room: DpSize,
    editable: Boolean,
    focus: Boolean,
    onFocused: () -> Unit,
    update: ((PostIt) -> PostIt) -> Unit,
    onDelete: () -> Unit
) {
    val density = LocalDensity.current
    val roomPx = with(density) { Offset(room.width.toPx(), room.height.toPx()) }
    val base = Offset(note.x.coerceIn(0f, 1f) * roomPx.x, note.y.coerceIn(0f, 1f) * roomPx.y)
    // Mentre lo si sposta: di quanto, dal suo posto.
    var drag by remember(note.id) { mutableStateOf<Offset?>(null) }
    val at = drag?.let { Offset((base.x + it.x).coerceIn(0f, roomPx.x), (base.y + it.y).coerceIn(0f, roomPx.y)) } ?: base
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    // Chiuso col "–": col mouse ancora sopra resta icona, finché il mouse non esce.
    var closedUnder by remember { mutableStateOf(false) }
    LaunchedEffect(hovered) { if (!hovered) closedUnder = false }
    val shown = note.open || drag != null || (hovered && !closedUnder)
    val isOpen by rememberUpdatedState(note.open)
    val change by rememberUpdatedState(update)
    val current by rememberUpdatedState(at)
    val currentRoom by rememberUpdatedState(roomPx)
    var menu by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val openMenu: (() -> Unit)? = if (editable) ({ menu = true }) else null
    // Chiuso, l'icona sta dove c'era l'angolo in alto a destra: lì sotto c'è il "–" appena cliccato.
    val iconShift = with(density) { (NOTE_SIZE - ICON_SIZE).toPx() }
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
            Column(Modifier.size(NOTE_SIZE).shadow(6.dp, shape).clip(shape).background(Paper).testTag(POST_IT_TAG)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(STRIP_HEIGHT)
                        .background(PaperStrip)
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
                            Icon(Icons.Filled.Remove, contentDescription = PostItStrings.close, tint = Ink, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                PostItText(note, editable, focus, onFocused, update)
            }
        } else {
            val shape = RoundedCornerShape(4.dp)
            Box(
                Modifier
                    .size(ICON_SIZE)
                    .shadow(3.dp, shape)
                    .clip(shape)
                    .background(Paper)
                    .onRightClick(openMenu)
                    .onLongPressFirst(openMenu)
                    .testTag(POST_IT_ICON_TAG),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = PostItStrings.postIt, tint = Ink, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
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
private fun PostItText(note: PostIt, editable: Boolean, focus: Boolean, onFocused: () -> Unit, update: ((PostIt) -> PostIt) -> Unit) {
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
            Text(PostItStrings.hint, style = MaterialTheme.typography.bodyMedium, color = Ink.copy(alpha = 0.45f))
        }
        AutoCaps {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                readOnly = !editable,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
                cursorBrush = SolidColor(Ink),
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
