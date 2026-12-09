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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.PageParagraph
import com.gabriele.notionlocal.ui.i18n.DbStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.theme.DarkSheet
import com.gabriele.notionlocal.viewmodel.DatabaseViewModel

/*
 * **I template delle righe di un database** (dal 01/12/2026, chiesto dall'utente come su Notion): una riga già
 * scritta (nome, proprietà e, se il database ha le pagine, il contenuto) da cui nascono quelle nuove. "Set as
 * default" lo dà a ogni "New page"; gli altri si scelgono dalla freccia accanto. Un template è una pagina
 * `isTemplate` con `PageParagraph.rowTemplateOf`; vedi `DatabaseViewModel.addRow`.
 */

/** Le proprietà che hanno un valore loro: le altre si calcolano o non ne hanno. */
private val TEMPLATE_SKIPS = setOf(
    ColumnType.ROLLUP, ColumnType.FORMULA, ColumnType.BUTTON, ColumnType.CREATED_TIME, ColumnType.LAST_EDITED_TIME
)

/** L'elenco dei template, con "New template", e la scheda di uno. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RowTemplatesSheet(
    viewModel: DatabaseViewModel,
    columns: List<DatabaseColumnEntity>,
    defaultTemplateId: String?,
    simple: Boolean,
    /** Il template da aprire subito (uno appena creato), o null per l'elenco. */
    initialTemplate: String?,
    /**
     * In una vista che non è quella del database, il template di sempre scelto lì (`PageParagraph.viewRowTemplate`:
     * un id, "" per la pagina vuota, null per quello del database) e come cambiarlo; null nel database stesso.
     */
    viewChoice: Pair<String?, (String?) -> Unit>? = null,
    /** "Edit content": apre la pagina del template. */
    onOpenContent: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val templates by viewModel.rowTemplates.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(initialTemplate) }
    NoteBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DarkSheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (editing != null) {
                    IconButton(onClick = { editing = null }) {
                        Icon(Icons.Filled.KeyboardArrowLeft, contentDescription = Strings.back)
                    }
                }
                Text(
                    if (editing != null) DbStrings.editTemplate else DbStrings.templates,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.size(12.dp))
            val id = editing
            if (id == null) {
                SheetGroup {
                    templates.forEach { template ->
                        SettingsRow(
                            icon = Icons.Outlined.Description,
                            label = template.title.ifBlank { Strings.untitled },
                            value = if (template.id == defaultTemplateId) DbStrings.defaultTemplate else null,
                            onClick = { editing = template.id }
                        )
                        HorizontalDivider()
                    }
                    SettingsRow(
                        icon = Icons.Filled.Add,
                        label = DbStrings.newTemplate,
                        value = null,
                        onClick = { viewModel.createRowTemplate("") { editing = it } }
                    )
                }
                viewChoice?.let { (choice, onChoice) ->
                    Spacer(modifier = Modifier.size(8.dp))
                    var open by remember { mutableStateOf(false) }
                    SheetGroup {
                        Box {
                            SettingsRow(
                                icon = Icons.Filled.Star,
                                label = DbStrings.viewDefaultTemplate,
                                value = when (choice) {
                                    null -> DbStrings.likeAllViews
                                    "" -> if (simple) DbStrings.emptyRow else DbStrings.emptyPage
                                    else -> templates.firstOrNull { it.id == choice }?.title?.ifBlank { Strings.untitled } ?: DbStrings.likeAllViews
                                },
                                onClick = { open = true }
                            )
                            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                val options = listOf<Pair<String?, String>>(null to DbStrings.likeAllViews) +
                                    templates.map { it.id to it.title.ifBlank { Strings.untitled } } +
                                    ("" to if (simple) DbStrings.emptyRow else DbStrings.emptyPage)
                                options.forEach { (id, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label, fontWeight = if (id == choice) FontWeight.Bold else null) },
                                        onClick = { open = false; onChoice(id) }
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    DbStrings.templatesHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // Appena creato, arriva un attimo dopo.
                templates.firstOrNull { it.id == id }?.let { template ->
                    TemplateEditor(
                        template = template,
                        viewModel = viewModel,
                        columns = columns.filter { it.type !in TEMPLATE_SKIPS },
                        isDefault = template.id == defaultTemplateId,
                        simple = simple,
                        onOpenContent = onOpenContent,
                        onDeleted = { editing = null }
                    )
                }
            }
            Spacer(modifier = Modifier.size(16.dp))
        }
    }
}

