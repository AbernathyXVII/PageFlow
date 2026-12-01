package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.entity.NAME_COLUMN_KEY
import com.gabriele.notionlocal.data.repository.PageRepository.MoveExclusions
import com.gabriele.notionlocal.data.repository.copySourceOptions
import com.gabriele.notionlocal.ui.i18n.DbStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.viewmodel.DatabaseViewModel
import com.gabriele.notionlocal.viewmodel.LinkSetup
import com.gabriele.notionlocal.viewmodel.ViewModelFactory

/**
 * **"Link to"** (dal 01/12/2026, chiesto dall'utente, come "Move to" ma la pagina resta dov'è): si sceglie il
 * database, poi da quale proprietà di qua prende il valore ogni proprietà della copia. Vedi `LinkedCopies.kt`.
 * [onLinked] riceve quante copie sono nate e il nome del database.
 */
@Composable
fun LinkToFlow(
    rowIds: List<String>,
    sourceId: String,
    factory: ViewModelFactory,
    viewModel: DatabaseViewModel,
    onDismiss: () -> Unit,
    onLinked: (Int, String) -> Unit
) {
    var setup by remember { mutableStateOf<LinkSetup?>(null) }
    val chosen = setup
    if (chosen == null) {
        DestinationPickerSheet(
            factory = factory,
            title = DbStrings.linkTo,
            hint = DbStrings.linkToHint,
            viewModelKey = "link-to",
            onDismiss = onDismiss,
            onPick = { node -> node.pageId?.let { id -> viewModel.loadLinkSetup(id) { setup = it } } },
            excluded = MoveExclusions(setOf(sourceId), emptySet()),
            pickDatabases = true,
            allowSimpleDatabases = true
        )
    } else {
        LinkPropertiesDialog(
            setup = chosen,
            onBack = { setup = null },
            onConfirm = { map ->
                val name = chosen.target.title.ifBlank { Strings.untitled }
                viewModel.linkRowsTo(rowIds, chosen, map, chosen.sourceTitle.ifBlank { Strings.untitled }) { made -> onLinked(made, name) }
                onDismiss()
            }
        )
    }
}

/** Le proprietà della copia, ognuna con la proprietà di qua da cui prende il valore ("—" = nessuna). */
@Composable
private fun LinkPropertiesDialog(setup: LinkSetup, onBack: () -> Unit, onConfirm: (Map<String, String>) -> Unit) {
    var map by remember(setup) { mutableStateOf(setup.map) }
    val sourceNames = setup.sourceColumns.associate { it.id to DbStrings.columnName(it.name) } + (NAME_COLUMN_KEY to DbStrings.name)
    FitAlertDialog(
        onDismissRequest = onBack,
        // Le proprietà possono essere tante: si scorre, e la finestra non chiede quanto è larga.
        fitContent = false,
        title = { Text(DbStrings.linkToTitle(setup.target.title.ifBlank { Strings.untitled })) },
        text = {
            Column(modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(
                    DbStrings.linkPropertiesHint(setup.sourceTitle.ifBlank { Strings.untitled }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.size(8.dp))
                val targets = listOf(NAME_COLUMN_KEY to (setup.target.nameColumnTitle ?: DbStrings.name)) +
                    setup.targetColumns.map { it.id to DbStrings.columnName(it.name) }
                targets.forEach { (key, label) ->
                    val column = setup.targetColumns.firstOrNull { it.id == key }
                    val options = copySourceOptions(column, setup.sourceColumns)
                    LinkPropertyRow(
                        label = label,
                        chosen = map[key]?.let { sourceNames[it] } ?: "—",
                        options = listOf<String?>(null) + options,
                        optionName = { it?.let { id -> sourceNames[id] } ?: "—" },
                        onChoose = { picked -> map = if (picked == null) map - key else map + (key to picked) }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(map) }) { Text(DbStrings.link) } },
        dismissButton = { TextButton(onClick = onBack) { Text(Strings.back) } }
    )
}

@Composable
private fun LinkPropertyRow(
    label: String,
    chosen: String,
    options: List<String?>,
    optionName: (String?) -> String,
    onChoose: (String?) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("←", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
        Box(modifier = Modifier.weight(1f)) {
            TextButton(onClick = { open = true }) {
                Text(chosen, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(optionName(option)) }, onClick = {
                        open = false
                        onChoose(option)
                    })
                }
            }
        }
    }
}
