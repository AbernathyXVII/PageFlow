package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.platform.isPc
import com.gabriele.notionlocal.ui.format.Formats
import com.gabriele.notionlocal.ui.i18n.CommentStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** Un commento di una pagina (dal 30/11/2026): il testo, quando è stato scritto e, se cambiato, quando. */
@Serializable
data class PageComment(val id: String, val text: String, val at: Long, val editedAt: Long? = null)

private val commentsJson = Json { ignoreUnknownKeys = true }

/** I commenti di `PageEntity.commentsJson`; un JSON rovinato vale come nessun commento. */
fun parseComments(json: String?): List<PageComment> =
    json?.takeIf { it.isNotBlank() }?.let { runCatching { commentsJson.decodeFromString<List<PageComment>>(it) }.getOrNull() }.orEmpty()

/** Da salvare in `PageEntity.commentsJson`: null senza commenti. */
fun encodeComments(comments: List<PageComment>): String? = if (comments.isEmpty()) null else commentsJson.encodeToString(comments)

/** Quante volte "Add a comment" è stato scelto dai tre puntini: ogni volta il campo si apre (vedi [PageComments]). */
val LocalAddCommentRequest = compositionLocalOf { 0 }

/** Se sulla pagina si possono scrivere commenti: non bloccata, non nel cestino. */
fun canComment(page: PageEntity): Boolean = !page.isLocked && page.trashedAt == null

/**
 * **I commenti di una pagina** (dal 30/11/2026, chiesto dall'utente, come su Notion): sotto il titolo e le
 * proprietà, uno sotto l'altro con data e ora. Il campo per scriverne un altro lo apre "Add a comment" dei tre
 * puntini ([addRequest]), e se ne va col commento mandato; senza commenti la pagina resta com'era. I
 * tre puntini di un commento lo modificano o lo eliminano. Li mostrano le pagine e i database aperti a schermo
 * intero: non i peek, non i database dentro una pagina, non la pagina principale di un Workspace (vedi chi la
 * chiama).
 */
@Composable
fun PageComments(page: PageEntity, editable: Boolean, repository: PageRepository, modifier: Modifier = Modifier, addRequest: Int = 0) {
    val saved = remember(page.commentsJson) { parseComments(page.commentsJson) }
    // **Quello appena mandato si vede subito** (dal 11/12/2026, trovato dall'utente nel collaudo: il campo spariva e
    // il commento arrivava un attimo dopo, col database): finché il database non ha la lista nuova, si mostra questa.
    var local by remember(page.id, page.commentsJson) { mutableStateOf<List<PageComment>?>(null) }
    val comments = local ?: saved
    val scope = rememberCoroutineScope()
    fun save(next: List<PageComment>) {
        local = next
        scope.launch { repository.setPageComments(page.id, encodeComments(next)) }
    }
    // Il campo di un commento nuovo, aperto dai tre puntini: anche quando di commenti ce n'erano già.
    var adding by remember(page.id) { mutableStateOf(false) }
    var lastRequest by remember(page.id) { mutableIntStateOf(addRequest) }
    LaunchedEffect(addRequest) {
        if (addRequest != lastRequest) {
            lastRequest = addRequest
            adding = true
        }
    }
    var deleting by remember { mutableStateOf<PageComment?>(null) }
    if (comments.isEmpty() && !(editable && adding)) return
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        comments.forEach { comment ->
            CommentRow(
                comment = comment,
                editable = editable,
                onEdit = { text -> save(comments.map { if (it.id == comment.id) it.copy(text = text, editedAt = System.currentTimeMillis()) else it }) },
                onDelete = { deleting = comment }
            )
        }
        // **Il campo solo da "Add a comment"** (dal 09/12/2026, chiesto dall'utente): anche con dei commenti resta
        // chiuso finché non lo aprono i tre puntini, e mandato il commento (o Esc, o lasciato vuoto) se ne va.
        if (editable && adding) {
            key(addRequest) {
                CommentField(
                    initial = "",
                    focus = adding,
                    onSend = { text ->
                        save(comments + PageComment(UUID.randomUUID().toString(), text, System.currentTimeMillis()))
                        adding = false
                    },
                    onCancel = { adding = false }
                )
            }
        }
    }
    deleting?.let { comment ->
        FitAlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(CommentStrings.deleteQuestion) },
            confirmButton = {
                TextButton(onClick = {
                    save(comments.filter { it.id != comment.id })
                    deleting = null
                }) { Text(Strings.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(Strings.cancel) } }
        )
    }
}

/** Un commento: l'icona, la data e l'ora, il testo; i tre puntini per modificarlo o eliminarlo. */
@Composable
private fun CommentRow(comment: PageComment, editable: Boolean, onEdit: (String) -> Unit, onDelete: () -> Unit) {
    var editing by remember(comment.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(
            Icons.Outlined.ChatBubbleOutline,
            contentDescription = null,
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            val stamp = Formats.dateTime(comment.at) + if (comment.editedAt != null) " · ${CommentStrings.edited}" else ""
            Text(stamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (editing) {
                CommentField(
                    initial = comment.text,
                    focus = true,
                    editing = true,
                    onSend = { text ->
                        if (text != comment.text) onEdit(text)
                        editing = false
                    },
                    onCancel = { editing = false }
                )
            } else {
                Text(comment.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (editable && !editing) {
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.MoreHoriz, contentDescription = CommentStrings.options, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(CommentStrings.edit) },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = {
                            menu = false
                            editing = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(CommentStrings.delete, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

/**
 * Il campo per scrivere un commento (o cambiarlo): la freccia lo manda; sul PC anche Invio, e Maiusc+Invio va
 * a capo. Con [onCancel] c'è anche Esc, che lascia il commento com'era.
 */
@Composable
private fun CommentField(initial: String, focus: Boolean, onSend: (String) -> Unit, onCancel: (() -> Unit)?, editing: Boolean = false) {
    var text by remember(initial) { mutableStateOf(initial) }
    var hadFocus by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    LaunchedEffect(focus) {
        if (!focus) return@LaunchedEffect
        // Il campo appena nato può non esserci ancora al primo giro.
        repeat(3) {
            delay(50)
            runCatching { requester.requestFocus() }
        }
    }
    fun send() {
        val clean = text.trim()
        if (clean.isEmpty()) return
        onSend(clean)
        text = ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
            .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
            if (text.isEmpty()) Text(CommentStrings.hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AutoCaps {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(requester)
                        // Uscendo dal campo vuoto, se si può chiudere, si chiude.
                        .onFocusChanged {
                            if (it.isFocused) hadFocus = true else if (hadFocus && text.isBlank()) onCancel?.invoke()
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                isPc && (event.key == Key.Enter || event.key == Key.NumPadEnter) && !event.isShiftPressed -> {
                                    send()
                                    true
                                }
                                event.key == Key.Escape && onCancel != null -> {
                                    onCancel()
                                    true
                                }
                                else -> false
                            }
                        }
                )
            }
        }
        if (editing) {
            TextButton(onClick = { send() }, enabled = text.isNotBlank()) { Text(CommentStrings.save) }
        } else {
            IconButton(onClick = { send() }, enabled = text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = CommentStrings.send, modifier = Modifier.size(18.dp))
            }
        }
    }
}
