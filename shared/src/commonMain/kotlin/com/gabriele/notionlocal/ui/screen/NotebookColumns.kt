package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.format.Formats
import com.gabriele.notionlocal.ui.i18n.NotebookStrings
import com.gabriele.notionlocal.ui.navigation.SidebarResizeHandle
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.theme.DarkBackground
import com.gabriele.notionlocal.ui.theme.DarkSurfaceVariant
import com.gabriele.notionlocal.ui.theme.NotionGray400
import com.gabriele.notionlocal.ui.theme.NotionWhite
import com.gabriele.notionlocal.viewmodel.NotebookSectionViewModel
import com.gabriele.notionlocal.viewmodel.NotebooksViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlin.math.roundToInt

/**
 * **I quaderni come in OneNote, sul PC** (dal 07/12/2026, chiesto dall'utente): accanto alla barra laterale la
 * colonna dei quaderni, quella delle sezioni del quaderno scelto, quella delle pagine della sezione, e a destra
 * la pagina aperta. Quaderno e sezione sono quelli della schermata ([notebookId] o [sectionId]: sceglierne un
 * altro la cambia, così anche la barra laterale li segna); la pagina si sceglie qui, all'inizio la prima.
 * Sul telefono tre colonne non ci stanno: lì restano `NotebookScreen` e `NotebookSectionScreen`.
 */
