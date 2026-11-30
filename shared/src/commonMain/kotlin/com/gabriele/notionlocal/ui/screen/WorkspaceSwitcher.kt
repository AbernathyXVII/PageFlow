package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.theme.NotionGray400
import kotlinx.coroutines.launch

/**
 * **Il Workspace in cima alla barra laterale** (dal 24/11/2026, chiesto dall'utente come in Notion): la
 * sua icona e il suo nome, cioè quelli della sua pagina principale; un clic apre l'elenco per passare a un
 * altro (spuntato quello aperto) o crearne uno nuovo, col suo nome. [onSwitch] riceve la pagina principale
 * del Workspace scelto. Il nome e l'icona si cambiano dalla pagina principale, come per le altre pagine.
 */
@Composable
fun WorkspaceSwitcher(repository: PageRepository, onSwitch: (String) -> Unit) {
    val home = AppSettings.homePageId
    val current by remember(home) { repository.observePage(home) }.collectAsStateWithLifecycle(null)
    var open by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(emptyList<PageEntity>()) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(open) { if (open) list = repository.workspaces() }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { open = true }
                .semantics { contentDescription = Strings.switchWorkspace }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            current?.let { PageIconView(emoji = it.icon, iconImage = it.iconImage, isDatabase = false, size = 22.dp, iconSymbol = it.iconSymbol) }
            Spacer(modifier = Modifier.size(10.dp))
            Text(
                text = current?.title?.ifBlank { Strings.untitled }.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Filled.UnfoldMore, contentDescription = null, tint = NotionGray400, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            list.forEach { workspace ->
                DropdownMenuItem(
                    text = { Text(workspace.title.ifBlank { Strings.untitled }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        PageIconView(emoji = workspace.icon, iconImage = workspace.iconImage, isDatabase = false, size = 20.dp, iconSymbol = workspace.iconSymbol)
                    },
                    trailingIcon = if (workspace.id == home) {
                        { Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        if (workspace.id != home) onSwitch(workspace.id)
                    }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(Strings.newWorkspace) },
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                onClick = {
                    open = false
                    creating = true
                }
            )
            // **Rinominare ed eliminare quello aperto** (dal 30/11/2026, chiesto dall'utente). Quello di sempre non
            // si elimina: è dove finisce il cestino degli altri.
            DropdownMenuItem(
                text = { Text(Strings.renameWorkspace) },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = {
                    open = false
                    renaming = true
                }
            )
            if (home != PageEntity.ROOT_PAGE_ID) {
                DropdownMenuItem(
                    text = { Text(Strings.deleteWorkspace, color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        open = false
                        deleting = true
                    }
                )
            }
        }
    }
    if (creating) {
        WorkspaceNameDialog(
            title = Strings.newWorkspace,
            initial = "",
            confirm = Strings.create,
            onDismiss = { creating = false },
            onDone = { name ->
                creating = false
                scope.launch { onSwitch(repository.createWorkspace(name)) }
            }
        )
    }
    if (renaming) {
        WorkspaceNameDialog(
            title = Strings.renameWorkspace,
            initial = current?.title.orEmpty(),
            confirm = Strings.done,
            onDismiss = { renaming = false },
            onDone = { name ->
                renaming = false
                scope.launch { repository.renamePage(home, name) }
            }
        )
    }
    if (deleting) {
        val name = current?.title?.ifBlank { Strings.untitled }.orEmpty()
        val main = list.firstOrNull { it.id == PageEntity.ROOT_PAGE_ID }?.title?.ifBlank { Strings.untitled } ?: Strings.untitled
        FitAlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(Strings.deleteWorkspaceQuestion(name)) },
            text = { Text(Strings.deleteWorkspaceText(main)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    scope.launch { if (repository.deleteWorkspace(home)) onSwitch(PageEntity.ROOT_PAGE_ID) }
                }) { Text(Strings.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(Strings.cancel) } }
        )
    }
}

/** Il nome di un Workspace, nuovo o da cambiare: senza nome non si va avanti. */
@Composable
private fun WorkspaceNameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    FitAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            AutoCaps {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text(Strings.workspaceName) },
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Strings.cancel) } }
    )
}
