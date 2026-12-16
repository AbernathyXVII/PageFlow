package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.platform.withEmojiFont
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.i18n.TaskStrings
import com.gabriele.notionlocal.ui.theme.DarkBackground
import com.gabriele.notionlocal.ui.theme.NotionGray400
import com.gabriele.notionlocal.ui.theme.NotionWhite
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Quanto resta dov'era una casella appena spuntata (o tolta), prima di passare nell'altra scheda. */
const val TASK_LINGER_MS = 3_000L

/**
 * **Il Task Center** (dal 16/12/2026, chiesto dall'utente): le caselle da spuntare di tutte le pagine del Workspace
 * aperto, a gruppi per pagina (vedi `PageRepository.observeTasks`), in due schede, "To do" e "Done". Spuntata qui,
 * una casella cambia anche nella pagina; resta barrata dov'è per [TASK_LINGER_MS], così uno sbaglio si toglie
 * subito, e poi passa nell'altra scheda. Il testo apre la pagina su quella riga, il nome della pagina la apre e
 * basta. Nelle pagine bloccate (Lock page) le caselle si vedono ma non si spuntano.
 */
@Composable
fun TasksScreen(repository: PageRepository, onBack: () -> Unit, onOpenPage: (page: PageEntity, blockId: String?) -> Unit) {
    var showDone by rememberSaveable { mutableStateOf(false) }
    val pages by remember(repository) { repository.observeTasks() }.collectAsStateWithLifecycle(null)
    // Le caselle appena toccate, con la scheda in cui restano finché non scade il loro tempo (true = "Done").
    val held = remember { mutableStateMapOf<String, Boolean>() }
    val timers = remember { HashMap<String, Job>() }
    val scope = rememberCoroutineScope()
    fun toggle(task: PageRepository.TaskItem) {
        if (task.blockId !in held) held[task.blockId] = task.checked
        timers.remove(task.blockId)?.cancel()
        scope.launch { repository.setTaskChecked(task.blockId, !task.checked) }
        timers[task.blockId] = scope.launch {
            delay(TASK_LINGER_MS)
            held.remove(task.blockId)
            timers.remove(task.blockId)
        }
    }
    val groups = pages.orEmpty().mapNotNull { group ->
        group.tasks.filter { (held[it.blockId] ?: it.checked) == showDone }.takeIf { it.isNotEmpty() }?.let { group.page to it }
    }

    Scaffold(
        topBar = { WorkspaceTopBar(title = TaskStrings.tasks, onBack = onBack) },
        containerColor = DarkBackground
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LibraryTabChip(Icons.Outlined.CheckBoxOutlineBlank, TaskStrings.toDo, !showDone) { showDone = false }
                LibraryTabChip(Icons.Outlined.CheckBox, TaskStrings.done, showDone) { showDone = true }
            }
            when {
                // Finché non si sa, niente: non deve lampeggiare "Nothing to do".
                pages == null -> Unit
                groups.isEmpty() -> Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (showDone) TaskStrings.nothingDone else TaskStrings.nothingToDo,
                        color = NotionGray400,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center
                    )
                }
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    groups.forEach { (page, tasks) ->
                        item(key = "page:${page.id}") { TaskPageTitle(page) { onOpenPage(page, null) } }
                        items(tasks, key = { it.blockId }) { task ->
                            TaskRow(
                                task = task,
                                enabled = !page.isLocked,
                                onToggle = { toggle(task) },
                                onOpen = { onOpenPage(page, task.blockId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Il nome della pagina sopra le sue caselle, con la sua icona: cliccato, la apre. */
@Composable
private fun TaskPageTitle(page: PageEntity, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PageIconView(emoji = page.icon, iconImage = page.iconImage, isDatabase = page.isDatabase, size = 18.dp, iconSymbol = page.iconSymbol)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            page.title.ifBlank { Strings.untitled }.withEmojiFont(),
            color = NotionWhite,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Una casella: il quadratino la spunta, il testo apre la pagina su di lei. */
@Composable
private fun TaskRow(task: PageRepository.TaskItem, enabled: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(start = 36.dp, end = 16.dp)) {
        CheckboxMark(checked = task.checked, onToggle = onToggle, enabled = enabled)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            task.text.withEmojiFont(),
            color = if (task.checked) NotionGray400 else NotionWhite,
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = if (task.checked) TextDecoration.LineThrough else null,
            modifier = Modifier.weight(1f).clickable(onClick = onOpen).padding(vertical = 1.dp)
        )
    }
}