@Composable
fun NotebookColumnsScreen(
    notebookId: String?,
    sectionId: String?,
    factory: ViewModelFactory,
    onBack: () -> Unit,
    onOpenSidebar: () -> Unit,
    onOpenNotebook: (String) -> Unit,
    onOpenSection: (String) -> Unit,
    /** La pagina a destra: l'editor, coi suoi collegamenti verso il resto dell'app. */
    page: @Composable (pageId: String) -> Unit,
    notebooksViewModel: NotebooksViewModel = viewModel(factory = factory),
    sectionViewModel: NotebookSectionViewModel = viewModel(factory = factory)
) {
    val notebooks by notebooksViewModel.notebooks.collectAsStateWithLifecycle()
    val sections by notebooksViewModel.sections.collectAsStateWithLifecycle()
    val context = LocalPlatformContext.current
    val store = remember(context) { PageImageStore(context) }
    val menus = remember { NotebookMenus() }
    val notebook = notebookId ?: sections.firstOrNull { it.id == sectionId }?.notebookId
    val rows = flattenSections(sections.filter { it.notebookId == notebook })
    // Aperto un quaderno, la sua prima sezione.
    val section = sectionId ?: rows.firstOrNull { !it.section.isGroup }?.section?.id
    LaunchedEffect(section) { section?.let(sectionViewModel::load) }
    val loaded by sectionViewModel.section.collectAsStateWithLifecycle()
    // Le pagine della sezione di prima non valgono mentre arrivano quelle nuove.
    val pages = sectionViewModel.pages.collectAsStateWithLifecycle().value.takeIf { loaded?.id == section }.orEmpty()
    var chosenPage by rememberSaveable(section) { mutableStateOf<String?>(null) }
    val shownPage = chosenPage?.takeIf { id -> pages.any { it.id == id } } ?: pages.firstOrNull()?.id
    var pageMenuFor by remember { mutableStateOf<PageEntity?>(null) }
    // Quaderni, sezioni e pagine: larghe quanto le si è lasciate l'ultima volta su questo PC.
    var widths by remember { mutableStateOf(AppSettings.notebookColumnWidths.map { it.toFloat() }) }
    val edge: @Composable (Int) -> Unit = { i ->
        SidebarResizeHandle(
            onDrag = { delta ->
                widths = widths.toMutableList().also {
                    it[i] = (it[i] + delta).coerceIn(AppSettings.NOTEBOOK_COLUMN_MIN_WIDTH.toFloat(), AppSettings.NOTEBOOK_COLUMN_MAX_WIDTH.toFloat())
                }
            },
            onDragStopped = { AppSettings.notebookColumnWidths = widths.map { it.roundToInt() } }
        )
    }

    Row(Modifier.fillMaxSize().background(DarkBackground)) {
        // 1. I quaderni, con indietro e ☰ in cima come nelle pagine.
        Column(Modifier.width(widths[0].dp).fillMaxHeight()) {
            PageCornerBar(onBack = onBack, onOpenSidebar = onOpenSidebar)
            ColumnTitle(NotebookStrings.notebooks)
            LazyColumn(Modifier.weight(1f)) {
                items(notebooks, key = { it.id }) { item ->
                    ColumnLine(
                        selected = item.id == notebook,
                        onClick = { onOpenNotebook(item.id) },
                        onMenu = { menus.sheet = NotebookMenuTarget.OfNotebook(item) }
                    ) {
                        NotebookIcon(item, store, size = 20.dp)
                        Spacer(Modifier.width(10.dp))
                        LineText(item.title.ifBlank { Strings.untitled }, Modifier.weight(1f, fill = false))
                    }
                }
                item(key = "new") { AddLine(NotebookStrings.newNotebook) { menus.dialog = NotebookDialog.NewNotebook } }
            }
        }
        edge(0)
        // 2. Le sezioni del quaderno scelto, coi gruppi che si aprono e si chiudono.
        Column(Modifier.width(widths[1].dp).fillMaxHeight()) {
            Spacer(Modifier.height(PageCornerBarHeight))
            ColumnTitle(NotebookStrings.sections)
            LazyColumn(Modifier.weight(1f)) {
                items(rows, key = { it.section.id }) { row ->
                    val item = row.section
                    ColumnLine(
                        selected = item.id == section,
                        indent = SECTION_INDENT * (row.depth - 1),
                        onClick = { if (item.isGroup) notebooksViewModel.toggleGroup(item) else onOpenSection(item.id) },
                        onMenu = { menus.sheet = NotebookMenuTarget.OfSection(item) }
                    ) {
                        if (item.isGroup) {
                            Icon(
                                if (item.isExpanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                                contentDescription = if (item.isExpanded) Strings.collapse else Strings.expand,
                                tint = NotionGray400,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            SectionTab(item.color, height = 16.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        LineText(item.title.ifBlank { Strings.untitled }, Modifier.weight(1f, fill = false))
                        if (item.isProtected) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = NotionGray400, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                if (notebook != null) {
                    item(key = "new") {
                        AddLine(NotebookStrings.newSection) { menus.dialog = NotebookDialog.NewSection(notebook, parentId = null, isGroup = false) }
                    }
                }
            }
        }
        edge(1)
        // 3 e 4. Le pagine della sezione e la pagina aperta, dietro la password della sezione se ce l'ha.
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (section != null) {
                LockGate(section, factory.pageRepository, fullScreen = false, lockedTitle = NotebookStrings.lockedSection) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.width(widths[2].dp).fillMaxHeight()) {
                            Spacer(Modifier.height(PageCornerBarHeight))
                            ColumnTitle(NotebookStrings.pages)
                            AddPageButton { sectionViewModel.addPage { id -> chosenPage = id } }
                            LazyColumn(Modifier.weight(1f)) {
                                if (pages.isEmpty()) {
                                    item(key = "empty") {
                                        Text(
                                            NotebookStrings.noPages,
                                            color = NotionGray400,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                items(pages, key = { it.id }) { item ->
                                    ColumnLine(
                                        selected = item.id == shownPage,
                                        onClick = { chosenPage = item.id },
                                        onMenu = { pageMenuFor = item }
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            LineText(
                                                item.title.ifBlank { NotebookStrings.untitledPage },
                                                color = if (item.title.isBlank()) NotionGray400 else NotionWhite
                                            )
                                            Text(Formats.date(item.createdAt), color = NotionGray400, style = MaterialTheme.typography.labelSmall)
                                        }
                                        if (item.isProtected) {
                                            Icon(Icons.Filled.Lock, contentDescription = null, tint = NotionGray400, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                        edge(2)
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            shownPage?.let { id -> PagePane(id) { page(id) } }
                        }
                    }
                }
            }
        }
    }

    NotebookPageMenu(pageMenuFor, sectionViewModel) { pageMenuFor = null }
    NotebookMenuHost(
        menus = menus,
        viewModel = notebooksViewModel,
        store = store,
        sections = sections,
        onOpenSection = onOpenSection,
        onSectionDeleted = { if (it == section) onBack() },
        onNotebookDeleted = { if (it == notebook) onBack() }
    )
}

/** La pagina a destra: ViewModel tutti suoi (cambiata pagina se ne vanno), il suo lucchetto, e niente indietro (sta a sinistra). */
@Composable
private fun PagePane(pageId: String, content: @Composable () -> Unit) {
    key(pageId) {
        val owner = remember { PaneStoreOwner() }
        DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides owner,
            // Al posto di indietro, ☰ e percorso: niente, ci sono già nella colonna dei quaderni.
            com.gabriele.notionlocal.ui.navigation.LocalPeekControls provides {}
        ) {
            content()
        }
    }
}

private class PaneStoreOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

private val SECTION_INDENT = 14.dp

@Composable
private fun ColumnTitle(text: String) {
    Text(
        text,
        color = NotionGray400,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
    )
}

/** Una riga di una colonna: scelta, col fondo grigio; il clic destro apre il suo menu. */
@Composable
private fun ColumnLine(
    selected: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    indent: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .then(if (selected) Modifier.background(DarkSurfaceVariant) else Modifier)
            .onRightClick(onMenu)
            .clickable(onClick = onClick)
            .padding(start = 10.dp + indent, end = 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun LineText(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = NotionWhite) {
    Text(text, color = color, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/** "+ New notebook", "+ New section" in fondo alla colonna. */
@Composable
private fun AddLine(label: String, onClick: () -> Unit) {
    ColumnLine(selected = false, onClick = onClick, onMenu = onClick) {
        Icon(Icons.Filled.Add, contentDescription = null, tint = NotionGray400, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = NotionGray400, style = MaterialTheme.typography.bodyMedium)
    }
}

/** "Add page", in cima alla colonna delle pagine come in OneNote. */
@Composable
private fun AddPageButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, NotionGray400.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .background(DarkSurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Filled.EditNote, contentDescription = null, tint = NotionWhite, modifier = Modifier.size(18.dp))
        Text(NotebookStrings.addPage, color = NotionWhite, style = MaterialTheme.typography.bodyMedium)
    }
}
