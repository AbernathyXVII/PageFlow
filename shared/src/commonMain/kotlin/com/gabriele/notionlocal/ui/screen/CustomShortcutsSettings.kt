package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import kotlinx.coroutines.delay
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.ui.i18n.EditorStrings
import com.gabriele.notionlocal.ui.i18n.ShortcutStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.navigation.LocalShortcuts
import com.gabriele.notionlocal.ui.navigation.ShortcutCommand
import com.gabriele.notionlocal.ui.navigation.assignShortcut
import com.gabriele.notionlocal.ui.navigation.builtInShortcutName
import com.gabriele.notionlocal.ui.navigation.builtInShortcutsOf
import com.gabriele.notionlocal.ui.navigation.fixedShortcuts
import com.gabriele.notionlocal.ui.navigation.comboOf
import com.gabriele.notionlocal.ui.navigation.customCommandFor
import com.gabriele.notionlocal.ui.navigation.customShortcuts
import com.gabriele.notionlocal.ui.navigation.removeShortcut

/** I comandi di "Custom shortcuts" in gruppi, come nei menu. */
private fun shortcutGroups(): List<Pair<String, List<ShortcutCommand>>> = listOf(
    EditorStrings.textFormatting to ShortcutCommand.entries.filter { it.format != null },
    EditorStrings.turnInto to ShortcutCommand.entries.filter { it.blockType != null },
    EditorStrings.paste to ShortcutCommand.entries.filter { it.pasteMode != null },
    ShortcutStrings.general to ShortcutCommand.entries.filter { it.format == null && it.blockType == null && it.pasteMode == null }
)

/**
 * **"Custom shortcuts"** (dal 26/11/2026, chiesto dall'utente, "come fa più o meno Word"): ogni comando coi suoi
 * tasti; la × li toglie, il + apre la finestra che aspetta quelli nuovi.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomShortcutsDialog(onDismiss: () -> Unit) {
    var adding by remember { mutableStateOf<ShortcutCommand?>(null) }
    val keys = customShortcuts()
    FitAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(ShortcutStrings.customShortcuts) },
        text = {
            Column(modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text(ShortcutStrings.intro, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                shortcutGroups().forEach { (title, commands) ->
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                    commands.forEach { command ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(command.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(min = 150.dp).weight(1f))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1.4f)) {
                                keys[command].orEmpty().forEach { combo ->
                                    AssistChip(
                                        onClick = { removeShortcut(command, combo) },
                                        label = { Text(combo, style = MaterialTheme.typography.labelMedium) },
                                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = EditorStrings.remove, modifier = Modifier.size(14.dp)) }
                                    )
                                }
                                builtInShortcutsOf(command).forEach { combo -> UsualChip(combo) }
                            }
                            IconButton(onClick = { adding = command }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Add, contentDescription = ShortcutStrings.addShortcut, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                // Quelle di sempre che non si cambiano: chi preme i loro tasti si sente dire di chi sono, e qui le trova.
                Text(
                    ShortcutStrings.usual,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                )
                fixedShortcuts.forEach { (label, combos) ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(min = 150.dp).weight(1f))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1.4f)) {
                            combos.filter { customCommandFor(it) == null }.forEach { combo -> UsualChip(combo) }
                        }
                        Box(modifier = Modifier.size(32.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(Strings.done) } }
    )
    adding?.let { command ->
        ShortcutCaptureDialog(
            command = command,
            onDismiss = { adding = null },
            onAssign = { combo ->
                assignShortcut(command, combo)
                adding = null
            }
        )
    }
}

/** I tasti di una scorciatoia di sempre: senza ×, più spenti di quelli dati dall'utente. */
@Composable
private fun UsualChip(combo: String) {
    AssistChip(onClick = {}, label = { Text(combo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) })
}

/**
 * La finestra che aspetta i tasti nuovi, come "Press new shortcut key" di Word: li scrive appena premuti e dice a
 * chi erano già, poi "Assign". Intanto la finestra dell'app non li usa (vedi `Shortcuts.capturing`).
 */
@Composable
private fun ShortcutCaptureDialog(command: ShortcutCommand, onDismiss: () -> Unit, onAssign: (String) -> Unit) {
    var combo by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val shortcuts = LocalShortcuts.current
    DisposableEffect(shortcuts) {
        shortcuts.capturing = true
        onDispose { shortcuts.capturing = false }
    }
    // Il riquadro prende i tasti appena la finestra c'è (al primo giro può non esserci ancora), o col clic.
    LaunchedEffect(Unit) {
        repeat(5) {
            delay(60)
            runCatching { focus.requestFocus() }
        }
    }
    FitAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(command.label) },
        text = {
            Column {
                Text(ShortcutStrings.pressKeys, style = MaterialTheme.typography.bodyMedium)
                Box(
                    modifier = Modifier
                        .padding(vertical = 12.dp)
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                        .clickable { runCatching { focus.requestFocus() } }
                        .focusRequester(focus)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            val pressed = comboOf(event) ?: return@onPreviewKeyEvent false
                            combo = pressed
                            true
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(combo ?: "…", style = MaterialTheme.typography.titleMedium)
                }
                val chosen = combo
                val owner = chosen?.let(::customCommandFor)?.takeIf { it != command }
                val note = when {
                    owner != null -> ShortcutStrings.assignedTo(owner.label)
                    chosen != null && chosen !in builtInShortcutsOf(command) -> builtInShortcutName(chosen)?.let(ShortcutStrings::builtIn)
                    else -> null
                }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                Text(
                    ShortcutStrings.rule,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = combo != null, onClick = { combo?.let(onAssign) }) { Text(ShortcutStrings.assign) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Strings.cancel) } }
    )
}