/** Il nome, le proprietà come nella scheda di una riga, il contenuto, "Set as default" e "Delete". */
@Composable
private fun TemplateEditor(
    template: PageEntity,
    viewModel: DatabaseViewModel,
    columns: List<DatabaseColumnEntity>,
    isDefault: Boolean,
    simple: Boolean,
    onOpenContent: (String) -> Unit,
    onDeleted: () -> Unit
) {
    // Una riga finta, per disegnare le proprietà come quelle di una riga vera: i valori sono del template.
    val row = remember(template.id) { DatabaseRowEntity(id = template.id, pageId = template.id, title = template.title) }
    val cells = PageParagraph.parse(template.paragraphJson).rowTemplateCells.orEmpty()
    SimpleRowNameField(row = row, editable = true, onTitleChange = { viewModel.renameRowTemplate(template.id, it) })
    Spacer(modifier = Modifier.size(8.dp))
    RowPropertiesList(
        row = row,
        columns = columns,
        cellValues = cells.mapKeys { (columnId, _) -> template.id to columnId },
        onSetCellValue = { column, value -> viewModel.setRowTemplateCell(template.id, column.id, value) },
        onAddOption = { column, label -> viewModel.addSelectOption(column.id, label) },
        onRenameOption = { columnId, old, new -> viewModel.renameSelectOption(columnId, old, new) },
        onSetOptionColor = { columnId, label, hex -> viewModel.setSelectOptionColor(columnId, label, hex) },
        onDeleteOption = { columnId, label -> viewModel.deleteSelectOption(columnId, label) },
        onMoveOptions = { columnId, labels -> viewModel.moveSelectOptions(columnId, labels) },
        onSetOptionSecondColor = { columnId, label, hex, line -> viewModel.setSelectOptionSecondColor(columnId, label, hex, line) }
    )
    Spacer(modifier = Modifier.size(12.dp))
    SheetGroup {
        // Un database semplice non ha le pagine delle righe: il template è solo nome e proprietà.
        if (!simple) {
            SheetAction(Icons.Filled.Edit, DbStrings.editTemplateContent) { onOpenContent(template.id) }
            HorizontalDivider()
        }
        SettingsToggleRow(
            icon = Icons.Filled.Star,
            label = DbStrings.setAsDefault,
            checked = isDefault,
            onCheckedChange = { viewModel.setDefaultRowTemplate(if (it) template.id else null) }
        )
        HorizontalDivider()
        SheetAction(Icons.Filled.Delete, Strings.delete, isDestructive = true) {
            viewModel.deleteRowTemplate(template.id)
            onDeleted()
        }
    }
}

/**
 * La freccia accanto a "New page": i template (quello predefinito con la stella), la pagina vuota, "New template"
 * e "Templates" per cambiarli.
 */
@Composable
internal fun NewRowTemplateArrow(
    templates: List<PageEntity>,
    defaultTemplateId: String?,
    simple: Boolean,
    /** Una riga nuova col template scelto (null: vuota). */
    onAdd: (String?) -> Unit,
    onNewTemplate: () -> Unit,
    onOpenTemplates: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.ArrowDropDown, contentDescription = DbStrings.chooseTemplate, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            templates.forEach { template ->
                DropdownMenuItem(
                    text = { Text(template.title.ifBlank { Strings.untitled }) },
                    leadingIcon = {
                        Icon(if (template.id == defaultTemplateId) Icons.Filled.Star else Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    onClick = { open = false; onAdd(template.id) }
                )
            }
            DropdownMenuItem(
                text = { Text(if (simple) DbStrings.emptyRow else DbStrings.emptyPage) },
                leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = { open = false; onAdd(null) }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(DbStrings.newTemplate) },
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = { open = false; onNewTemplate() }
            )
            if (templates.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text(DbStrings.templates) },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { open = false; onOpenTemplates() }
                )
            }
        }
    }
}
