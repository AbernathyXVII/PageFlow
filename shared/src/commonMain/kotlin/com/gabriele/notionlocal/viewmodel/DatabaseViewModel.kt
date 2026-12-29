package com.gabriele.notionlocal.viewmodel

import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.gabriele.notionlocal.data.entity.DateRange
import com.gabriele.notionlocal.data.entity.RecurrenceEnd
import com.gabriele.notionlocal.data.entity.cellValue
import com.gabriele.notionlocal.data.entity.movedBy
import com.gabriele.notionlocal.data.entity.movedWith
import com.gabriele.notionlocal.ui.screen.hasWebTitle
import com.gabriele.notionlocal.data.entity.linkShow
import com.gabriele.notionlocal.data.entity.LinkColumnShow
import com.gabriele.notionlocal.ui.screen.coverKey
import com.gabriele.notionlocal.data.entity.withNameHidden
import com.gabriele.notionlocal.data.entity.withoutEstimate
import com.gabriele.notionlocal.data.entity.withLoadLimit
import com.gabriele.notionlocal.data.entity.titleColumnId
import com.gabriele.notionlocal.data.entity.nameColumnHidden
import com.gabriele.notionlocal.data.entity.nextOccurrenceValue
import com.gabriele.notionlocal.data.symbolField
import com.gabriele.notionlocal.data.replacedImage
import com.gabriele.notionlocal.data.imageField
import com.gabriele.notionlocal.data.iconField
import com.gabriele.notionlocal.data.chosenEmoji
import com.gabriele.notionlocal.data.RowIconRef
import com.gabriele.notionlocal.data.NaturalOrder
import com.gabriele.notionlocal.data.IconChoice
import com.gabriele.notionlocal.data.entity.NAME_COLUMN_KEY
import com.gabriele.notionlocal.data.entity.nameOrderAt
import com.gabriele.notionlocal.data.entity.tableKeys
import com.gabriele.notionlocal.data.entity.DurationUnit
import com.gabriele.notionlocal.data.entity.durationMillisOfCell
import com.gabriele.notionlocal.data.entity.minColumnWidth
import com.gabriele.notionlocal.data.entity.CellOverflow
import com.gabriele.notionlocal.data.entity.defaultColumnWidth
import com.gabriele.notionlocal.data.entity.snapColumnWidth
import com.gabriele.notionlocal.data.entity.CellSizes
import com.gabriele.notionlocal.data.entity.cellSizes
import com.gabriele.notionlocal.data.entity.withSizes
import com.gabriele.notionlocal.data.entity.clampColumnWidth
import com.gabriele.notionlocal.data.entity.encodeColumnWidths
import com.gabriele.notionlocal.data.entity.encodeFitColumns
import com.gabriele.notionlocal.data.entity.parseColumnWidths
import com.gabriele.notionlocal.data.entity.parseFitColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.LinkTitles
import com.gabriele.notionlocal.data.dao.RowCover
import com.gabriele.notionlocal.data.entity.CalendarMode
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.isTag
import com.gabriele.notionlocal.data.entity.DatabaseSnapshot
import com.gabriele.notionlocal.data.entity.sortedAsBlocks
import com.gabriele.notionlocal.data.entity.DateGroupBy
import com.gabriele.notionlocal.data.entity.RollupFormatting
import com.gabriele.notionlocal.data.entity.RollupValue
import com.gabriele.notionlocal.data.entity.computeRollups
import com.gabriele.notionlocal.data.entity.relationConfig
import com.gabriele.notionlocal.data.entity.relationTitles
import com.gabriele.notionlocal.data.entity.secondHopDatabases
import com.gabriele.notionlocal.data.entity.canGroup
import com.gabriele.notionlocal.data.buttons.ButtonConfig
import com.gabriele.notionlocal.data.entity.BOARD_COLUMNS_HIDE_EMPTY
import com.gabriele.notionlocal.data.entity.GroupLevel
import com.gabriele.notionlocal.data.entity.GroupOrder
import com.gabriele.notionlocal.data.entity.GroupRuleSpec
import com.gabriele.notionlocal.data.entity.boardGroupRules
import com.gabriele.notionlocal.data.entity.groupRules
import com.gabriele.notionlocal.data.entity.levelsIn
import com.gabriele.notionlocal.data.entity.tableGroupRules
import com.gabriele.notionlocal.data.entity.withGroupRules
import com.gabriele.notionlocal.data.formula.FormulaConfig
import com.gabriele.notionlocal.data.formula.FormulaEngine
import com.gabriele.notionlocal.data.formula.FormulaValue
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.ChartSettings
import com.gabriele.notionlocal.data.entity.encodeChartSettings
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.LinkLabel
import com.gabriele.notionlocal.data.entity.GALLERY_DEFAULT_PREVIEW
import com.gabriele.notionlocal.data.entity.GalleryCardPreview
import com.gabriele.notionlocal.data.entity.GalleryCardSize
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.PageParagraph
import com.gabriele.notionlocal.data.entity.inViewOrder
import com.gabriele.notionlocal.data.entity.STATUS_AS_CHECKBOX
import com.gabriele.notionlocal.data.entity.StatusGroup
import com.gabriele.notionlocal.data.entity.defaultStatusOptions
import com.gabriele.notionlocal.data.entity.labelsIn
import com.gabriele.notionlocal.data.entity.days
import com.gabriele.notionlocal.data.entity.relativeDateOf
import com.gabriele.notionlocal.data.entity.inStatusOrder
import com.gabriele.notionlocal.data.entity.statusFilterLabels
import com.gabriele.notionlocal.data.entity.statusGroupOfKey
import com.gabriele.notionlocal.ui.i18n.DbStrings
import com.gabriele.notionlocal.data.entity.MULTI_VALUE_SEPARATOR
import com.gabriele.notionlocal.data.entity.parseColorCell
import com.gabriele.notionlocal.data.entity.Calculation
import com.gabriele.notionlocal.data.entity.NumberSettings
import com.gabriele.notionlocal.data.entity.encodeViewCalculations
import com.gabriele.notionlocal.data.entity.parseViewCalculations
import com.gabriele.notionlocal.data.entity.parseCalculationAlignments
import com.gabriele.notionlocal.data.entity.parseCalculationSubRows
import com.gabriele.notionlocal.data.entity.CellAlignment
import com.gabriele.notionlocal.data.entity.withNumberSettings
import com.gabriele.notionlocal.data.security.AppLock
import com.gabriele.notionlocal.data.entity.SORT_BY_NAME
import com.gabriele.notionlocal.data.entity.SortRuleSpec
import com.gabriele.notionlocal.data.entity.SortKind
import com.gabriele.notionlocal.data.entity.sortKindOfTexts
import com.gabriele.notionlocal.data.entity.existingIn
import com.gabriele.notionlocal.data.entity.sortRules
import com.gabriele.notionlocal.data.entity.filterRules
import com.gabriele.notionlocal.data.entity.withFilterRules
import com.gabriele.notionlocal.data.entity.clampRowHeight
import com.gabriele.notionlocal.data.entity.withSortRules
import com.gabriele.notionlocal.data.entity.parseDateRange
import com.gabriele.notionlocal.data.entity.SelectOption
import com.gabriele.notionlocal.data.entity.reorderedAs
import com.gabriele.notionlocal.data.entity.TAG_COLORS
import com.gabriele.notionlocal.data.entity.TimelineZoom
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.repository.hasOwnIcon
import com.gabriele.notionlocal.data.repository.RowPreviewLine
import com.gabriele.notionlocal.data.repository.copyLink
import com.gabriele.notionlocal.data.repository.isCopyable
import com.gabriele.notionlocal.data.repository.suggestCopyMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.gabriele.notionlocal.ui.screen.linkUri
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Quante righe di testo di una pagina si leggono per l'anteprima di una
 * scheda della galleria. Più di quante ne stiano nella scheda più alta:
 * quelle in eccesso le taglia la scheda, mentre leggerne di meno la
 * lascerebbe mezza vuota su una pagina che ha testo da mostrare.
 */
private const val GALLERY_PREVIEW_MAX_LINES = 12

/**
 * Quale anteprima mostra la galleria di questo database, o null se la
 * vista scelta non è la galleria — e allora non ne serve nessuna.
 */
private fun PageEntity.galleryPreviewShown(simple: Boolean = isSimpleDatabase): GalleryCardPreview? =
    // Un database semplice non ha pagine di riga, quindi niente copertine
    // né testo da leggere: nessuna query. `simple` è quello del database
    // che ha i dati: per una vista collegata, quello di origine.
    if (databaseLayout == DatabaseLayout.GALLERY && !simple) {
        galleryCardPreview ?: GALLERY_DEFAULT_PREVIEW
    } else {
        null
    }

/**
 * Il valore di una cella ridotto a quello che serve per ordinarla: un
 * numero quando ce n'è uno, e il testo per tutto il resto.
 */
private data class SortValue(val number: Double?, val text: String) {
    val isEmpty: Boolean get() = number == null && text.isBlank()
}

/**
 * Stato di una tabella database completa: colonne, righe, e una mappa
 * rapida (rowId, columnId) -> valore per popolare le celle senza dover
 * cercare ogni volta nella lista.
 */
/**
 * La ricerca in corso dentro un database (la lente accanto a Sort), per
 * chi disegna le righe: la parola cercata, per illuminarla nei nomi, e le
 * righe trovate **per quello che hanno dentro** — nelle proprietà o nella
 * pagina — e non nel nome, che si illuminano per intero.
 */
data class RowSearch(val query: String, val foundInside: Set<String>)

/**
 * Quanto restano ferme le righe dopo che l'ultima casella spuntata si è
 * riempita, prima di andare al loro posto: vedi
 * `DatabaseViewModel.checkboxHold`. Era un secondo, "estremamente troppo"
 * per l'utente (09/10/2026).
 */
const val CHECKBOX_SETTLE_MS = 200L

/** Quanto si vede piena la casella di un evento che si ripete, prima di tornare vuota con la data dopo (vedi `DatabaseViewModel.completeRecurring`). */
const val RECURRING_CHECK_FLASH_MS = 400L

/** Quanto si aspetta a rileggere il titolo di una cella URL il cui link è cambiato: lo si sta forse ancora scrivendo. */
private const val LINK_TITLE_PAUSE_MS = 1_500L

/** I titoli che mancano: dopo quanto si leggono, e quanti siti insieme (vedi `fetchMissingLinkTitles`). */
private const val MISSING_TITLE_PAUSE_MS = 600L
private const val LINK_TITLE_FETCHES = 4

/** L'anteprima di una formula: la riga su cui si è calcolata, e il risultato. */
/**
 * **"Link to"**, scelto il database ([target]): le sue proprietà che si copiano, quelle del database di qua, e la
 * mappa di partenza (vedi `RelationConfig.linkedCopies`). [sourceTitle] è il nome del database di qua.
 */
data class LinkSetup(
    val target: PageEntity,
    val targetColumns: List<DatabaseColumnEntity>,
    val sourceColumns: List<DatabaseColumnEntity>,
    val map: Map<String, String>,
    val sourceTitle: String
)

data class FormulaPreview(val row: DatabaseRowEntity, val value: FormulaValue)

/** L'id della colonna finta con cui si prova la formula di una proprietà che non c'è ancora. */
private const val PREVIEW_COLUMN_ID = "__formula_preview__"

/** Per chi crea una riga: "il template di sempre del database, se ne ha uno" (vedi `DatabaseViewModel.addRow`). */
const val DEFAULT_TEMPLATE = "__default_template__"

/**
 * Il template di sempre di una riga nuova nata in [page] (una vista di [database], o il database stesso): quello
 * scelto per la vista ("" = la pagina vuota), altrimenti quello del database. Un template eliminato non vale.
 */
fun defaultRowTemplateOf(page: PageEntity?, database: PageEntity?, templates: List<PageEntity>): String? {
    val ids = templates.mapTo(HashSet()) { it.id }
    val inView = page?.takeIf { it.id != database?.id }?.let { PageParagraph.parse(it.paragraphJson).viewRowTemplate }
    if (inView != null && (inView.isEmpty() || inView in ids)) return inView.ifEmpty { null }
    return PageParagraph.parse(database?.paragraphJson).defaultRowTemplate?.takeIf { it in ids }
}

data class DatabaseTableState(
    val columns: List<DatabaseColumnEntity> = emptyList(),
    val rows: List<DatabaseRowEntity> = emptyList(),
    val cellValues: Map<Pair<String, String>, String> = emptyMap(),
    /** Le scritte delle celle URL al posto del link (dal 27/10/2026): vedi `DatabaseCellEntity.linkLabel`. */
    val linkLabels: Map<Pair<String, String>, LinkLabel> = emptyMap(),
    /** Null quando non si sta cercando niente. */
    val search: RowSearch? = null,
    /**
     * **I risultati delle formule** (dal 28/10/2026), (riga, colonna) →
     * valore: il numero, la data, la casella. In `cellValues` c'è il loro
     * testo; qui quello che serve per la cella e per i calcoli in fondo.
     */
    val formulas: Map<Pair<String, String>, FormulaValue> = emptyMap(),
    /** Calcolata dal database (dal 11/12/2026): uno vuoto, appena letto, è uguale a quello di partenza (vedi `DatabaseReader`). */
    val loaded: Boolean = false
) {
    /**
     * Le colonne da disegnare. `columns` resta l'elenco completo, perché
     * una proprietà nascosta continua a esistere ovunque non sia la
     * griglia: si ordina, si raggruppa e si scrive lo stesso.
     */
    val visibleColumns: List<DatabaseColumnEntity> get() = columns.filterNot { it.hidden }

    /**
     * L'ordine della tabella, da sinistra a destra, dopo aver spostato `key`
     * — una colonna, o Name con [NAME_COLUMN_KEY] (dal 29/09/2026) — di un
     * posto a sinistra (`delta` -1) o a destra (+1), oltre la vicina. Null
     * se da quella parte non c'è niente. `nameOrder` è dove sta Name adesso
     * (vedi `namePosition`).
     *
     * La vicina si cerca **fra quelle che si vedono**: nella tabella è la
     * colonna accanto, e scambiarsi con una nascosta in mezzo non
     * sposterebbe niente di visibile. Name si vede sempre. Una colonna
     * nascosta invece si muove fra tutte, perché fra le visibili non c'è.
     */
    fun orderAfterMove(key: String, delta: Int, nameOrder: Int, nameHidden: Boolean = false): List<String>? {
        val keys = tableKeys(columns, nameOrder).toMutableList()
        if (key !in keys) return null
        // Name nascosta (vedi `TitleColumn.kt`) è come una proprietà nascosta.
        val hidden = columns.filter { it.hidden }.map { it.id }.toSet() + if (nameHidden) setOf(NAME_COLUMN_KEY) else emptySet()
        val lane = if (key in hidden) keys else keys.filterNot { it in hidden }
        val neighbour = lane.getOrNull(lane.indexOf(key) + delta) ?: return null
        keys.remove(key)
        val at = keys.indexOf(neighbour)
        keys.add(if (delta < 0) at else at + 1, key)
        return keys
    }
}

/**
 * L'ordine [keys] con le chiavi di [shown] rimesse, nell'ordine di [shown],
 * nei posti che occupavano (le altre, le nascoste, non si muovono); null se
 * [shown] non sono proprio quelle di [keys]. Vedi `reorderShownColumns`.
 */
fun orderWithShown(keys: List<String>, shown: List<String>): List<String>? {
    val slots = keys.filter { it in shown }
    if (slots.size != shown.size || slots.toSet() != shown.toSet()) return null
    val next = shown.iterator()
    return keys.map { if (it in shown) next.next() else it }
}

/** Le proprietà in cui cerca la lente: quelle il cui valore salvato è il testo che si legge. */
private val SEARCHABLE_COLUMN_TYPES = setOf(
    ColumnType.TEXT,
    ColumnType.COLOR,
    ColumnType.NUMBER,
    ColumnType.SELECT,
    ColumnType.STATUS,
    ColumnType.MULTI_SELECT,
    ColumnType.PEOPLE,
    ColumnType.URL,
    ColumnType.EMAIL,
    ColumnType.PHONE,
    // Dal 21/10/2026: di una Relation si cercano i nomi delle righe collegate,
    // di un Rollup il testo che mostra.
    ColumnType.RELATION,
    ColumnType.ROLLUP,
    // Dal 28/10/2026: di una formula il risultato, come si legge.
    ColumnType.FORMULA
)

/**
 * **La ricerca**: restano le righe in cui la parola c'è — nel nome,
 * nel valore di una proprietà scritta (testo, numero, selezione,
 * collegamento, email, telefono), o dentro la loro pagina. Come su
 * Notion, le altre spariscono finché si cerca. Maiuscole e minuscole
 * non contano.
 *
 * Date, caselle e date automatiche non si cercano: il loro valore
 * salvato ("2026-09-24", "true") non è quello che si legge sullo
 * schermo, e "true" troverebbe ogni casella spuntata.
 */
fun searchRows(
    rows: List<DatabaseRowEntity>,
    columns: List<DatabaseColumnEntity>,
    cellValues: Map<Pair<String, String>, String>,
    query: String,
    index: Map<String, String>,
    /**
     * Le righe create mentre si cerca: restano, anche se la parola non ce
     * l'hanno. Una riga nuova è vuota, e sparendo subito sembrerebbe che
     * "Nuova pagina" non abbia fatto niente.
     */
    addedWhileSearching: Set<String> = emptySet(),
    /** I database collegati dalle Relation, per i nomi delle righe collegate. */
    related: Map<String, DatabaseSnapshot> = emptyMap(),
    /** Le scritte delle celle URL (dal 27/10/2026): si cerca anche quello che si vede. */
    linkLabels: Map<Pair<String, String>, LinkLabel> = emptyMap()
): Pair<List<DatabaseRowEntity>, RowSearch?> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return rows to null
    val searchable = columns.filter { it.type in SEARCHABLE_COLUMN_TYPES }
    val foundInside = mutableSetOf<String>()
    val kept = rows.filter { row ->
        if (row.id in addedWhileSearching) return@filter true
        if (row.title.contains(wanted, ignoreCase = true)) return@filter true
        val inProperty = searchable.any { column ->
            val raw = cellValues[row.id to column.id].orEmpty()
            // Di una cella colorata si cerca il testo, non il codice del colore.
            val readable = when (column.type) {
                ColumnType.COLOR -> parseColorCell(raw).text
                ColumnType.RELATION -> relationTitles(raw, column.relationConfig()?.let { related[it.database] }).joinToString(" ")
                ColumnType.URL -> linkLabels[row.id to column.id]?.let { raw + " " + it.text } ?: raw
                else -> raw
            }
            readable.replace(MULTI_VALUE_SEPARATOR, " ").contains(wanted, ignoreCase = true)
        }
        val inPage = index[row.id]?.contains(wanted, ignoreCase = true) == true
        (inProperty || inPage).also { found -> if (found) foundInside += row.id }
    }
    return kept to RowSearch(wanted, foundInside)
}

/** Le proprietà nascoste di una vista collegata (vedi `PageEntity.viewHiddenColumnIds`). */
fun PageEntity.viewHiddenColumns(): Set<String> =
    viewHiddenColumnIds.orEmpty().split(",").filter { it.isNotBlank() }.toSet()

class DatabaseViewModel(
    private val repository: DatabaseRepository,
    private val pageRepository: PageRepository
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }

    private var currentPageId: String? = null

    private val _tableState = MutableStateFlow(DatabaseTableState())
    val tableState: StateFlow<DatabaseTableState> = _tableState

    // La pagina che contiene la tabella: serve per mostrarne (e
    // cambiarne) il nome. Senza, ogni database resterebbe "Untitled" per
    // sempre, perché questa schermata è l'unico posto da cui lo si
    // raggiunge.
    private val _page = MutableStateFlow<PageEntity?>(null)
    val page: StateFlow<PageEntity?> = _page

    // **Vista collegata** (`PageEntity.sourceDatabaseId`): `_page` è la
    // vista, con le sue impostazioni; righe, colonne e celle stanno nel
    // database di origine, che si segue qui. Per un database vero le due
    // cose coincidono.
    private class SourceRead(val page: PageEntity?)
    private val _source = MutableStateFlow<SourceRead?>(null)

    /** La pagina che ha i dati: l'origine per una vista collegata, la pagina stessa per un database. */
    private val _dataPage = MutableStateFlow<PageEntity?>(null)
    val dataPage: StateFlow<PageEntity?> = _dataPage

    // --- "Page link" (dal 29/09/2026) ---

    private val _linkedPages = MutableStateFlow<Map<String, PageEntity>>(emptyMap())

    /** Le pagine collegate dalle celle "Page link", per id: il titolo e l'icona di adesso. */
    val linkedPages: StateFlow<Map<String, PageEntity>> = _linkedPages

    // --- "Relation" e "Rollup" (dal 21/10/2026): vedi `Relations.kt` ---

    private val _related = MutableStateFlow<Map<String, DatabaseSnapshot>>(emptyMap())

    /**
     * I database collegati dalle colonne Relation, seguiti nel tempo: per i
     * nomi delle righe nelle celle, per sceglierle, e per i Rollup. Ci sono
     * anche quelli a due passi (il database collegato da una Relation del
     * database collegato), quando un Rollup ne legge i nomi.
     */
    val related: StateFlow<Map<String, DatabaseSnapshot>> = _related

    /** Questi database com'è adesso, seguiti nel tempo: colonne, righe e celle. */
    private fun observeSnapshots(ids: Set<String>): Flow<Map<String, DatabaseSnapshot>> {
        if (ids.isEmpty()) return flowOf(emptyMap())
        return combine(
            ids.map { id ->
                combine(
                    repository.getColumns(id),
                    repository.getRows(id),
                    repository.getAllCells(id),
                    pageRepository.observePage(id)
                ) { columns, rows, cells, page ->
                    id to DatabaseSnapshot(columns, rows, cells.associate { (it.rowId to it.columnId) to it.value }, page)
                }
            }
        ) { pairs -> pairs.toMap() }
    }

    /** I database dell'app, per scegliere quello di una Relation nuova. */
    fun loadDatabases(onReady: (List<PageRepository.LinkableDatabase>) -> Unit) {
        viewModelScope.launch { onReady(pageRepository.linkableDatabases()) }
    }

    /**
     * Una riga di un altro database, per aprirne la pagina da una cella
     * Relation. `onReady` riceve null se la riga una pagina non l'ha e non
     * può averla (un database semplice).
     */
    fun openRelatedRow(rowId: String, onReady: (String?) -> Unit) {
        viewModelScope.launch { onReady(pageRepository.ensureRowPage(rowId)) }
    }

    // --- Le viste del database (dal 29/09/2026, come su Notion) ---

    private val _views = MutableStateFlow<List<PageEntity>>(emptyList())

    /** Le viste in più di questo database; la sua è `page`. */
    val views: StateFlow<List<PageEntity>> = _views

    /**
     * Una vista nuova, subito davanti; `onCreated` riceve il suo id.
     * [sourceId]: le righe di un altro database (vedi `PageRepository.createView`).
     */
    fun createView(name: String?, layout: DatabaseLayout, sourceId: String? = null, onCreated: (String) -> Unit = {}) {
        val hostId = currentPageId ?: return
        viewModelScope.launch { pageRepository.createView(hostId, name, layout, sourceId)?.let(onCreated) }
    }

    /** La vista da mostrare: `viewId` uguale al database, la sua. */
    fun setActiveView(viewId: String) {
        val hostId = currentPageId ?: return
        viewModelScope.launch { pageRepository.setActiveView(hostId, viewId) }
    }

    /** La vista [viewId] un posto più su (-1) o più giù (+1) fra le viste (dal 02/12/2026): vedi `PageParagraph.viewOrder`. */
    fun moveView(viewId: String, delta: Int) {
        val host = _page.value ?: return
        val ids = (listOf(host.id) + _views.value.map { it.id }).inViewOrder(PageParagraph.parse(host.paragraphJson).viewOrder) { it }.toMutableList()
        val from = ids.indexOf(viewId)
        val to = from + delta
        if (from < 0 || to !in ids.indices) return
        ids.add(to, ids.removeAt(from))
        viewModelScope.launch { pageRepository.updatePageParagraph(host.id) { it.copy(viewOrder = ids) } }
    }

    fun renameView(viewId: String, name: String?) {
        viewModelScope.launch { pageRepository.renameView(viewId, name) }
    }

    fun deleteView(viewId: String) {
        viewModelScope.launch { pageRepository.deleteView(viewId) }
    }

    // Dal menu della scheda di una vista (dal 30/11/2026): vedi `PageRepository`.

    fun duplicateView(viewId: String, name: String) {
        val hostId = currentPageId ?: return
        viewModelScope.launch { pageRepository.duplicateView(hostId, viewId, name) }
    }

    fun setViewSource(viewId: String, sourceId: String) {
        viewModelScope.launch { pageRepository.setViewSource(viewId, sourceId) }
    }

    fun setViewTabDisplay(hostId: String, display: String?) {
        viewModelScope.launch { pageRepository.setViewTabDisplay(hostId, display) }
    }

    /** [onDone]: vero se il collegamento è nato, falso se c'era già. */
    fun addViewToSidebar(viewId: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(pageRepository.addViewToSidebar(viewId)) }
    }

    /** Toglie la vista di partenza: vedi `PageRepository.deleteStartingView`. */
    fun deleteStartingView() {
        val hostId = currentPageId ?: return
        viewModelScope.launch { pageRepository.deleteStartingView(hostId) }
    }

    /** Una vista collegata il cui database non c'è più, o è nel cestino. */
    private val _sourceMissing = MutableStateFlow(false)
    val sourceMissing: StateFlow<Boolean> = _sourceMissing

    /** L'id del database che ha i dati: vedi `dataPage`. */
    private val dataPageId: String?
        get() = _page.value?.let { it.sourceDatabaseId ?: it.id }

    // --- **I template delle righe** (dal 01/12/2026, chiesto dall'utente come su Notion; vedi `PageParagraph.rowTemplateOf`) ---

    private val _rowTemplates = MutableStateFlow<List<PageEntity>>(emptyList())

    /** I template delle righe di questo database, per nome. */
    val rowTemplates: StateFlow<List<PageEntity>> = _rowTemplates

    /** Il template che prende ogni riga nuova nata in questa vista, se c'è ancora. */
    fun defaultRowTemplateId(): String? = defaultRowTemplateOf(_page.value, _dataPage.value, _rowTemplates.value)

    /**
     * La riga [rowId] appena nata prende il template [templateId] (null: niente): il nome, se lei non ne ha uno, le
     * proprietà e, se il database ha le pagine, il contenuto. Prima dei valori dati da dove nasce (il gruppo, il
     * giorno, il filtro): chi chiama li scrive dopo, e vincono loro.
     */
    private suspend fun applyRowTemplate(rowId: String, templateId: String?, title: String = "") {
        val template = templateId?.let { id -> _rowTemplates.value.firstOrNull { it.id == id } } ?: return
        if (title.isBlank() && template.title.isNotBlank()) repository.setRowTitle(rowId, template.title)
        val columns = rawColumns.associateBy { it.id }
        PageParagraph.parse(template.paragraphJson).rowTemplateCells.orEmpty().forEach { (columnId, value) ->
            val column = columns[columnId]
            when {
                column == null || value.isEmpty() -> Unit
                // Con la gemella, se la Relation vale nei due sensi (come `setCellValue`).
                column.type == ColumnType.RELATION -> repository.setRelation(rowId, column, value)
                else -> repository.setCellValue(rowId, columnId, value)
            }
        }
        // Anche solo per l'icona (dal 02/12/2026): la pagina della riga la prende dal template.
        if (_dataPage.value?.isSimpleDatabase != true && (pageRepository.hasContent(template.id) || template.hasOwnIcon())) {
            val rowPage = pageRepository.ensureRowPage(rowId) ?: return
            pageRepository.applyTemplate(template.id, rowPage, pageRepository.imageCopier)
        }
    }

    /** "New template": un template nuovo, chiamato [name]; [onCreated] riceve il suo id, per aprirlo. */
    fun createRowTemplate(name: String, onCreated: (String) -> Unit = {}) {
        val id = dataPageId ?: return
        viewModelScope.launch { onCreated(pageRepository.createRowTemplate(id, name.trim())) }
    }

    fun renameRowTemplate(templateId: String, name: String) {
        viewModelScope.launch { pageRepository.renameRowTemplate(templateId, name) }
    }

    fun setRowTemplateCell(templateId: String, columnId: String, value: String) {
        viewModelScope.launch { pageRepository.setRowTemplateCell(templateId, columnId, value) }
    }

    /** "Set as default" (o, di nuovo, niente): il template che prende ogni riga nuova. */
    fun setDefaultRowTemplate(templateId: String?) {
        val id = dataPageId ?: return
        viewModelScope.launch { pageRepository.setDefaultRowTemplate(id, templateId) }
    }

    /** Il template di sempre di questa vista: un id, "" per la pagina vuota, null per quello del database. */
    fun setViewRowTemplate(choice: String?) {
        val view = _page.value?.takeIf { it.id != dataPageId } ?: return
        viewModelScope.launch { pageRepository.updatePageParagraph(view.id) { it.copy(viewRowTemplate = choice) } }
    }

    /** "Hide when empty" di una proprietà, nella pagina delle righe. */
    fun setHideWhenEmpty(columnId: String, hide: Boolean) {
        val id = dataPageId ?: return
        viewModelScope.launch {
            pageRepository.updatePageParagraph(id) { p ->
                val ids = p.hideWhenEmpty.orEmpty() - columnId + listOfNotNull(columnId.takeIf { hide })
                p.copy(hideWhenEmpty = ids.ifEmpty { null })
            }
        }
    }

    fun deleteRowTemplate(templateId: String) {
        viewModelScope.launch { pageRepository.deleteRowTemplate(templateId) }
    }

    /**
     * Le colonne **come sono nel database**. Quelle dello stato, per una
     * vista collegata, hanno `hidden` preso dalla vista: salvare una di
     * quelle scriverebbe il "nascosto" della vista dentro l'origine, dove
     * lo vedrebbero tutti. Chi modifica una colonna parte da qui.
     */
    // Scritte dal calcolo della tabella, che gira in background (vedi `load`).
    @Volatile
    private var rawColumns: List<DatabaseColumnEntity> = emptyList()

    /** Il numero d'ordine più alto fra **tutte** le righe, anche quelle che il filtro o la ricerca nascondono. */
    @Volatile
    private var lastRowOrderIndex: Int = -1

    /** Il più basso, come [lastRowOrderIndex]: la riga del "+" di un gruppo va prima di tutte (vedi `addRowInGroups`). */
    @Volatile
    private var firstRowOrderIndex: Int = 0
    private fun rawColumn(id: String): DatabaseColumnEntity? = rawColumns.find { it.id == id }

    /** Riga → immagine dell'icona della sua pagina, per le righe che ne hanno una. */
    private val _rowIcons = MutableStateFlow<Map<String, RowIconRef>>(emptyMap())
    val rowIcons: StateFlow<Map<String, RowIconRef>> = _rowIcons

    /** Riga → copertina della sua pagina: le schede della galleria. */
    private val _rowCovers = MutableStateFlow<Map<String, RowCover>>(emptyMap())
    val rowCovers: StateFlow<Map<String, RowCover>> = _rowCovers

    /** Riga → prime righe di testo della sua pagina: l'anteprima "Page content" della galleria. */
    private val _rowPreviews = MutableStateFlow<Map<String, List<RowPreviewLine>>>(emptyMap())
    val rowPreviews: StateFlow<Map<String, List<RowPreviewLine>>> = _rowPreviews

    /** Le righe con la pagina bloccata dalla password: nella galleria, il lucchetto al posto dell'anteprima. */
    private val _lockedRows = MutableStateFlow<Set<String>>(emptySet())
    val lockedRows: StateFlow<Set<String>> = _lockedRows

    // --- La ricerca dentro il database (la lente accanto a Sort) ---
    //
    // Sta qui e non nella schermata: aprendo una pagina trovata e
    // tornando indietro la ricerca deve essere ancora lì, com'era, come
    // su Notion. Il ViewModel del database resta vivo mentre si è dentro
    // la pagina di una riga; la schermata no.

    private val _searchOpen = MutableStateFlow(false)
    val searchOpen: StateFlow<Boolean> = _searchOpen

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    /** Riga → testo della sua pagina: vedi `DatabaseRepository.searchIndex`. */
    private val _searchIndex = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Le righe create mentre si cerca: vedi `searchRows`. */
    private val _addedWhileSearching = MutableStateFlow<Set<String>>(emptySet())

    /**
     * **L'ordine delle righe mentre se ne scrive il nome** (dal 26/09/2026):
     * con un ordinamento acceso, cancellando o cambiando il nome la riga
     * sarebbe saltata al suo nuovo posto a ogni lettera — con l'ordine per
     * nome, un nome vuoto va in fondo. Così resta dov'è finché non si
     * finisce di scrivere, e solo allora va al suo posto.
     */
    private val _frozenOrder = MutableStateFlow<List<String>?>(null)

    /**
     * **Le righe ferme dopo una spunta** (dal 08/10/2026, trovato
     * dall'utente in Food, ordinato per la sua casella). Spuntando una
     * casella su cui la vista ordina (o filtra), la riga saltava subito al
     * suo nuovo posto: le righe in mezzo scalavano di uno, e sotto il dito
     * arrivava un'altra riga, con la sua casella che si ridisegnava —
     * sembrava che scattassero caselle mai toccate, e un secondo tocco nello
     * stesso punto spuntava una riga diversa. Ora la casella si riempie
     * dov'è, e l'ordine e le righe che si vedono restano quelli del momento
     * della spunta finché la casella non è piena, e poi per altri
     * [CHECKBOX_SETTLE_MS] dopo **l'ultima** spunta: allora le righe vanno al
     * loro posto, ognuna con la sua casella (09/10/2026: la prima versione le
     * teneva ferme finché si restava sulla pagina, e all'utente mancava
     * vedere la presa scendere in fondo). Il tempo si conta da quando il
     * valore nuovo è arrivato dal database, non dal tocco: con un attimo così
     * corto un salvataggio lento farebbe partire la riga prima che la sua
     * casella si sia riempita, e si tornerebbe allo scatto. Spuntando più
     * righe di fila restano tutte ferme e scendono insieme. Anche uscendo
     * dalla pagina
     * ([releaseCheckboxHold], dalla schermata) o cambiando ordine e filtro
     * vanno subito al loro posto.
     */
    private var checkboxHold = false

    /** Il conto alla rovescia che rimette a posto le righe: vedi [checkboxHold]. */
    private var holdRelease: Job? = null

    /** Le righe che si vedevano alla spunta: restano anche se il filtro ora le nasconderebbe. */
    private val _heldVisible = MutableStateFlow<Set<String>?>(null)

    private fun keepVisibleWhileSearching(rowId: String) {
        if (_searchQuery.value.isNotBlank()) _addedWhileSearching.value = _addedWhileSearching.value + rowId
        _createdHere.value = _createdHere.value + rowId
    }

    private val _createdHere = MutableStateFlow<Set<String>>(emptySet())

    /**
     * **Le righe create da questa vista** (dal 18/10/2026): dentro una
     * pagina se ne vedono le prime 50 ("Load more" per le altre, come su
     * Notion), ma una riga appena creata va vista anche se cade oltre, se no
     * "New page" sembrerebbe non fare niente. Vedi `RowLimits`.
     */
    val createdHere: StateFlow<Set<String>> = _createdHere

    /**
     * **Una riga nuova nasce già col valore del filtro**, come su Notion:
     * creata nella vista "solo PS5", è un gioco PS5. Senza, sparirebbe
     * nell'istante in cui nasce — il filtro non la fa passare — e
     * sembrerebbe che "Nuova pagina" non abbia fatto niente. Vale per le
     * selezioni (singola e multipla: basta il primo valore scelto) e per
     * le caselle filtrate solo sulle spuntate; per date e numeri non c'è
     * un valore solo da scegliere. `skip`: le proprietà a cui la riga ha
     * già avuto un valore (il gruppo della bacheca, il giorno del
     * calendario, quelle ereditate), che non vanno riscritte. Con più
     * filtri (dal 07/12/2026) li prende tutti.
     */
    private suspend fun fillFilterValue(rowId: String, skip: Set<String> = emptySet()) {
        val page = _page.value ?: return
        page.filterRules().forEach { (columnId, value) ->
            if (columnId !in skip) fillFilterValue(rowId, columnId, value)
        }
    }

    private suspend fun fillFilterValue(rowId: String, columnId: String, filterValue: String) {
        val wanted = filterValue.split(MULTI_VALUE_SEPARATOR).filter { it.isNotBlank() }
        if (wanted.isEmpty()) return
        val column = rawColumn(columnId) ?: return
        val value = when (column.type) {
            ColumnType.SELECT, ColumnType.MULTI_SELECT, ColumnType.PEOPLE -> wanted.first()
            // Filtrata su un gruppo: la sua prima etichetta.
            ColumnType.STATUS -> statusFilterLabels(optionsOf(column.optionsJson), wanted.take(1)).firstOrNull() ?: return
            ColumnType.CHECKBOX -> if (wanted == listOf("true")) "true" else return
            // Filtrata su "Today", "This week"…: oggi, che c'è in tutti.
            ColumnType.DATE -> if (relativeDateOf(filterValue) != null) {
                LocalDate.now(com.gabriele.notionlocal.data.settings.AppSettings.zoneId)
                    .atStartOfDay(com.gabriele.notionlocal.data.settings.AppSettings.zoneId).toInstant().toEpochMilli().toString()
            } else {
                return
            }
            else -> return
        }
        repository.setCellValue(rowId, columnId, value)
    }

    /**
     * `light`: per le proprietà in cima alla pagina di una riga (dal
     * 26/09/2026), a cui servono colonne, righe e celle e basta. Lì non si
     * seguono mai le copertine e il testo delle pagine per la galleria, che
     * cambierebbero a ogni tasto battuto proprio in quella pagina.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun load(pageId: String, light: Boolean = false) {
        if (currentPageId == pageId) return
        currentPageId = pageId

        // Seguita nel tempo, non letta una volta sola. Lo stesso
        // database può stare aperto due volte insieme — dentro una
        // pagina e a schermo intero — e sono due ViewModel diversi.
        // Chi resta indietro poi riscrive quello che ha in mano (le
        // modifiche qui sotto salvano la pagina intera), e la rinomina
        // fatta nell'altra schermata sparisce.
        viewModelScope.launch {
            pageRepository.observePage(pageId)
                .distinctUntilChanged()
                .collect { fromDb -> if (fromDb != null) _page.value = fromDb }
        }

        // Le pagine collegate dalle celle "Page link", seguite nel tempo.
        viewModelScope.launch {
            _tableState
                .map { state ->
                    val linkColumns = state.columns.filter { it.type == ColumnType.PAGE_LINK }.mapTo(HashSet()) { it.id }
                    if (linkColumns.isEmpty()) {
                        emptySet()
                    } else {
                        state.cellValues.filter { (key, value) -> key.second in linkColumns && value.isNotEmpty() }.values.toSet()
                    }
                }
                .distinctUntilChanged()
                .flatMapLatest { ids -> if (ids.isEmpty()) flowOf(emptyList()) else pageRepository.observePages(ids.toList()) }
                .collect { pages -> _linkedPages.value = pages.associateBy { it.id } }
        }

        // I database collegati dalle Relation (dal 21/10/2026), e quelli a due
        // passi che i Rollup leggono: vedi `related`.
        viewModelScope.launch {
            val ownColumns = _page
                .map { it?.let { page -> page.sourceDatabaseId ?: page.id } }
                .filterNotNull()
                .distinctUntilChanged()
                .flatMapLatest { repository.getColumns(it) }
            val firstIds = ownColumns
                .map { columns -> columns.mapNotNullTo(LinkedHashSet()) { it.relationConfig()?.database } }
                .distinctUntilChanged()
            val first = firstIds.flatMapLatest { observeSnapshots(it) }
            val secondIds = combine(ownColumns, first) { columns, snapshots -> secondHopDatabases(columns, snapshots) }
                .distinctUntilChanged()
            combine(first, secondIds.flatMapLatest { observeSnapshots(it) }) { near, far -> far + near }
                .flowOn(Dispatchers.Default)
                .collect { _related.value = it }
        }

        // Le viste in più di questo database (vedi `PageEntity.viewHostId`).
        if (!light) {
            viewModelScope.launch {
                pageRepository.observeViews(pageId).distinctUntilChanged().collect { _views.value = it }
            }
        }

        // L'origine di una vista collegata, seguita anche lei: rinominata o
        // bloccata dall'altra parte, qui si vede subito.
        viewModelScope.launch {
            _page.map { it?.sourceDatabaseId }
                .distinctUntilChanged()
                .flatMapLatest { sourceId ->
                    if (sourceId == null) flowOf(null) else pageRepository.observePage(sourceId).map { SourceRead(it) }
                }
                .collect { _source.value = it }
        }
        viewModelScope.launch {
            combine(_page, _source) { page, source ->
                if (page?.sourceDatabaseId == null) page else source?.page
            }.collect { _dataPage.value = it }
        }
        viewModelScope.launch {
            combine(_page, _source) { page, source ->
                page?.sourceDatabaseId != null && source != null &&
                    (source.page == null || source.page.trashedAt != null)
            }.collect { _sourceMissing.value = it }
        }
        // I template delle righe del database (dal 01/12/2026): del database coi dati, anche da una vista collegata.
        viewModelScope.launch {
            _page.map { it?.let { p -> p.sourceDatabaseId ?: p.id } }
                .distinctUntilChanged()
                .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else pageRepository.observeRowTemplates(id) }
                .collect { _rowTemplates.value = it }
        }

        // L'id del database che ha i dati. Aspetta che la pagina sia letta:
        // prima non si sa se è una vista collegata.
        val dataIds = _page
            .map { it?.let { page -> page.sourceDatabaseId ?: page.id } }
            .filterNotNull()
            .distinctUntilChanged()

        viewModelScope.launch {
            dataIds.flatMapLatest { repository.observeRowIcons(it) }.collect { _rowIcons.value = it }
        }

        // Copertine e testo delle pagine si seguono **solo mentre la
        // galleria li mostra**. Il testo soprattutto: la query guarda la
        // tabella dei blocchi, che cambia ad ogni tasto battuto in
        // qualunque pagina, e questo ViewModel resta vivo anche quando
        // il database è rimasto indietro nella pila di navigazione.
        // Seguirlo sempre vorrebbe dire rifare la query ad ogni lettera
        // scritta altrove, per una vista che magari non è nemmeno quella
        // scelta.
        val previewShown = combine(_page, _dataPage) { page, data ->
            if (light) null else page?.galleryPreviewShown(simple = data?.isSimpleDatabase == true)
        }.distinctUntilChanged()
        viewModelScope.launch {
            combine(dataIds, previewShown) { id, shown -> id to shown }
                .distinctUntilChanged()
                .flatMapLatest { (id, shown) ->
                    if (shown == GalleryCardPreview.PAGE_COVER) {
                        repository.observeRowCovers(id)
                    } else {
                        flowOf(emptyMap<String, RowCover>())
                    }
                }
                .collect { _rowCovers.value = it }
        }
        viewModelScope.launch {
            combine(dataIds, previewShown) { id, shown -> id to shown }
                .distinctUntilChanged()
                .flatMapLatest { (id, shown) ->
                    if (shown == GalleryCardPreview.PAGE_CONTENT) {
                        repository.observeRowContentPreviews(id, GALLERY_PREVIEW_MAX_LINES)
                    } else {
                        flowOf(emptyMap<String, List<RowPreviewLine>>())
                    }
                }
                .distinctUntilChanged()
                .collect { _rowPreviews.value = it }
        }
        viewModelScope.launch {
            combine(dataIds, previewShown) { id, shown -> id to shown }
                .distinctUntilChanged()
                .flatMapLatest { (id, shown) ->
                    if (shown != null && shown != GalleryCardPreview.NONE) {
                        repository.observeLockedRowIds(id)
                    } else {
                        flowOf(emptySet())
                    }
                }
                .collect { _lockedRows.value = it }
        }

        viewModelScope.launch {
            combine(
                dataIds.flatMapLatest { id ->
                    combine(
                        repository.getColumns(id),
                        repository.getRows(id),
                        repository.getAllCells(id)
                    ) { columns, rows, cells -> Triple(columns, rows, cells) }
                },
                // La pagina entra nel calcolo perché è lì che sta
                // l'ordinamento: senza, cambiarlo non farebbe
                // ricalcolare niente e la tabella resterebbe com'era.
                _page,
                combine(_searchQuery, _searchIndex, _addedWhileSearching, _frozenOrder, _heldVisible) { query, index, added, frozen, held ->
                    SearchAndOrder(query, index, added, frozen, held)
                },
                _related
            ) { (sourceColumns, rows, cells), page, (query, index, added, frozen, held), related ->
                rawColumns = sourceColumns
                lastRowOrderIndex = rows.maxOfOrNull { it.orderIndex } ?: -1
                firstRowOrderIndex = rows.minOfOrNull { it.orderIndex } ?: 0
                // In una vista collegata si vede quello che nasconde la
                // vista, non quello che nasconde l'origine.
                val columns = if (page?.sourceDatabaseId != null) {
                    val hidden = page.viewHiddenColumns()
                    sourceColumns.map { it.copy(hidden = it.id in hidden) }
                } else {
                    sourceColumns
                }
                val storedValues = cells.associate { (it.rowId to it.columnId) to it.value }
                // **I Rollup** (dal 21/10/2026): calcolati qui, prima di
                // filtrare e ordinare, e messi fra le celle col testo che si
                // legge; si ordinano per il loro numero o la loro data.
                val rollups = computeRollups(columns, rows, storedValues, related, RollupFormatting.formatter)
                // **Le formule** (dal 28/10/2026): dopo i Rollup, che una
                // formula può leggere; come loro, fra le celle col testo.
                val nameTitles = setOfNotNull(FormulaEngine.NAME, page?.nameColumnTitle)
                formulaInputs = FormulaInputs(columns, rows, storedValues, rollups, related, nameTitles)
                val formulas = computeFormulas(columns, rows, storedValues, rollups, related, nameTitles)
                // Quello che una colonna aveva prima di diventare un Rollup o una formula non si vede più.
                val computedIds = columns.filter { it.type == ColumnType.ROLLUP || it.type == ColumnType.FORMULA }.mapTo(HashSet()) { it.id }
                val cellValues = if (computedIds.isEmpty()) {
                    storedValues
                } else {
                    storedValues.filterKeys { it.second !in computedIds } +
                        rollups.mapValues { it.value.text } +
                        formulas.mapValues { FormulaEngine.display(it.value, RollupFormatting.formatter) }
                }
                // Prima si filtra e poi si ordina: ordinare righe che
                // stanno per sparire è lavoro buttato, e il risultato
                // sarebbe lo stesso. La ricerca è un filtro in più, sopra
                // a quello scelto nelle impostazioni.
                val filtered = filterRows(rows, columns, cellValues, page).let { shown ->
                    if (held == null) shown else {
                        val ids = shown.mapTo(HashSet()) { it.id }
                        rows.filter { it.id in ids || it.id in held }
                    }
                }
                // "Show as: Full link" (dal 13/11/2026, vedi `LinkColumnShow`): le scritte restano salvate, ma non si vedono.
                val fullLinks = columns.filter { it.linkShow == LinkColumnShow.LINK }.mapTo(HashSet()) { it.id }
                val linkLabels = cells.mapNotNull { cell ->
                    cell.label?.takeIf { cell.columnId !in fullLinks }?.let { (cell.rowId to cell.columnId) to it }
                }.toMap()
                val (kept, search) = searchRows(filtered, columns, cellValues, query, index, added, related, linkLabels)
                val sorted = sortRows(kept, columns, cellValues, page, rollups, related, formulas)
                DatabaseTableState(
                    columns = columns,
                    rows = frozen?.let { order -> keepOrder(sorted, order) } ?: sorted,
                    cellValues = cellValues,
                    linkLabels = linkLabels,
                    search = search,
                    formulas = formulas,
                    loaded = true
                )
            }
                // **In background** (dal 18/10/2026): con un dizionario di
                // diecimila parole, filtrare, cercare e ordinare tutte le righe
                // a ogni lettera scritta in una cella fermava lo schermo.
                .flowOn(Dispatchers.Default)
                .collect { state ->
                    _tableState.value = state
                    fetchMissingLinkTitles(state)
                }
        }
    }

    /** Apre la barra della ricerca e legge il testo delle pagine delle righe. */
    fun openSearch() {
        _searchOpen.value = true
        refreshSearchIndex()
    }

    /** Chiude la barra: la parola si cancella e tornano tutte le righe. */
    fun closeSearch() {
        _searchOpen.value = false
        _searchQuery.value = ""
        _searchIndex.value = emptyMap()
        _addedWhileSearching.value = emptySet()
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /**
     * Rilegge il testo delle pagine delle righe. Si fa aprendo la ricerca
     * e tornando sulla schermata con la ricerca aperta: dentro una pagina
     * trovata si può aver scritto, e la ricerca deve saperlo.
     */
    fun refreshSearchIndex() {
        val pageId = dataPageId ?: return
        if (!_searchOpen.value) return
        viewModelScope.launch { _searchIndex.value = repository.searchIndex(pageId) }
    }

    /**
     * Solo le righe che passano il filtro.
     *
     * Il filtro vale per **tutte le viste**, non solo per la tabella:
     * la domanda "fammi vedere solo queste pagine" non cambia senso
     * passando alla bacheca o al calendario, e un filtro che si spegne
     * cambiando vista sarebbe un filtro di cui non ci si può fidare.
     *
     * Se la proprietà su cui si filtrava è stata cancellata non si
     * filtra più niente: nascondere tutto per una proprietà che non
     * esiste più sembrerebbe che le pagine siano sparite.
     */
    private fun filterRows(
        rows: List<DatabaseRowEntity>,
        columns: List<DatabaseColumnEntity>,
        cellValues: Map<Pair<String, String>, String>,
        page: PageEntity?
    ): List<DatabaseRowEntity> {
        // Proprietà scelta ma nessun valore ancora spuntato: il filtro
        // c'è a metà e non deve svuotare la tabella mentre lo si sta
        // componendo. Con più filtri (dal 07/12/2026) passano le righe
        // che li passano tutti.
        val active = page?.filterRules().orEmpty().mapNotNull { (columnId, wanted) ->
            columns.find { it.id == columnId }?.takeIf { wanted.isNotBlank() }?.let { it to wanted }
        }
        if (active.isEmpty()) return rows
        return rows.filter { row ->
            active.all { (column, wanted) -> matchesFilter(column, cellValues[row.id to column.id].orEmpty(), wanted) }
        }
    }

    private fun matchesFilter(
        column: DatabaseColumnEntity,
        cellValue: String,
        filterValue: String
    ): Boolean {
        if (column.type == ColumnType.DATE) return matchesDateFilter(cellValue, filterValue)
        if (column.type == ColumnType.NUMBER) return matchesNumberFilter(cellValue, filterValue)
        if (column.type == ColumnType.CHECKBOX) {
            // Una casella mai toccata non ha nemmeno una cella nel
            // database: "" vuol dire "non spuntata", non "non lo so".
            // Confrontarla come testo la farebbe sparire da entrambi i
            // filtri, che è il modo peggiore di sbagliare.
            val checked = if (cellValue == "true") "true" else "false"
            return checked in filterValue.split(MULTI_VALUE_SEPARATOR)
        }

        val chosen = filterValue.split(MULTI_VALUE_SEPARATOR).filter { it.isNotBlank() }
        // Una Status filtrata su un gruppo fa passare tutte le sue etichette, anche quelle aggiunte dopo.
        val wanted = if (column.type == ColumnType.STATUS) statusFilterLabels(optionsOf(column.optionsJson), chosen) else chosen.toSet()
        if (wanted.isEmpty()) return chosen.isEmpty()
        // Scegliendo più valori passa chi ne ha **almeno uno**, come il
        // "contains any of" di Notion: chiedere che li abbia tutti
        // renderebbe inutile sceglierne più d'uno su una proprietà a
        // selezione singola, dove nessuna riga potrebbe mai passare.
        return cellValue.split(MULTI_VALUE_SEPARATOR)
            .filter { it.isNotBlank() }
            .any { it in wanted }
    }

    /**
     * Una riga passa se il suo numero sta **fra** i due estremi,
     * compresi.
     *
     * I due estremi sono facoltativi uno per volta: solo il minimo vuol
     * dire "da x in su", solo il massimo "fino a y". Una cella vuota o
     * non numerica non passa mai — non è zero, è "non c'è un numero", e
     * farla entrare in "da 0 a 10" mostrerebbe righe che non hanno
     * niente a che fare con la domanda.
     */
    private fun matchesNumberFilter(cellValue: String, filterValue: String): Boolean {
        val parts = filterValue.split(MULTI_VALUE_SEPARATOR)
        val min = parts.getOrNull(0)?.toDoubleOrNull()
        val max = parts.getOrNull(1)?.toDoubleOrNull()
        if (min == null && max == null) return true
        val number = cellValue.withoutEstimate().toDoubleOrNull() ?: return false
        if (min != null && number < min) return false
        if (max != null && number > max) return false
        return true
    }

    /**
     * Una riga datata passa se i suoi giorni **toccano** quelli scelti,
     * non se coincidono: un impegno che va dal 3 al 7 deve comparire
     * filtrando il 5, altrimenti filtrare un giorno solo non mostrerebbe
     * quasi mai niente.
     *
     * Le date che si ripetono contano tutte le loro volte, non solo la
     * prima: una cosa che capita ogni domenica deve comparire filtrando
     * una domenica qualsiasi, che è tutto il senso di averla fatta
     * ripetere.
     */
    private fun matchesDateFilter(cellValue: String, filterValue: String): Boolean {
        // "Today", "This week"… (dal 01/12/2026): i giorni visti da oggi.
        val (from, to) = relativeDateOf(filterValue)?.days(LocalDate.now(com.gabriele.notionlocal.data.settings.AppSettings.zoneId))
            ?: parseDateRange(filterValue)?.let { wanted -> wanted.start.toLocalDate().let { it to (wanted.end?.toLocalDate() ?: it) } }
            ?: return true
        val cell = parseDateRange(cellValue) ?: return false

        val start = cell.start.toLocalDate()
        val end = cell.end?.toLocalDate() ?: start

        val rule = cell.recurrence
            ?: return !start.isAfter(to) && !end.isBefore(from)

        // La finestra si allarga all'indietro di quanto dura
        // l'impegno: una ripetizione cominciata prima del giorno
        // filtrato può arrivarci comunque.
        val duration = ChronoUnit.DAYS.between(start, end)
        return rule.occurrences(start, from.minusDays(duration), to).isNotEmpty()
    }

    private fun Long.toLocalDate(): LocalDate =
        Instant.ofEpochMilli(this).atZone(com.gabriele.notionlocal.data.settings.AppSettings.zoneId).toLocalDate()

    /**
     * I filtri che contano, ognuno con la sua proprietà e il suo valore:
     * fuori quelli senza valore e quelli di proprietà cancellate.
     */
    fun activeFilters(): List<Pair<DatabaseColumnEntity, String>> =
        _page.value?.filterRules().orEmpty().mapNotNull { (id, value) ->
            _tableState.value.columns.find { it.id == id }?.takeIf { value.isNotBlank() }?.let { it to value }
        }

    /**
     * Il filtro di una proprietà (dal 07/12/2026 se ne mettono quanti si vuole, uno per proprietà):
     * [value] vuoto o null lo toglie. [columnId] null li toglie tutti.
     */
    fun setFilter(columnId: String?, value: String?) {
        releaseCheckboxHold()
        val current = _page.value ?: return
        val rules = if (columnId == null) emptyMap() else current.filterRules().toMutableMap().apply { put(columnId, value.orEmpty()) }
        val updated = current.withFilterRules(rules)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** Toglie tutti i filtri: tornano tutte le pagine. */
    fun clearFilter() = setFilter(null, null)

    /**
     * Le righe nell'ordine chiesto dall'utente.
     *
     * Il confronto dipende dal tipo: i numeri si confrontano come
     * numeri (altrimenti "10" verrebbe prima di "9"), le date come
     * istanti, tutto il resto alfabeticamente e senza distinguere
     * maiuscole e minuscole.
     *
     * **Le celle vuote stanno in fondo in tutti e due i versi.** Non è
     * una svista: invertendo l'ordine ci si aspetta di vedere in cima
     * l'ultimo valore, non una fila di righe senza niente scritto.
     */
    /**
     * Le righe nell'ordine di `order`; quelle che lì non c'erano (nate nel
     * frattempo) vengono dopo, nell'ordine in cui sono arrivate.
     */
    private fun keepOrder(rows: List<DatabaseRowEntity>, order: List<String>): List<DatabaseRowEntity> {
        val position = order.withIndex().associate { it.value to it.index }
        return rows.sortedBy { position[it.id] ?: Int.MAX_VALUE }
    }

    private data class SearchAndOrder(
        val query: String,
        val index: Map<String, String>,
        val added: Set<String>,
        val frozen: List<String>?,
        val held: Set<String>?
    )

    private fun sortRows(
        rows: List<DatabaseRowEntity>,
        columns: List<DatabaseColumnEntity>,
        cellValues: Map<Pair<String, String>, String>,
        page: PageEntity?,
        rollups: Map<Pair<String, String>, RollupValue> = emptyMap(),
        related: Map<String, DatabaseSnapshot> = emptyMap(),
        formulas: Map<Pair<String, String>, FormulaValue> = emptyMap()
    ): List<DatabaseRowEntity> {
        val rules = sortRulesOf(page, columns)
        if (rules.isEmpty()) return rows

        // Una Status si ordina per gruppo, come su Notion: il posto di ogni etichetta, letto una volta sola.
        val statusOrder = rules.mapNotNull { it.column }.filter { it.type == ColumnType.STATUS }.associate { column ->
            column.id to optionsOf(column.optionsJson).inStatusOrder().withIndex().associate { (i, option) -> option.label to i }
        }
        val keyed = rows.map { row ->
            row to rules.map { rule -> sortValueOf(row, rule.column, cellValues, rollups, related, formulas, statusOrder) }
        }
        // **Prima la prima regola, poi la seconda** (dal 05/10/2026): la
        // seconda conta solo fra le righe che per la prima sono pari. Fra
        // quelle pari anche per lei resta l'ordine di prima (`sortedWith`
        // non le rimescola).
        val sorted = keyed.sortedWith { a, b ->
            rules.indices.firstNotNullOfOrNull { i ->
                compareForSort(a.second[i], b.second[i], rules[i].descending).takeIf { it != 0 }
            } ?: 0
        }.map { it.first }
        // Una riga con le sue sotto-righe si ordina come un blocco (dal
        // 26/10/2026): vedi `sortedAsBlocks`.
        return sortedAsBlocks(sorted)
    }

    /** Una regola di ordinamento: la proprietà (null = il nome della riga) e il verso. */
    private class SortRule(val column: DatabaseColumnEntity?, val descending: Boolean)

    /**
     * Le regole che valgono, nell'ordine in cui contano: tutte quelle della
     * pagina (dal 17/10/2026 quante se ne vogliono, vedi `SortRules.kt`).
     * Una regola su una proprietà che non c'è più non conta.
     */
    private fun sortRulesOf(page: PageEntity?, columns: List<DatabaseColumnEntity>): List<SortRule> =
        page?.sortRules().orEmpty().mapNotNull { rule ->
            when (rule.column) {
                SORT_BY_NAME -> SortRule(null, rule.descending)
                else -> columns.find { it.id == rule.column }?.let { SortRule(it, rule.descending) }
            }
        }

    /**
     * Due valori della stessa regola. **Le celle vuote stanno in fondo in
     * tutti e due i versi**: invertendo l'ordine ci si aspetta di vedere in
     * cima l'ultimo valore, non una fila di righe senza niente scritto.
     */
    private fun compareForSort(first: SortValue, second: SortValue, descending: Boolean): Int = when {
        first.isEmpty && second.isEmpty -> 0
        first.isEmpty -> 1
        second.isEmpty -> -1
        else -> {
            val cmp = compareSortValues(first, second)
            if (descending) -cmp else cmp
        }
    }

    private fun sortValueOf(
        row: DatabaseRowEntity,
        column: DatabaseColumnEntity?,
        cellValues: Map<Pair<String, String>, String>,
        rollups: Map<Pair<String, String>, RollupValue> = emptyMap(),
        related: Map<String, DatabaseSnapshot> = emptyMap(),
        formulas: Map<Pair<String, String>, FormulaValue> = emptyMap(),
        statusOrder: Map<String, Map<String, Int>> = emptyMap()
    ): SortValue {
        if (column == null) return SortValue(null, row.title)
        val raw = cellValues[row.id to column.id].orEmpty()
        return when (column.type) {
            // Per il posto dell'etichetta nei gruppi (dal 01/12/2026), non per il nome.
            ColumnType.STATUS -> SortValue(statusOrder[column.id]?.get(raw)?.toDouble(), raw)
            // Per i nomi delle righe collegate, non per i loro id.
            ColumnType.RELATION -> SortValue(
                null,
                relationTitles(raw, column.relationConfig()?.let { related[it.database] }).joinToString(", ")
            )
            // Per il numero o la data che dà, non per come è scritto.
            ColumnType.ROLLUP -> rollups[row.id to column.id]?.let { SortValue(it.number, it.text) } ?: SortValue(null, "")
            // Una formula per il numero, la data o la casella che dà; un testo come un testo.
            ColumnType.FORMULA -> formulas[row.id to column.id]?.let { SortValue(FormulaEngine.sortNumber(it), raw) } ?: SortValue(null, "")
            ColumnType.NUMBER -> SortValue(raw.withoutEstimate().toDoubleOrNull(), raw)
            // Il primo campo del valore di una data è l'istante di
            // inizio in millisecondi (il formato completo sta in
            // `parseDateRange`, nella schermata).
            ColumnType.DATE -> SortValue(
                raw.substringBefore(MULTI_VALUE_SEPARATOR).toLongOrNull()?.toDouble(),
                raw
            )
            ColumnType.CHECKBOX -> SortValue(if (raw == "true") 1.0 else 0.0, raw)
            // Per quanto dura, non per quando comincia; senza la fine è vuota.
            ColumnType.DURATION -> durationMillisOfCell(raw)?.let { SortValue(it.toDouble(), raw) } ?: SortValue(null, "")
            // Per il titolo della pagina collegata, non per il suo id.
            ColumnType.PAGE_LINK -> SortValue(null, if (raw.isEmpty()) "" else _linkedPages.value[raw]?.title ?: raw)
            // Per il testo che c'è scritto sopra, non per il colore.
            ColumnType.COLOR -> SortValue(null, parseColorCell(raw).text)
            ColumnType.CREATED_TIME -> SortValue(row.createdAt.toDouble(), "x")
            ColumnType.LAST_EDITED_TIME ->
                SortValue((row.updatedAt ?: row.createdAt).toDouble(), "x")
            else -> SortValue(null, raw)
        }
    }

    /** I testi in ordine naturale (dal 20/10/2026): "2" prima di "10", vedi `NaturalOrder`. */
    private fun compareSortValues(a: SortValue, b: SortValue): Int =
        if (a.number != null && b.number != null) {
            a.number.compareTo(b.number)
        } else {
            NaturalOrder.compare(a.text, b.text)
        }

    /**
     * Mette o toglie questo database dai preferiti.
     *
     * Scrive **solo quella colonna** invece di salvare la pagina intera:
     * lo stesso database può stare aperto in due schermate insieme —
     * dentro una pagina e a schermo intero — e riscriverlo tutto da qui
     * rimetterebbe indietro quello che è cambiato nell'altra.
     */
    fun setFavorite(favorite: Boolean) {
        val current = _page.value ?: return
        _page.value = current.copy(isFavorite = favorite)
        viewModelScope.launch { pageRepository.setFavorite(current.id, favorite) }
    }

    // --- Le voci del menu "..." ---
    //
    // Le stesse di `PageEditorViewModel`, perché fanno le stesse cose a
    // una pagina: il lavoro vero sta tutto nel repository, qui c'è solo
    // l'aggiornamento immediato di quello che la UI ha in mano, per non
    // far aspettare l'interruttore il giro dal database.

    fun toggleLocked() {
        val current = _page.value ?: return
        val wanted = !current.isLocked
        _page.value = current.copy(isLocked = wanted)
        viewModelScope.launch { pageRepository.setLocked(current.id, wanted) }
    }

    /**
     * Blocca o sblocca il database con la password. Bloccato, dove lo si
     * vedeva dentro una pagina diventa un collegamento, come con "Turn into
     * page" (vedi `PageRepository.setProtected`), e si richiude subito.
     */
    fun setPasswordLocked(wanted: Boolean) {
        val current = _page.value ?: return
        _page.value = current.copy(isProtected = wanted)
        if (wanted) AppLock.lock(current.id)
        viewModelScope.launch { pageRepository.setProtected(current.id, wanted) }
    }

    fun toggleViewLocked() {
        val current = _page.value ?: return
        val wanted = !current.isViewLocked
        _page.value = current.copy(isViewLocked = wanted)
        viewModelScope.launch { pageRepository.setViewLocked(current.id, wanted) }
    }

    fun duplicatePage(
        target: PageRepository.DuplicateTarget,
        titleSuffix: String,
        imageStore: PageImageStore,
        onDone: (String) -> Unit
    ) {
        val current = _page.value ?: return
        viewModelScope.launch {
            pageRepository.duplicatePage(current.id, target, titleSuffix) { imageStore.copy(it) }?.let { copyId ->
                // L'Annulla va alla prossima pagina che si apre: vedi `PendingPageUndo`.
                PendingPageUndo.offer(pageRepository.describeCopy(copyId))
                onDone(copyId)
            }
        }
    }

    /** Dove questo database non si può spostare: lui stesso e le pagine delle sue righe, giù fino in fondo. */
    fun loadMoveExclusions(onReady: (PageRepository.MoveExclusions) -> Unit) {
        val current = _page.value ?: return
        viewModelScope.launch { onReady(pageRepository.moveExclusions(current.id)) }
    }

    /**
     * "Move to" dai tre puntini: il database arriva in fondo alla pagina
     * scelta come collegamento a pagina, o aperto dentro di lei con "Move as
     * inline" (`asInline`, vedi `PageRepository.movePageTo`). `onDone` solo
     * se lo spostamento c'è stato.
     */
    fun movePageTo(destination: PageRepository.PageTreeNode, asInline: Boolean = false, onDone: () -> Unit) {
        val current = _page.value ?: return
        viewModelScope.launch {
            pageRepository.movePageTo(current.id, destination, asInline)?.let { change ->
                PendingPageUndo.offer(change)
                onDone()
            }
        }
    }

    /**
     * **"Move to database"** dai tre puntini (dal 05/10/2026): il database
     * finisce in una pagina nuova del database scelto, aperto dentro di lei
     * (vedi `PageRepository.moveIntoDatabase`). `onDone` solo se lo
     * spostamento c'è stato.
     */
    fun movePageToDatabase(destination: PageRepository.PageTreeNode, rowTitle: String, onDone: () -> Unit) {
        val current = _page.value ?: return
        val databaseId = destination.pageId ?: return
        viewModelScope.launch {
            pageRepository.moveIntoDatabase(current.id, databaseId, rowTitle)?.let { change ->
                PendingPageUndo.offer(change)
                onDone()
            }
        }
    }

    /**
     * L'icona del database: un'immagine, un'emoji (dal 07/10/2026, il
     * selettore delle emoji) o **nessuna icona**.
     *
     * Per un database "nessuna icona" vuol dire proprio niente accanto
     * al nome, non il 📄 delle pagine: l'emoji di riserva che le pagine
     * hanno scritto nel campo `icon` qui non conta, altrimenti ogni
     * database avrebbe avuto un foglietto davanti senza che nessuno
     * l'avesse chiesto. Conta un'emoji scelta davvero (`chosenEmoji`).
     *
     * Restituisce il nome del file che è stato sostituito, perché chi
     * chiama possa cancellarlo: lasciarlo lì riempirebbe la cartella di
     * immagini che nessuno può più raggiungere. Stessa regola delle
     * pagine (`PageEditorViewModel.setIcon`).
     */
    fun setIcon(choice: IconChoice): String? {
        // In una vista collegata l'icona è quella del database di origine:
        // è quella che la vista mostra, e cambiarla vuol dire cambiarla là.
        if (_page.value?.sourceDatabaseId != null) {
            val source = _dataPage.value ?: return null
            viewModelScope.launch { pageRepository.setIcon(source.id, choice) }
            return replacedImage(source.iconImage, choice)
        }
        val current = _page.value ?: return null
        _page.value = current.copy(icon = choice.iconField, iconImage = choice.imageField, iconSymbol = choice.symbolField)
        viewModelScope.launch { pageRepository.setIcon(current.id, choice) }
        return replacedImage(current.iconImage, choice)
    }

    /**
     * L'icona della pagina di una riga: un'emoji, un'immagine o niente.
     *
     * La riga potrebbe non avere ancora una pagina — nasce la prima volta
     * che la si apre — e allora la si crea qui: l'icona sta nella pagina,
     * non nella riga. Si vede subito, prima ancora che il database la
     * confermi. Restituisce il file dell'icona di prima, che chi chiama
     * toglie dalla cartella (come `setIcon`).
     */
    fun setRowIcon(row: DatabaseRowEntity, choice: IconChoice): String? {
        val previous = _rowIcons.value[row.id]?.image
        _rowIcons.value = when (choice) {
            IconChoice.None -> _rowIcons.value - row.id
            else -> _rowIcons.value + (
                row.id to RowIconRef(emoji = chosenEmoji(choice.iconField), image = choice.imageField, symbol = choice.symbolField)
            )
        }
        viewModelScope.launch {
            val pageId = pageRepository.ensureRowPage(row.id) ?: return@launch
            pageRepository.setIcon(pageId, choice)
        }
        return replacedImage(previous, choice)
    }

    /**
     * "Reposition cover" dalla galleria: l'inquadratura della copertina
     * **nella scheda** di questa riga, indipendente da quella in cima alla
     * pagina. Una scheda con la copertina ha per forza la sua pagina.
     */
    fun setRowCardCover(row: DatabaseRowEntity, scale: Float, offsetX: Float, offsetY: Float) {
        val pageId = row.linkedPageId ?: return
        viewModelScope.launch { pageRepository.setCardCoverTransform(pageId, scale, offsetX, offsetY) }
    }

    /** Se da qualche parte questo database è mostrato come pagina: solo allora ha senso "Turn into database". */
    suspend fun isShownAsPage(): Boolean {
        val current = _page.value ?: return false
        return pageRepository.isShownAsPage(current.id)
    }

    /**
     * "Turn into database": il database torna a vedersi dentro la pagina
     * che lo richiama. `onDone` serve a tornare lì, perché è lì che lo si
     * vuole rivedere — restare a schermo intero non mostrerebbe niente di
     * cambiato.
     */
    fun turnIntoDatabase(onDone: () -> Unit) {
        val current = _page.value ?: return
        viewModelScope.launch {
            pageRepository.turnPageLinksIntoDatabase(current.id)
            onDone()
        }
    }

    fun moveToTrash(onDone: () -> Unit) {
        val current = _page.value ?: return
        viewModelScope.launch {
            pageRepository.moveToTrash(current.id)?.let { PendingPageUndo.offer(it) }
            onDone()
        }
    }

    /** Dalla barra del cestino: il database torna in fondo al menu principale. */
    fun restoreFromTrash() {
        val current = _page.value ?: return
        viewModelScope.launch { pageRepository.restoreFromTrash(current.id) }
    }

    /** Dalla barra del cestino: il database se ne va per sempre, righe e loro pagine comprese. */
    fun deletePermanently(imageStore: PageImageStore, onDone: () -> Unit) {
        val current = _page.value ?: return
        viewModelScope.launch {
            pageRepository.deletePermanently(current.id).forEach { imageStore.delete(it) }
            onDone()
        }
    }

    /** Mostra o nasconde il titolo quando il database è dentro una pagina. */
    fun setShowEmbeddedTitle(show: Boolean) {
        val current = _page.value ?: return
        val updated = current.copy(showEmbeddedTitle = show)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * **La prima regola**: la proprietà su cui ordinare prima di tutto, o
     * null per toglierla.
     *
     * Togliendo la prima, **le altre salgono di un posto**, col loro verso;
     * senza nessuna si torna all'ordine di creazione. Scegliendo per la prima
     * una proprietà che era già in un'altra regola, quella se ne va:
     * ordinerebbe due volte per la stessa cosa.
     */
    fun setSort(columnId: String?, descending: Boolean) = updateSortRules { rules ->
        when (columnId) {
            // Le altre salgono di un posto.
            null -> rules.drop(1)
            // Se la proprietà era già in un'altra regola, quella se ne va:
            // ordinerebbe due volte per la stessa cosa.
            else -> listOf(SortRuleSpec(columnId, descending)) + rules.drop(1).filter { it.column != columnId }
        }
    }

    /**
     * **La seconda regola** (dal 05/10/2026): fra le righe che per la prima
     * sono pari, l'ordine lo dà questa. null la toglie, e le altre salgono.
     * Senza una prima regola, o sulla sua stessa proprietà, non si mette.
     */
    fun setThenSort(columnId: String?, descending: Boolean) = updateSortRules { rules ->
        when {
            rules.isEmpty() -> rules
            columnId == null -> rules.take(1) + rules.drop(2)
            columnId == rules[0].column -> rules
            else -> rules.take(1) + SortRuleSpec(columnId, descending) + rules.drop(2).filter { it.column != columnId }
        }
    }

    // --- Le regole di ordinamento, quante se ne vogliono (dal 17/10/2026) ---
    //
    // Ognuna si indica con la sua proprietà: in una pagina una proprietà sta
    // in una regola sola.

    /** Una regola nuova, in fondo (conta per ultima), in verso crescente. */
    fun addSortRule(columnId: String) = updateSortRules { rules ->
        if (rules.any { it.column == columnId }) rules else rules + SortRuleSpec(columnId)
    }

    /** Rovescia il verso della regola su [columnId]. */
    fun toggleSortRule(columnId: String) = updateSortRules { rules ->
        rules.map { if (it.column == columnId) it.copy(descending = !it.descending) else it }
    }

    /** Toglie la regola su [columnId]; quelle sotto salgono. */
    fun removeSortRule(columnId: String) = updateSortRules { rules -> rules.filter { it.column != columnId } }

    /** Sposta la regola su [columnId] di un posto: -1 su (conta di più), +1 giù. */
    fun moveSortRule(columnId: String, by: Int) = updateSortRules { rules ->
        val from = rules.indexOfFirst { it.column == columnId }
        val to = from + by
        if (from < 0 || to !in rules.indices) rules else rules.toMutableList().also { java.util.Collections.swap(it, from, to) }
    }

    /** Nessuna regola: le righe tornano nell'ordine di creazione. */
    fun clearSortRules() = updateSortRules { emptyList() }

    /**
     * **"Sort" nel menu di una proprietà** (dal 02/11/2026, chiesto
     * dall'utente: "toccando su Sort mi ordini solo la proprietà che ho
     * selezionato"): la tabella si ordina per [columnId], nel verso scelto.
     * Diventa la prima regola; le altre restano sotto, per le righe pari, e
     * si vedono nella finestra dell'icona in cima.
     */
    fun sortFirstBy(columnId: String, descending: Boolean) = updateSortRules { rules ->
        listOf(SortRuleSpec(columnId, descending)) + rules.filter { it.column != columnId }
    }

    /**
     * **Che valori ha una proprietà**, per le scritte di "Sort" nel suo menu
     * (dal 02/11/2026): i numeri, le durate, le date e le caselle per il loro
     * tipo; una formula e un Rollup per quello che danno; tutto il resto (il
     * nome compreso, con [SORT_BY_NAME]) per come comincia quello che c'è
     * scritto nelle righe che si vedono (`sortKindOfTexts`).
     */
    fun sortKindOf(columnId: String): SortKind {
        val state = _tableState.value
        val column = if (columnId == SORT_BY_NAME) null else state.columns.find { it.id == columnId } ?: return SortKind.TEXT
        val rollups = formulaInputs?.rollups.orEmpty()
        when (column?.type) {
            ColumnType.NUMBER, ColumnType.DURATION -> return SortKind.NUMBER
            ColumnType.DATE, ColumnType.CREATED_TIME, ColumnType.LAST_EDITED_TIME -> return SortKind.DATE
            ColumnType.CHECKBOX -> return SortKind.CHECKBOX
            ColumnType.FORMULA -> {
                val values = state.rows.mapNotNull { state.formulas[it.id to column.id] }.filter {
                    it !is FormulaValue.Empty && it !is FormulaValue.Error && !(it is FormulaValue.Text && it.value.isBlank())
                }
                when {
                    values.isEmpty() -> {}
                    values.all { it is FormulaValue.Num } -> return SortKind.NUMBER
                    values.all { it is FormulaValue.Date } -> return SortKind.DATE
                    values.all { it is FormulaValue.Bool } -> return SortKind.CHECKBOX
                }
            }
            ColumnType.ROLLUP -> {
                val values = state.rows.mapNotNull { rollups[it.id to column.id] }.filterNot { it.isEmpty }
                when {
                    values.isEmpty() -> {}
                    values.all { it.date != null } -> return SortKind.DATE
                    values.all { it.number != null } -> return SortKind.NUMBER
                }
            }
            else -> {}
        }
        val related = _related.value
        return sortKindOfTexts(state.rows.map { sortValueOf(it, column, state.cellValues, rollups, related, state.formulas).text })
    }

    /**
     * Cambia le regole della pagina tutte insieme. Prima si lasciano cadere
     * quelle su proprietà che non ci sono più: invisibili, terrebbero un
     * posto nella fila.
     */
    private fun updateSortRules(change: (List<SortRuleSpec>) -> List<SortRuleSpec>) {
        releaseCheckboxHold()
        val current = _page.value ?: return
        val columns = _tableState.value.columns
        val before = current.sortRules().let { if (columns.isEmpty()) it else it.existingIn(columns) }
        val updated = current.withSortRules(change(before))
        if (updated == current) return
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * La proprietà che fa da colonna nella vista a bacheca. Se non è
     * stata scelta, o se quella scelta è sparita o non si può più usare
     * per raggruppare, si ripiega sulla prima a selezione singola: meglio
     * una bacheca ragionevole che una schermata vuota.
     *
     * **Dal 14/10/2026 si sceglie fra quasi tutte le proprietà**, come per
     * la tabella ([canGroup]): prima solo SELECT, e in Food all'utente veniva
     * offerto solo "Supermercato". Con la selezione multipla una
     * scheda sta nella colonna di ognuno dei suoi tag; nella bacheca le
     * schede non si trascinano, quindi non c'è da decidere cosa vorrebbe
     * dire spostarla.
     */
    fun boardGroupColumn(): DatabaseColumnEntity? = boardGroupLevels().firstOrNull()?.column

    /**
     * **I livelli della bacheca** (dal 28/10/2026): il primo fa le colonne, gli
     * altri le fasce, una dentro l'altra. Senza regole (o con le proprietà
     * cancellate) le colonne sono quelle della prima proprietà a selezione
     * singola, e niente fasce.
     */
    fun boardGroupLevels(): List<GroupLevel> {
        val columns = _tableState.value.columns
        val levels = _page.value?.boardGroupRules().orEmpty().levelsIn(columns)
        if (levels.isNotEmpty()) return levels
        return listOfNotNull(
            columns.firstOrNull { it.type == ColumnType.SELECT || it.type == ColumnType.STATUS }?.let { GroupLevel(it, hideEmpty = BOARD_COLUMNS_HIDE_EMPTY) }
        )
    }

    /**
     * **I livelli dei gruppi della tabella** (dal 28/10/2026, chiesto
     * dall'utente: "la stessa cosa [dei Sort] con il Group"): il primo fa i
     * gruppi, il secondo divide ogni gruppo, e così via. Nessuno = la tabella
     * piatta di sempre: qui non c'è ripiego, sceglierne uno al posto
     * dell'utente vorrebbe dire rimescolargli le righe da solo.
     */
    fun tableGroupLevels(): List<GroupLevel> =
        _page.value?.tableGroupRules().orEmpty().levelsIn(_tableState.value.columns)

    fun groupLevels(board: Boolean): List<GroupLevel> = if (board) boardGroupLevels() else tableGroupLevels()

    /**
     * Le regole come le vede la finestra "Group": quelle su proprietà che ci
     * sono ancora e si raggruppano. Nella bacheca senza regole, la colonna di
     * ripiego compare come prima regola: è quella che si vede.
     */
    fun groupRulesShown(board: Boolean): List<GroupRuleSpec> {
        val page = _page.value ?: return emptyList()
        val columns = _tableState.value.columns
        val rules = page.groupRules(board).filter { rule -> columns.any { it.id == rule.column && it.type.canGroup } }
        if (board && rules.isEmpty()) {
            return boardGroupLevels().map { GroupRuleSpec(it.column.id, it.hideEmpty, it.dateBy, statusGroups = it.statusGroups) }
        }
        return rules
    }

    /** Cambia le regole della tabella o della bacheca e le salva. */
    private fun updateGroupRules(board: Boolean, change: (List<GroupRuleSpec>) -> List<GroupRuleSpec>) {
        val current = _page.value ?: return
        val updated = current.withGroupRules(board, change(groupRulesShown(board)))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * **"Add a group"**: una regola in fondo, cioè un livello in più dentro gli
     * altri. Le colonne della bacheca (la prima) di suo mostrano anche quelle
     * vuote, come sempre; i gruppi della tabella e le fasce no.
     */
    fun addGroupRule(board: Boolean, columnId: String) = updateGroupRules(board) { rules ->
        if (rules.any { it.column == columnId }) rules
        else rules + GroupRuleSpec(columnId, hideEmpty = if (board && rules.isEmpty()) BOARD_COLUMNS_HIDE_EMPTY else true)
    }

    /** Una regola cambia proprietà; se quella era già in un'altra regola, le due si scambiano. */
    fun setGroupRuleColumn(board: Boolean, columnId: String, newColumnId: String) = updateGroupRules(board) { rules ->
        val other = rules.indexOfFirst { it.column == newColumnId }
        rules.map { rule ->
            when {
                // Un'altra proprietà ha altri gruppi: "Date by" e l'ordine ripartono da capo.
                rule.column == columnId -> rule.copy(column = newColumnId, dateBy = DateGroupBy(), order = GroupOrder.MANUAL, manual = emptyList(), collapsed = emptyList())
                other >= 0 && rule.column == newColumnId -> rule.copy(column = columnId, dateBy = DateGroupBy(), order = GroupOrder.MANUAL, manual = emptyList(), collapsed = emptyList())
                else -> rule
            }
        }
    }

    /** Sposta una regola di un posto (-1 su, +1 giù): conta prima o dopo. */
    fun moveGroupRule(board: Boolean, columnId: String, delta: Int) = updateGroupRules(board) { rules ->
        val from = rules.indexOfFirst { it.column == columnId }
        val to = from + delta
        if (from < 0 || to !in rules.indices) rules
        else rules.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun removeGroupRule(board: Boolean, columnId: String) = updateGroupRules(board) { rules -> rules.filter { it.column != columnId } }

    fun removeAllGroupRules(board: Boolean) = updateGroupRules(board) { emptyList() }

    /** "Hide empty groups" di un livello: i suoi gruppi senza nemmeno una pagina si nascondono. */
    fun setGroupRuleHideEmpty(board: Boolean, columnId: String, hide: Boolean) = updateGroupRules(board) { rules ->
        rules.map { if (it.column == columnId) it.copy(hideEmpty = hide) else it }
    }

    /**
     * **"Date by"** di un livello per data (dal 21/10/2026): giorni,
     * settimane, mesi o anni, e da quale parte si comincia.
     */
    fun setGroupRuleDateBy(board: Boolean, columnId: String, by: DateGroupBy) = updateGroupRules(board) { rules ->
        rules.map { if (it.column == columnId) it.copy(dateBy = by) else it }
    }

    /** Una Status raggruppata per To-do, In progress e Complete, o per etichetta (dal 01/12/2026). */
    fun setGroupRuleStatusGroups(board: Boolean, columnId: String, byGroup: Boolean) = updateGroupRules(board) { rules ->
        rules.map { if (it.column == columnId) it.copy(statusGroups = byGroup, manual = emptyList()) else it }
    }

    /** **"Sort groups"** di un livello (dal 28/10/2026): a mano, crescente o decrescente. */
    fun setGroupRuleOrder(board: Boolean, columnId: String, order: GroupOrder) = updateGroupRules(board) { rules ->
        rules.map { if (it.column == columnId) it.copy(order = order) else it }
    }

    /** I gruppi di un livello nell'ordine in cui li si è trascinati (le loro chiavi). */
    fun setGroupRuleManual(board: Boolean, columnId: String, keys: List<String>) = updateGroupRules(board) { rules ->
        rules.map { if (it.column == columnId) it.copy(order = GroupOrder.MANUAL, manual = keys.distinct()) else it }
    }

    /** Un gruppo chiuso o riaperto con la sua freccia: resta così (vedi `GroupRuleSpec.collapsed`). */
    fun setGroupCollapsed(board: Boolean, columnId: String, key: String, collapsed: Boolean) = updateGroupRules(board) { rules ->
        rules.map { rule ->
            if (rule.column != columnId) rule
            else rule.copy(collapsed = if (collapsed) (rule.collapsed + key).distinct() else rule.collapsed - key)
        }
    }

    /** "Hide New" della bacheca (dal 26/10/2026): niente "+ New" sotto le schede. */
    fun setBoardHideNew(hide: Boolean) {
        val current = _page.value ?: return
        val updated = current.copy(boardHideNew = hide)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * **Il testo lungo nelle celle** (dal 30/09/2026) di questa vista: tre
     * puntini, colonna allargata o a capo (vedi `CellOverflow`).
     */
    /** **"Load limit"** di questa vista (dal 23/11/2026): vedi `PageEntity.loadLimit`. */
    fun setLoadLimit(limit: Int) {
        val current = _page.value ?: return
        val updated = current.copy(viewHiddenColumnIds = withLoadLimit(current.viewHiddenColumnIds, limit))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    fun setCellOverflow(mode: CellOverflow) {
        val current = _page.value ?: return
        val updated = current.copy(cellOverflow = mode.code)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * **Rinomina la proprietà principale** (dal 18/10/2026, chiesto
     * dall'utente): la colonna "Aa Name" di questo database. Vuoto torna a
     * "Name". Si scrive nel database, anche da una vista collegata.
     */
    fun renameNameColumn(title: String) {
        val pageId = dataPageId ?: return
        val clean = title.replace("\n", " ").trim().ifEmpty { null }
        viewModelScope.launch { pageRepository.setNameColumnTitle(pageId, clean) }
    }

    /**
     * **"Hide icon"** (dal 27/10/2026, chiesto dall'utente), tenendo premuta
     * l'intestazione: l'icona accanto al nome di una proprietà ([columnId]),
     * o il suo "Aa" per la proprietà principale (null), si nasconde o torna.
     * Sta nel database: anche le viste collegate la seguono.
     */
    fun setPropertyIconHidden(columnId: String?, hidden: Boolean) {
        if (columnId == null) {
            val pageId = dataPageId ?: return
            viewModelScope.launch { pageRepository.setHideNameIcon(pageId, hidden) }
        } else {
            val column = rawColumn(columnId) ?: return
            viewModelScope.launch { repository.updateColumn(column.copy(hideIcon = hidden)) }
        }
    }

    /** **"Freeze first column"** della tabella (dal 08/10/2026), di questa vista. */
    fun setFreezeFirstColumn(freeze: Boolean) {
        val current = _page.value ?: return
        val updated = current.copy(freezeFirstColumn = freeze)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** **"Cell spoiler"** (dal 13/11/2026): acceso, un tocco su una cella la copre o la scopre (vedi `CellSpoiler.kt`). */
    fun setCellSpoiler(on: Boolean) {
        val pageId = _page.value?.id ?: return
        viewModelScope.launch { pageRepository.updatePageParagraph(pageId) { it.copy(cellSpoiler = on.takeIf { on }) } }
    }

    /**
     * **"Full width"** del database aperto a tutta pagina sul PC (dal 08/12/2026, chiesto dall'utente, come le
     * pagine): spento, il database sta in una colonna al centro (`pageInsetFor`).
     */
    fun setFullWidth(on: Boolean) {
        val pageId = _page.value?.id ?: return
        viewModelScope.launch { pageRepository.updatePageParagraph(pageId) { it.copy(fullWidth = if (on) null else false) } }
    }

    /** **"Diagonal headers"** (dal 01/12/2026): i nomi delle colonne inclinati, come in Excel (vedi `DiagonalHeaders.kt`). */
    /** "Hide No …" della bacheca (dal 03/12/2026): niente colonna delle schede senza valore. */
    fun setBoardHideNoValue(hide: Boolean) {
        val pageId = _page.value?.id ?: return
        viewModelScope.launch { pageRepository.updatePageParagraph(pageId) { it.copy(boardHideNoValue = hide.takeIf { hide }) } }
    }

    fun setDiagonalHeaders(on: Boolean) {
        val pageId = _page.value?.id ?: return
        viewModelScope.launch { pageRepository.updatePageParagraph(pageId) { it.copy(diagonalHeaders = on.takeIf { on }) } }
    }

    /** Copre o scopre la cella [columnKey] della riga [rowId] (Name = `NAME_COLUMN_KEY`). */
    fun toggleCellCover(rowId: String, columnKey: String) {
        val pageId = _page.value?.id ?: return
        val key = coverKey(rowId, columnKey)
        viewModelScope.launch {
            pageRepository.updatePageParagraph(pageId) {
                val cells = it.coveredCells.orEmpty()
                it.copy(coveredCells = (if (key in cells) cells - key else cells + key).ifEmpty { null })
            }
        }
    }

    /**
     * Copre o scopre per intero la colonna [columnKey] (dal 24/11/2026, vedi `CellSpoiler.kt`): le sue celle
     * scoperte una a una tornano tutte come la colonna.
     */
    fun toggleColumnCover(columnKey: String) {
        val pageId = _page.value?.id ?: return
        viewModelScope.launch {
            pageRepository.updatePageParagraph(pageId) {
                val columns = it.coveredColumns.orEmpty()
                it.copy(
                    coveredColumns = (if (columnKey in columns) columns - columnKey else columns + columnKey).ifEmpty { null },
                    coveredCells = it.coveredCells.orEmpty().filterNot { cell -> cell.endsWith("/$columnKey") }.ifEmpty { null }
                )
            }
        }
    }

    /** **"Freeze first row"**: la riga dei titoli resta in cima, di questa vista. */
    fun setFreezeFirstRow(freeze: Boolean) {
        val current = _page.value ?: return
        val updated = current.copy(freezeFirstRow = freeze)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** **"Color columns"** della bacheca (dal 30/09/2026): ogni colonna del colore del suo tag. */
    fun setColorBoardCards(color: Boolean) {
        val current = _page.value ?: return
        val updated = current.copy(colorBoardCards = color)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * La proprietà data che colloca le righe nel calendario. Stessa
     * logica di ripiego della bacheca: se non è stata scelta, o se
     * quella scelta è sparita o non è più una data, si usa la prima
     * adatta.
     */
    fun calendarDateColumn(): DatabaseColumnEntity? {
        val columns = _tableState.value.columns
        val chosen = _page.value?.calendarDateColumnId?.let { id ->
            columns.find { it.id == id }
        }
        return chosen?.takeIf { it.type == ColumnType.DATE }
            ?: columns.firstOrNull { it.type == ColumnType.DATE }
    }

    fun setTimelineZoom(zoom: TimelineZoom) {
        val current = _page.value ?: return
        val updated = current.copy(timelineZoom = zoom)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    fun setCalendarMode(mode: CalendarMode) {
        val current = _page.value ?: return
        val updated = current.copy(calendarMode = mode)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    fun setCalendarDateColumn(columnId: String) {
        val current = _page.value ?: return
        val updated = current.copy(calendarDateColumnId = columnId)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * **"Color blocks as"** (dal 29/12/2026, chiesto dall'utente): la proprietà Select o Color cell che dà il colore
     * ai blocchi del calendario. Null = "One by one", anche se quella scelta è sparita o ha cambiato tipo.
     */
    fun calendarColorColumn(): DatabaseColumnEntity? {
        val id = _page.value?.calendarColorColumnId ?: return null
        return _tableState.value.columns.find { it.id == id }?.takeIf { it.type == ColumnType.SELECT || it.type == ColumnType.COLOR }
    }

    /** [columnId] null = "One by one": i colori scelti evento per evento restano sulle righe e tornano. */
    fun setCalendarColorColumn(columnId: String?) {
        val current = _page.value ?: return
        val updated = current.copy(calendarColorColumnId = columnId)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** Aggiunge una riga già datata: creandola su un giorno ci si aspetta che ci resti. */
    /**
     * Mette una pagina su un giorno del calendario, **creando al volo
     * la proprietà data se non c'è**.
     *
     * Un database appena creato non ha una proprietà data, e prima il
     * calendario si rifiutava di disegnarsi finché non la si creava a
     * mano. Ma chi tocca un giorno ha già detto tutto quello che
     * serve: vuole una pagina, in quel giorno. La proprietà è
     * l'impalcatura che serve a noi, non una decisione da chiedergli.
     */
    fun addRowOnDateCreatingColumn(dateMillis: Long, templateId: String? = DEFAULT_TEMPLATE) {
        val pageId = dataPageId ?: return
        val existing = calendarDateColumn()
        if (existing != null) {
            addRowOnDate(existing.id, dateMillis, templateId)
            return
        }
        val template = templateOf(templateId)
        // Stesso criterio di addColumn per l'indice: uno più del
        // massimo, non il numero di colonne.
        val nextIndex = nextColumnIndex()
        val column = DatabaseColumnEntity(
            pageId = pageId,
            name = "Date",
            type = ColumnType.DATE,
            orderIndex = nextIndex
        )
        viewModelScope.launch {
            repository.addColumn(column)
            val row = DatabaseRowEntity(pageId = pageId, orderIndex = nextRowIndex())
            keepVisibleWhileSearching(row.id)
            repository.addRow(row)
            applyRowTemplate(row.id, template)
            repository.setCellValue(row.id, column.id, dateMillis.toString())
        }
        // La vista deve usare proprio questa, non "la prima data che
        // trova": se domani se ne aggiunge un'altra, il calendario non
        // deve cambiare colonna sotto i piedi.
        setCalendarDateColumn(column.id)
    }

    fun addRowOnDate(columnId: String, dateMillis: Long, templateId: String? = DEFAULT_TEMPLATE) {
        val pageId = dataPageId ?: return
        val template = templateOf(templateId)
        viewModelScope.launch {
            val row = DatabaseRowEntity(pageId = pageId, orderIndex = nextRowIndex())
            keepVisibleWhileSearching(row.id)
            repository.addRow(row)
            applyRowTemplate(row.id, template)
            repository.setCellValue(row.id, columnId, dateMillis.toString())
            fillFilterValue(row.id, skip = setOf(columnId))
        }
    }

    /**
     * **Salva un evento del calendario** (dal 30/09/2026, il time-blocking
     * come Google Calendar): la finestra rapida o "More options".
     *
     * Nuovo (`rowId` null): una riga col nome, la data (`dateValue`, già nel
     * formato della cella) e il colore; la proprietà data si crea al volo se
     * non c'è, come toccando un giorno. Una riga che c'è già ("Edit event"):
     * si scrive solo quello che è cambiato, così una riga lasciata com'era non
     * risulta modificata adesso.
     */
    fun saveEvent(rowId: String?, title: String, dateValue: String, color: String?) {
        val pageId = dataPageId ?: return
        val existingColumn = calendarDateColumn()
        val column = existingColumn ?: DatabaseColumnEntity(
            pageId = pageId,
            name = "Date",
            type = ColumnType.DATE,
            orderIndex = nextColumnIndex()
        )
        val state = _tableState.value
        val template = if (rowId == null) defaultRowTemplateId() else null
        viewModelScope.launch {
            if (existingColumn == null) repository.addColumn(column)
            if (rowId != null) {
                val row = state.rows.find { it.id == rowId }
                val oldValue = state.cellValues[rowId to column.id].orEmpty()
                if (row == null || row.title != title) repository.setRowTitle(rowId, title)
                if (oldValue != dateValue) repository.setCellValue(rowId, column.id, dateValue)
                if (row == null || row.eventColor != color) repository.setRowEventColor(rowId, color)
            } else {
                val row = DatabaseRowEntity(pageId = pageId, title = title, orderIndex = nextRowIndex(), eventColor = color)
                keepVisibleWhileSearching(row.id)
                repository.addRow(row)
                applyRowTemplate(row.id, template, title)
                repository.setCellValue(row.id, column.id, dateValue)
                fillFilterValue(row.id, skip = setOf(column.id))
            }
        }
        // Come toccando un giorno: la vista usa proprio la proprietà appena nata.
        if (existingColumn == null) setCalendarDateColumn(column.id)
    }

    /**
     * **Il colore di un evento** dalle sue azioni (dal 21/12/2026, come nel clic destro di Google Calendar); null quello
     * di sempre. Ctrl+Z rimette quello di prima e Ctrl+Y di nuovo questo (chiesto dall'utente).
     */
    fun setEventColor(rowId: String, color: String?) {
        val before = _tableState.value.rows.find { it.id == rowId }?.eventColor
        if (before == color) return
        fun paint(value: String?) = viewModelScope.launch { repository.setRowEventColor(rowId, value) }
        paint(color)
        rememberChange(TableChange(undo = { paint(before) }, redo = { paint(color) }))
    }

    /** Quali volte di un evento che si ripete sposta il trascinamento di una (dal 21/12/2026, come su Google Calendar). */
    enum class RepeatScope { THIS, FOLLOWING, ALL }

    /** Uno spostamento alla volta, anche con Ctrl+Z e Ctrl+Y premuti in fretta: la copia di un evento nasce dopo. */
    private val eventMoves = Mutex()

    /**
     * **Un evento trascinato nella Week** (dal 21/12/2026, chiesto dall'utente): [occurrence], la volta lasciata
     * [minutes] minuti più in là. Se si ripete, [scope] dice quali volte, come su Google Calendar: "This event" ne fa una
     * riga a parte, copiata dalla sua con la pagina, e la regola quel giorno la salta; "This and following events" finisce
     * la regola il giorno prima e una copia riparte da qui; "All events" sposta la regola intera. Ctrl+Z e Ctrl+Y lo
     * tolgono e lo rimettono (chiesto dall'utente), copia compresa.
     */
    fun moveEvent(row: DatabaseRowEntity, occurrence: DateRange, minutes: Long, scope: RepeatScope, imageStore: PageImageStore) {
        val column = calendarDateColumn() ?: return
        val before = _tableState.value.cellValues[row.id to column.id].orEmpty()
        val stored = parseDateRange(before) ?: return
        val zone = com.gabriele.notionlocal.data.settings.AppSettings.zoneId
        val rule = stored.recurrence
        val day = occurrence.start.toLocalDate()
        val first = stored.start.toLocalDate()
        // La volta trascinata, con gli avvisi della riga: quella del calendario non li ha.
        val shown = occurrence.copy(notify = stored.notify, reminders = stored.reminders)
        val (series, copy) = when {
            rule == null || scope == RepeatScope.ALL || (scope == RepeatScope.FOLLOWING && day == first) ->
                stored.movedWith(occurrence, minutes, zone) to null
            scope == RepeatScope.THIS ->
                stored.copy(recurrence = rule.copy(skipped = rule.skipped + day)) to
                    shown.copy(recurrence = null).movedBy(minutes, zone)
            else -> {
                // "Dopo tante volte": la copia fa quelle che restavano, contando anche le saltate.
                val end = (rule.end as? RecurrenceEnd.AfterCount)?.let { count ->
                    val done = rule.copy(skipped = emptySet()).occurrences(first, first, day.minusDays(1)).size
                    RecurrenceEnd.AfterCount((count.count - done).coerceAtLeast(1))
                } ?: rule.end
                stored.copy(recurrence = rule.copy(end = RecurrenceEnd.OnDate(day.minusDays(1).toEpochDay()))) to
                    shown.copy(recurrence = rule.copy(end = end, skipped = rule.skipped.filterTo(HashSet()) { it > day }))
                        .movedWith(occurrence, minutes, zone)
            }
        }
        val after = series.cellValue()
        var copyId: String? = null
        fun locked(change: suspend () -> Unit) = viewModelScope.launch { eventMoves.withLock { change() } }
        val apply = {
            locked {
                repository.setCellValue(row.id, column.id, after)
                if (copy != null) copyId = pageRepository.copyRow(row.id, mapOf(column.id to copy.cellValue())) { imageStore.copy(it) }
            }
        }
        apply()
        rememberChange(TableChange(undo = {
            locked {
                repository.setCellValue(row.id, column.id, before)
                copyId?.let { id -> repository.rowById(id)?.let { deleteEventCopy(it, imageStore) } }
                copyId = null
            }
        }, redo = { apply() }))
    }

    /** La copia di un evento tolta con Ctrl+Z: era nata col trascinamento, e se ne va con la sua pagina come "Delete". */
    private suspend fun deleteEventCopy(row: DatabaseRowEntity, imageStore: PageImageStore) {
        val pageId = repository.deleteRow(row) ?: return
        pageRepository.deleteRowPage(pageId).forEach { imageStore.delete(it) }
    }

    /**
     * Sceglie la proprietà delle colonne della bacheca: diventa la prima
     * regola. Se faceva già delle fasce, da lì se ne va: dividere per lo
     * stesso valore non darebbe niente.
     */
    fun setBoardGroupColumn(columnId: String) = updateGroupRules(board = true) { rules ->
        val first = rules.firstOrNull()
        val rest = rules.drop(1).filter { it.column != columnId }
        if (first?.column == columnId) rules
        else listOf(GroupRuleSpec(columnId, hideEmpty = first?.hideEmpty ?: BOARD_COLUMNS_HIDE_EMPTY)) + rest
    }

    fun setLayout(layout: DatabaseLayout) {
        val current = _page.value ?: return
        val updated = current.copy(databaseLayout = layout)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** Le impostazioni del grafico di questa vista (la vista Chart, dal 28/09/2026). */
    fun setChartSettings(settings: ChartSettings) {
        val current = _page.value ?: return
        val updated = current.copy(chartSettings = encodeChartSettings(settings))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** Cosa mostrano le schede della galleria: niente, la copertina o il testo. */
    fun setGalleryCardPreview(preview: GalleryCardPreview) {
        val current = _page.value ?: return
        val paragraph = PageParagraph.parse(current.paragraphJson)
        val updated = current.copy(
            galleryCardPreview = preview,
            paragraphJson = if (paragraph.galleryPreviewColumn == null) current.paragraphJson
            else PageParagraph.encode(paragraph.copy(galleryPreviewColumn = null))
        )
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** La proprietà Image [columnId] come anteprima delle schede (dal 02/12/2026): vedi `PageParagraph.galleryPreviewColumn`. */
    fun setGalleryImageColumn(columnId: String) {
        val current = _page.value ?: return
        val updated = current.copy(
            galleryCardPreview = GalleryCardPreview.PAGE_COVER,
            paragraphJson = PageParagraph.encode(PageParagraph.parse(current.paragraphJson).copy(galleryPreviewColumn = columnId))
        )
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** Quanto sono grandi le schede della galleria. */
    fun setGalleryCardSize(size: GalleryCardSize) {
        val current = _page.value ?: return
        val updated = current.copy(galleryCardSize = size)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    fun updateTitle(newTitle: String) {
        val current = _page.value ?: return
        val updated = current.copy(title = newTitle)
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    fun addColumn(
        name: String,
        type: ColumnType,
        optionsJson: String = "[]",
        /** Solo per una Relation: il nome della gemella nell'altro database, se vale nei due sensi. */
        twoWayName: String? = null
    ) {
        val pageId = dataPageId ?: return
        val nextIndex = nextColumnIndex()
        viewModelScope.launch {
            val column = DatabaseColumnEntity(
                pageId = pageId,
                name = name,
                type = type,
                optionsJson = statusOptionsOr(type, optionsJson),
                orderIndex = nextIndex
            )
            if (type == ColumnType.RELATION) repository.addRelationColumn(column, twoWayName) else repository.addColumn(column)
        }
    }

    /**
     * "Edit property" o "Change type" che finisce su una Relation: nome,
     * database (in `optionsJson`) e "Show on …" in un colpo solo.
     * [twoWayName] è il nome della gemella, o null se vale in un senso solo.
     */
    fun updateRelationColumn(columnId: String, name: String, optionsJson: String, twoWayName: String?) {
        val column = rawColumn(columnId) ?: return
        viewModelScope.launch {
            repository.updateRelationColumn(
                column.copy(name = name, type = ColumnType.RELATION, optionsJson = optionsJson),
                twoWayName
            )
        }
    }

    /**
     * **Una Status senza etichette** (nuova, o da un tipo che non ne aveva) prende le tre di Notion, una per
     * gruppo: senza, la cella non avrebbe niente da scegliere. Le etichette di una Select restano, in To-do.
     */
    private fun statusOptionsOr(type: ColumnType, optionsJson: String): String {
        if (type != ColumnType.STATUS || optionsOf(optionsJson).isNotEmpty()) return optionsJson
        return json.encodeToString(defaultStatusOptions(DbStrings.statusNotStarted, DbStrings.statusInProgress, DbStrings.statusDone))
    }

    private fun optionsOf(optionsJson: String): List<SelectOption> =
        runCatching { json.decodeFromString<List<SelectOption>>(optionsJson) }.getOrDefault(emptyList())

    /** Il gruppo di un'etichetta di una Status (dal 01/12/2026): To-do, In progress o Complete. */
    fun setSelectOptionGroup(columnId: String, label: String, group: StatusGroup) {
        updateOptions(columnId) { options ->
            options.map { if (it.label == label) it.copy(group = group.name.takeIf { group != StatusGroup.TODO }) else it }
        }
    }

    /** "Show as checkbox" di una Status (dal 01/12/2026): la cella è una casella. */
    fun setStatusAsCheckbox(column: DatabaseColumnEntity, checkbox: Boolean) {
        val current = rawColumn(column.id) ?: return
        if (current.type != ColumnType.STATUS) return
        viewModelScope.launch { repository.updateColumn(current.copy(numberDisplay = STATUS_AS_CHECKBOX.takeIf { checkbox })) }
    }

    /**
     * Il numero d'ordine di una colonna nuova. Uno più del massimo, non il
     * numero di colonne: dopo aver eliminato una colonna in mezzo, contarle
     * darebbe un indice già occupato, e due colonne con lo stesso indice non
     * si possono riordinare (lo scambio non cambierebbe nulla).
     *
     * Conta anche Name (dal 29/09/2026): spostata in fondo, la proprietà
     * nuova nasce lo stesso all'estrema destra, accanto al "+" che si è
     * toccato.
     */
    private fun nextColumnIndex(): Int =
        maxOf(
            _tableState.value.columns.maxOfOrNull { it.orderIndex } ?: -1,
            _dataPage.value?.nameColumnOrder ?: -1
        ) + 1

    /**
     * Il nome nuovo di una proprietà, scritto nella riga in cima al suo menu
     * (dal 27/10/2026, come su Notion): solo il nome, il resto com'è.
     */
    fun renameColumn(columnId: String, name: String) {
        val column = rawColumn(columnId) ?: return
        if (column.name == name) return
        // Le formule che la leggono, prop("Vecchio"), leggono il nome nuovo (dal 28/10/2026).
        val formulas = rawColumns.filter { it.type == ColumnType.FORMULA && it.id != columnId }.mapNotNull { formula ->
            val config = FormulaConfig.parse(formula.optionsJson)
            val renamed = FormulaEngine.renameProperty(config.expression, column.name, name)
            if (renamed == config.expression) null else formula.copy(optionsJson = FormulaConfig.encode(config.copy(expression = renamed)))
        }
        viewModelScope.launch {
            repository.updateColumn(column.copy(name = name))
            formulas.forEach { repository.updateColumn(it) }
        }
    }

    /** La formula di una proprietà Formula: vale per tutte le righe. */
    fun setFormula(columnId: String, expression: String) {
        viewModelScope.launch { repository.setColumnOptions(columnId, FormulaConfig.encode(FormulaConfig(expression))) }
    }

    /**
     * **L'anteprima della finestra della formula**: il risultato di
     * [expression] nella riga [rowId] (o nella prima), come se fosse la
     * formula della colonna [columnId] (null: una proprietà che non c'è ancora).
     */
    fun previewFormula(columnId: String?, expression: String, rowId: String?): FormulaPreview? {
        val inputs = formulaInputs ?: return null
        val row = inputs.rows.find { it.id == rowId } ?: inputs.rows.firstOrNull() ?: return null
        val id = columnId ?: PREVIEW_COLUMN_ID
        val options = FormulaConfig.encode(FormulaConfig(expression))
        val columns = if (inputs.columns.any { it.id == id }) {
            inputs.columns.map { if (it.id == id) it.copy(type = ColumnType.FORMULA, optionsJson = options) else it }
        } else {
            inputs.columns + DatabaseColumnEntity(id = id, pageId = row.pageId, name = id, type = ColumnType.FORMULA, optionsJson = options)
        }
        val value = FormulaEngine.computeAll(
            columns, listOf(row), inputs.cells, inputs.rollups, inputs.related, inputs.nameTitles,
            System.currentTimeMillis(), com.gabriele.notionlocal.data.settings.AppSettings.zoneId,
            RollupFormatting.formatter, com.gabriele.notionlocal.data.settings.AppSettings.language.locale
        )[row.id to id] ?: FormulaValue.Empty
        return FormulaPreview(row, value)
    }

    private fun computeFormulas(
        columns: List<DatabaseColumnEntity>,
        rows: List<DatabaseRowEntity>,
        cells: Map<Pair<String, String>, String>,
        rollups: Map<Pair<String, String>, RollupValue>,
        related: Map<String, DatabaseSnapshot>,
        nameTitles: Set<String>
    ): Map<Pair<String, String>, FormulaValue> = FormulaEngine.computeAll(
        columns, rows, cells, rollups, related, nameTitles,
        System.currentTimeMillis(), com.gabriele.notionlocal.data.settings.AppSettings.zoneId,
        RollupFormatting.formatter, com.gabriele.notionlocal.data.settings.AppSettings.language.locale
    )

    /** Quello che le formule hanno letto l'ultima volta: per l'anteprima, senza rileggere il database. */
    @Volatile
    private var formulaInputs: FormulaInputs? = null

    private class FormulaInputs(
        val columns: List<DatabaseColumnEntity>,
        val rows: List<DatabaseRowEntity>,
        val cells: Map<Pair<String, String>, String>,
        val rollups: Map<Pair<String, String>, RollupValue>,
        val related: Map<String, DatabaseSnapshot>,
        val nameTitles: Set<String>
    )

    fun deleteColumn(column: DatabaseColumnEntity) {
        // Una Relation nei due sensi si porta via la gemella.
        viewModelScope.launch {
            repository.deleteColumnWithTwin(rawColumn(column.id) ?: column)
            // Era quella che dava il nome alle righe: i nomi restano quelli di adesso, e Name torna a vedersi.
            val data = _dataPage.value ?: return@launch
            if (data.titleColumnId() == column.id) {
                pageRepository.setTitleColumn(data.id, null)
                pageRepository.setNameHidden(data.id, false)
                _page.value?.takeIf { it.id != data.id }?.let { setNameHidden(false) }
            }
        }
    }

    // --- **La proprietà principale come le altre** (dal 13/11/2026, vedi `TitleColumn.kt`) ---

    /** Name nascosta o no in questa vista ("Hide" nel suo menu, o "Property visibility"). */
    fun setNameHidden(hidden: Boolean) {
        val page = _page.value ?: return
        _page.value = page.copy(viewHiddenColumnIds = withNameHidden(page.viewHiddenColumnIds, hidden))
        viewModelScope.launch { pageRepository.setNameHidden(page.id, hidden) }
    }

    /**
     * **"Change type" sulla proprietà principale** (dal 13/11/2026, chiesto
     * dall'utente): una colonna vera di quel tipo, chiamata [name], al posto di
     * Name e coi nomi delle righe scritti dentro; Name si nasconde, e da qui in
     * poi ogni riga si chiama come il valore della colonna (vedi `TitleColumn.kt`).
     * Una colonna a tag nasce coi nomi come tag.
     */
    fun convertNameColumn(name: String, type: ColumnType, optionsJson: String, number: NumberSettings?) {
        val data = _dataPage.value ?: return
        val view = _page.value ?: return
        val before = rawColumns.sortedBy { it.orderIndex }
        val index = nextColumnIndex()
        _page.value = view.copy(viewHiddenColumnIds = withNameHidden(view.viewHiddenColumnIds, true))
        viewModelScope.launch {
            val tags = type.isTag
            val options = if (tags && (optionsJson.isBlank() || optionsJson == "[]")) {
                val labels = repository.rowTitles(data.id).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                json.encodeToString(labels.mapIndexed { i, label -> SelectOption(label = label, color = TAG_COLORS[i % TAG_COLORS.size].hex) })
            } else {
                optionsJson
            }
            val made = DatabaseColumnEntity(pageId = data.id, name = name, type = type, optionsJson = options, orderIndex = index)
            val column = number?.let { made.withNumberSettings(it) } ?: made
            repository.addColumn(column)
            repository.fillFromTitles(data.id, column.id)
            // Al posto di Name, che le sta subito dopo (nascosta).
            val keys = tableKeys(before, data.nameColumnOrder).toMutableList()
            keys.add(keys.indexOf(NAME_COLUMN_KEY), column.id)
            val all = before + column
            val changed = keys.filterNot { it == NAME_COLUMN_KEY }.mapIndexedNotNull { i, id ->
                all.find { it.id == id }?.takeIf { it.orderIndex != i }?.copy(orderIndex = i)
            }
            repository.reorderColumns(changed, data.id, nameOrderAt(keys.indexOf(NAME_COLUMN_KEY)))
            pageRepository.setTitleColumn(data.id, column.id)
            pageRepository.setNameHidden(data.id, true)
            if (view.id != data.id) pageRepository.setNameHidden(view.id, true)
            repository.syncTitles(data.id)
        }
    }

    /**
     * Nasconde o rimostra una colonna nella tabella.
     *
     * È l'alternativa mite a cancellarla: la colonna sparisce dalla
     * griglia ma le celle restano scritte, quindi rimostrandola si
     * ritrova tutto. Su un telefono conta parecchio — la tabella scorre
     * in orizzontale, e togliere di mezzo due colonne che non servono
     * ora è l'unico modo per vedere quelle che servono senza trascinare.
     */
    fun setColumnHidden(columnId: String, hidden: Boolean) {
        val page = _page.value
        if (page?.sourceDatabaseId != null) {
            // Vista collegata: nascosta **qui**, non nel database.
            val now = page.viewHiddenColumns()
            setViewHidden(if (hidden) now + columnId else now - columnId)
            return
        }
        val column = rawColumn(columnId) ?: return
        if (column.hidden == hidden) return
        viewModelScope.launch { repository.updateColumn(column.copy(hidden = hidden)) }
    }

    /** Le proprietà nascoste di una vista collegata: la vista si ridisegna subito. */
    private fun setViewHidden(ids: Set<String>) {
        val page = _page.value ?: return
        _page.value = page.copy(viewHiddenColumnIds = ids.joinToString(",").ifEmpty { null })
        viewModelScope.launch { pageRepository.setViewHiddenColumns(page.id, ids) }
    }

    /** Nasconde o rimostra tutte le colonne in un colpo solo. */
    fun setAllColumnsHidden(hidden: Boolean) {
        val view = _page.value
        if (view?.sourceDatabaseId != null) {
            // Name resta com'è: si nasconde e si mostra da sola.
            val name = if (view.nameColumnHidden()) setOf(NAME_COLUMN_KEY) else emptySet()
            setViewHidden((if (hidden) rawColumns.map { it.id }.toSet() else emptySet()) + name)
            return
        }
        val columns = rawColumns.filter { it.hidden != hidden }
        if (columns.isEmpty()) return
        viewModelScope.launch {
            columns.forEach { repository.updateColumn(it.copy(hidden = hidden)) }
        }
    }

    /**
     * Rinomina una colonna e/o ne cambia il tipo (e le opzioni, se è una
     * colonna a selezione).
     *
     * I valori già scritti nelle celle **non** vengono toccati: sono
     * salvati come testo, quindi cambiare tipo li reinterpreta invece di
     * cancellarli. Chi passa da Testo a Numero si ritrova le celle non
     * numeriche così com'erano, e tornando indietro le ritrova intatte —
     * meglio che perderle per un tipo sbagliato scelto per errore.
     */
    fun updateColumn(
        columnId: String,
        name: String,
        type: ColumnType,
        optionsJson: String,
        /** Solo per una colonna Number: formato, cifre, barra o anello (vedi `NumberSettings`). */
        number: NumberSettings? = null,
        /** Solo per una colonna Duration: fino a quale unità si scrive (vedi `DurationUnit`). */
        duration: DurationUnit? = null
    ) {
        val column = rawColumn(columnId) ?: return
        viewModelScope.launch {
            val renamed = column.copy(name = name, type = type, optionsJson = statusOptionsOr(type, optionsJson))
            val withNumber = number?.let { renamed.withNumberSettings(it) } ?: renamed
            // Le colonne Date non hanno più un formato loro (dal 16/10/2026):
            // quello che restava della scelta di prima se ne va.
            val withDate = if (type == ColumnType.DATE) withNumber.copy(dateFormat = null, timeFormat = null) else withNumber
            // Fino ai minuti è com'è di suo: non serve scriverlo.
            repository.updateColumn(
                duration?.let { withDate.copy(durationFormat = it.takeIf { unit -> unit != DurationUnit.MINUTES }?.name) } ?: withDate
            )
            // La colonna dei nomi (vedi `TitleColumn.kt`): le righe si chiamano come il valore letto col tipo nuovo.
            _dataPage.value?.takeIf { it.titleColumnId() == columnId }?.let { repository.syncTitles(it.id) }
        }
    }

    /**
     * **Il calcolo in fondo a una colonna** di questa vista ("Calculate"), o
     * null per toglierlo. `key` è l'id della colonna, o `NAME_CALCULATION_KEY`.
     */
    fun setCalculation(key: String, calculation: Calculation?) {
        val current = _page.value ?: return
        val calcs = parseViewCalculations(current.viewCalculations).toMutableMap()
        if (calculation == null) calcs.remove(key) else calcs[key] = calculation
        val alignments = parseCalculationAlignments(current.viewCalculations)
        val subRows = parseCalculationSubRows(current.viewCalculations)
        val updated = current.copy(viewCalculations = encodeViewCalculations(calcs, alignments, subRows))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * "Include sub rows" nella finestra di "Calculate" (dal 29/09/2026): se il
     * calcolo di questa colonna conta anche le sotto-righe. Di suo no.
     */
    fun setCalculationSubRows(key: String, include: Boolean) {
        val current = _page.value ?: return
        val calcs = parseViewCalculations(current.viewCalculations)
        val alignments = parseCalculationAlignments(current.viewCalculations)
        val subRows = parseCalculationSubRows(current.viewCalculations).let { if (include) it + key else it - key }
        val updated = current.copy(viewCalculations = encodeViewCalculations(calcs, alignments, subRows))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** Dove sta il risultato del calcolo di una colonna (dal 26/09/2026): tenendo premuto il calcolo. */
    /**
     * **La larghezza di una colonna** (dal 29/09/2026), trascinando il suo
     * segnalino: vale per questa vista. Allargarla o stringerla a mano
     * spegne "Fit to content" su quella colonna — si è scelta una misura.
     */
    fun setColumnWidth(key: String, widthDp: Int, exact: Boolean = false) {
        val current = _page.value ?: return
        // Tornata alla larghezza di sempre, non c'è niente da ricordare. Con
        // "Widen the column" invece sì (dal 20/10/2026): dimenticata, la
        // colonna tornerebbe larga quanto il suo contenuto.
        val type = rawColumn(key)?.type
        val default = defaultColumnWidth(key, type)
        // Scritta a mano (dal 08/12/2026) resta quella scritta; trascinata si aggancia a quella di sempre.
        val width = if (exact) clampColumnWidth(widthDp, minColumnWidth(key, type)) else snapColumnWidth(key, widthDp, default, minColumnWidth(key, type))
        val widen = CellOverflow.of(current.cellOverflow) == CellOverflow.WIDEN
        val widths = parseColumnWidths(current.columnWidths).let {
            if (width == default && !widen) it - key else it + (key to width)
        }
        val fit = parseFitColumns(current.fitColumns) - key
        val updated = current.copy(columnWidths = encodeColumnWidths(widths), fitColumns = encodeFitColumns(fit))
        rememberSizes(listOf(current.cellSizes), listOf(updated.cellSizes))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * **Una riga allargata o stretta a mano** (dal 07/12/2026, trascinandone il bordo col mouse): solo lei,
     * le altre restano all'altezza della vista (vedi `withCellSizes`).
     */
    fun setRowHeight(rowId: String, heightDp: Int) {
        val current = _page.value ?: return
        val heights = parseColumnWidths(current.rowHeights) + (rowId to clampRowHeight(heightDp))
        val updated = current.copy(rowHeights = encodeColumnWidths(heights))
        rememberSizes(listOf(current.cellSizes), listOf(updated.cellSizes))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /** Larghezza delle colonne e altezza delle righe di questa vista o di tutte le Table del database (vedi `PageRepository.setCellSizes`). */
    fun setCellSizes(columnWidth: Int?, rowHeight: Int?, wholeDatabase: Boolean) {
        val viewId = _page.value?.id ?: return
        viewModelScope.launch {
            val (before, after) = pageRepository.setCellSizes(viewId, wholeDatabase, columnWidth, rowHeight)
            if (before.isNotEmpty()) rememberSizes(before, after)
        }
    }

    /** Un cambio che Ctrl+Z toglie e Ctrl+Y rimette: una misura (vedi [rememberSizes]) o un riempimento ([fillCells]). */
    private class TableChange(val undo: () -> Unit, val redo: () -> Unit)

    private val tableUndo = ArrayDeque<TableChange>()
    private val tableRedo = ArrayDeque<TableChange>()

    private fun rememberChange(change: TableChange) {
        tableUndo.addLast(change)
        if (tableUndo.size > 100) tableUndo.removeFirst()
        tableRedo.clear()
    }

    /** Un cambio di misura: le viste toccate com'erano ([before]) e come sono diventate. */
    private fun rememberSizes(before: List<CellSizes>, after: List<CellSizes>) {
        if (before == after) return
        rememberChange(TableChange(undo = { restoreSizes(before) }, redo = { restoreSizes(after) }))
    }

    private fun restoreSizes(sizes: List<CellSizes>) {
        _page.value?.let { current -> sizes.find { it.viewId == current.id }?.let { _page.value = current.withSizes(it) } }
        viewModelScope.launch { pageRepository.restoreCellSizes(sizes) }
    }

    /**
     * **Ctrl+Z e Ctrl+Y su larghezze e altezze** (dal 08/12/2026, chiesto dall'utente) **e sul pallino per
     * riempire** (dal 15/12/2026): l'ultimo cambio tolto ([undo]) o rimesso. Falso se non ce n'è: allora i tasti
     * tornano alla pagina.
     */
    fun undoTableChange(undo: Boolean): Boolean {
        val change = (if (undo) tableUndo else tableRedo).removeLastOrNull() ?: return false
        (if (undo) tableRedo else tableUndo).addLast(change)
        if (undo) change.undo() else change.redo()
        return true
    }

    /**
     * **Il pallino per riempire** (vedi `CellChoice`): [value] nelle celle [cells] (riga, proprietà), dall'alto. Ctrl+Z
     * rimette i valori di prima e Ctrl+Y di nuovo questo (dal 15/12/2026, chiesto dall'utente).
     */
    fun fillCells(cells: List<Pair<String, String>>, value: String) {
        val state = _tableState.value
        val rows = state.rows.associateBy { it.id }
        val columns = state.columns.associateBy { it.id }
        val targets = cells.mapNotNull { (rowId, columnId) ->
            val row = rows[rowId] ?: return@mapNotNull null
            val column = columns[columnId] ?: return@mapNotNull null
            Triple(row, column, state.cellValues[rowId to columnId].orEmpty())
        }
        if (targets.isEmpty()) return
        fun write(values: List<String>) = targets.forEachIndexed { i, (row, column) -> setCellValue(row, column, values[i]) }
        // Una casella mai toccata non ha valore: riempiendo, non spuntata come quando la si toglie.
        val after = targets.map { (_, column) -> if (column.type == ColumnType.CHECKBOX) (value == "true").toString() else value }
        write(after)
        rememberChange(TableChange(undo = { write(targets.map { it.third }) }, redo = { write(after) }))
    }

    /**
     * "Fit to content" acceso o spento su una colonna: acceso, la colonna è
     * larga quanto quello che c'è scritto; spento, torna la sua larghezza.
     */
    fun setFitToContent(key: String, fit: Boolean) {
        val current = _page.value ?: return
        val keys = parseFitColumns(current.fitColumns).let { if (fit) it + key else it - key }
        val updated = current.copy(fitColumns = encodeFitColumns(keys))
        rememberSizes(listOf(current.cellSizes), listOf(updated.cellSizes))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    fun setCalculationAlignment(key: String, alignment: CellAlignment) {
        val current = _page.value ?: return
        val calcs = parseViewCalculations(current.viewCalculations)
        val alignments = parseCalculationAlignments(current.viewCalculations).toMutableMap()
        // A destra è come stanno di suo: non serve scriverlo.
        if (alignment == CellAlignment.RIGHT) alignments.remove(key) else alignments[key] = alignment
        val subRows = parseCalculationSubRows(current.viewCalculations)
        val updated = current.copy(viewCalculations = encodeViewCalculations(calcs, alignments, subRows))
        _page.value = updated
        viewModelScope.launch { pageRepository.updatePage(updated) }
    }

    /**
     * **Dove sta il contenuto delle celle di una colonna** (dal 26/09/2026): a
     * sinistra, al centro o a destra. `centerContent` segue, così le versioni
     * di prima della 37 leggono ancora il centro.
     */
    fun setColumnAlignment(columnId: String, alignment: CellAlignment) {
        val column = rawColumn(columnId) ?: return
        viewModelScope.launch {
            repository.updateColumn(
                column.copy(
                    contentAlignment = alignment.name,
                    centerContent = alignment == CellAlignment.CENTER
                )
            )
        }
    }

    /**
     * Aggiunge un'opzione a una colonna a selezione, se non c'è già.
     *
     * Serve per poterle creare direttamente dalla cella, come su
     * Notion: altrimenti una colonna a selezione appena creata resta
     * inutilizzabile finché non si torna nelle sue impostazioni, e la
     * cella mostra solo un trattino senza spiegare perché.
     */
    fun addSelectOption(columnId: String, label: String) {
        val column = rawColumn(columnId) ?: return
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return

        val existing = try {
            json.decodeFromString<List<SelectOption>>(column.optionsJson)
        } catch (e: Exception) {
            emptyList()
        }
        if (existing.any { it.label.equals(trimmed, ignoreCase = true) }) return

        // Colori assegnati a giro, così due tag vicini non sono mai
        // dello stesso colore.
        val color = TAG_COLORS[existing.size % TAG_COLORS.size].hex
        val updated = existing + SelectOption(label = trimmed, color = color)
        viewModelScope.launch {
            repository.updateColumn(column.copy(optionsJson = json.encodeToString(updated)))
        }
    }

    /** Cambia il colore di un tag. Le celle non ne sono toccate: il valore resta l'etichetta. */
    fun setSelectOptionColor(columnId: String, label: String, colorHex: String) {
        updateOptions(columnId) { options ->
            options.map { if (it.label == label) it.copy(color = colorHex) else it }
        }
    }

    /**
     * **Il secondo colore di un tag** (dal 20/10/2026) e la linea che lo
     * separa dal primo. `secondColor` null torna a un colore solo.
     */
    fun setSelectOptionSecondColor(columnId: String, label: String, secondColor: String?, colorLine: Boolean) {
        updateOptions(columnId) { options ->
            options.map {
                if (it.label == label) it.copy(secondColor = secondColor, colorLine = secondColor != null && colorLine) else it
            }
        }
    }

    /**
     * Rinomina un tag **e aggiorna tutte le righe che lo usavano**.
     *
     * Le celle contengono l'etichetta, non un riferimento all'opzione:
     * cambiarla senza toccarle lascerebbe le righe con un valore che non
     * corrisponde più a nessun tag, cioè invisibili nella bacheca e
     * impossibili da ritrovare.
     */
    fun renameSelectOption(columnId: String, oldLabel: String, newLabel: String) {
        val trimmed = newLabel.trim()
        if (trimmed.isEmpty() || trimmed == oldLabel) return
        updateOptions(columnId) { options ->
            options.map { if (it.label == oldLabel) it.copy(label = trimmed) else it }
        }
        rewriteCellsOfColumn(columnId) { labels -> labels.map { if (it == oldLabel) trimmed else it } }
    }

    /** Elimina un tag e lo toglie dalle righe che lo usavano, per lo stesso motivo. */
    fun deleteSelectOption(columnId: String, label: String) {
        updateOptions(columnId) { options -> options.filterNot { it.label == label } }
        rewriteCellsOfColumn(columnId) { labels -> labels.filterNot { it == label } }
    }

    /**
     * **Il nuovo ordine dei tag** (dal 20/10/2026), trascinati per le
     * maniglie nella finestra di scelta. Le celle non cambiano; cambia
     * l'ordine dei gruppi e delle colonne della bacheca, che seguono i tag.
     */
    fun moveSelectOptions(columnId: String, labels: List<String>) {
        updateOptions(columnId) { options -> options.reorderedAs(labels) }
    }

    private fun updateOptions(
        columnId: String,
        transform: (List<SelectOption>) -> List<SelectOption>
    ) {
        val column = rawColumn(columnId) ?: return
        val current = try {
            json.decodeFromString<List<SelectOption>>(column.optionsJson)
        } catch (e: Exception) {
            emptyList()
        }
        viewModelScope.launch {
            repository.updateColumn(column.copy(optionsJson = json.encodeToString(transform(current))))
        }
    }

    /**
     * Applica una trasformazione alle etichette salvate in ogni cella di
     * una colonna. Vale sia per la selezione singola sia per quella
     * multipla, che tiene più etichette nella stessa stringa.
     */
    private fun rewriteCellsOfColumn(columnId: String, transform: (List<String>) -> List<String>) {
        val state = _tableState.value
        viewModelScope.launch {
            state.rows.forEach { row ->
                val value = state.cellValues[row.id to columnId].orEmpty()
                if (value.isEmpty()) return@forEach
                val labels = value.split(MULTI_VALUE_SEPARATOR).filter { it.isNotBlank() }
                val updated = transform(labels)
                if (updated != labels) {
                    repository.setCellValue(row.id, columnId, updated.joinToString(MULTI_VALUE_SEPARATOR))
                }
            }
        }
    }

    /**
     * Sposta una colonna di un posto a sinistra (delta -1) o a destra
     * (delta +1), oltre la vicina che si vede (`orderAfterMove`). Anche
     * Name, con [NAME_COLUMN_KEY] (dal 29/09/2026: "permettimi di spostare
     * ovunque io voglia anche la colonna Name").
     *
     * Le colonne si rinumerano tutte da capo invece di scambiare i due
     * indici: con una colonna nascosta in mezzo lo scambio farebbe
     * saltare la vicina dall'altra parte di quella, e due colonne con lo stesso
     * numero si scambierebbero il posto senza muoversi. Name prende il
     * numero della colonna che le resta a destra (vedi `namePosition`). Il
     * salvataggio è uno solo, così la tabella si ridisegna una volta e non a
     * metà strada.
     */
    fun moveColumn(key: String, delta: Int) {
        val state = _tableState.value
        val data = _dataPage.value ?: return
        // Con la colonna dei nomi Name non si vede in nessuna vista (vedi `LocalTitleColumnId`).
        val nameHidden = _page.value?.nameColumnHidden() == true || data.titleColumnId() != null
        val order = state.orderAfterMove(key, delta, data.nameColumnOrder, nameHidden) ?: return
        saveColumnOrder(order, data)
    }

    /**
     * **L'ordine deciso in Property visibility** (dal 17/11/2026, chiesto
     * dall'utente per il calendario, "in ordine manuale che si può decidere
     * sempre dentro Property visibility"): [shown] sono le proprietà che si
     * vedono (Name con [NAME_COLUMN_KEY]) nell'ordine nuovo; le nascoste
     * restano ai loro posti. È lo stesso ordine delle colonne della tabella.
     */
    fun reorderShownColumns(shown: List<String>) {
        val data = _dataPage.value ?: return
        val keys = tableKeys(_tableState.value.columns, data.nameColumnOrder)
        val order = orderWithShown(keys, shown) ?: return
        if (order != keys) saveColumnOrder(order, data)
    }

    /** Le colonne e Name nell'ordine [order], da sinistra a destra (vedi `moveColumn`). */
    private fun saveColumnOrder(order: List<String>, data: PageEntity) {
        val columnIds = order.filterNot { it == NAME_COLUMN_KEY }
        // Dalle colonne vere: quelle dello stato, in una vista collegata,
        // hanno il "nascosto" della vista (vedi `rawColumns`).
        val changed = columnIds.mapIndexedNotNull { index, id ->
            rawColumn(id)?.takeIf { it.orderIndex != index }?.copy(orderIndex = index)
        }
        val nameOrder = nameOrderAt(order.indexOf(NAME_COLUMN_KEY)).takeIf { it != data.nameColumnOrder }
        // Qui non si tocca la copia della pagina: la tabella si ridisegna da
        // quello che è salvato, colonne e Name insieme. Aggiornarla prima
        // faceva tornare indietro Name quando arrivava la risposta di uno
        // spostamento precedente.
        viewModelScope.launch { repository.reorderColumns(changed, data.id, nameOrder) }
    }

    /** [templateId]: il template della riga nuova ([DEFAULT_TEMPLATE]: quello di sempre, se c'è; null: nessuno). */
    fun addRow(title: String = "", templateId: String? = DEFAULT_TEMPLATE) {
        val pageId = dataPageId ?: return
        val template = templateOf(templateId)
        viewModelScope.launch {
            val row = DatabaseRowEntity(pageId = pageId, title = title, orderIndex = nextRowIndex())
            keepVisibleWhileSearching(row.id)
            repository.addRow(row)
            applyRowTemplate(row.id, template, title)
            fillFilterValue(row.id)
        }
    }

    /** Il template da usare: quello scelto, quello di sempre per [DEFAULT_TEMPLATE], o nessuno. */
    private fun templateOf(choice: String?): String? = if (choice == DEFAULT_TEMPLATE) defaultRowTemplateId() else choice

    /**
     * **"New group"** (dal 26/11/2026, chiesto dall'utente): un'etichetta nuova [name] della proprietà dei
     * gruppi. Coi gruppi vuoti nascosti ("Hide empty groups", come di solito) il gruppo nuovo sparirebbe
     * subito: allora nasce anche la sua prima pagina, e il gruppo si vede.
     */
    fun addGroup(level: GroupLevel, name: String) {
        val label = name.trim()
        if (label.isEmpty()) return
        addSelectOption(level.column.id, label)
        if (level.hideEmpty) addRowInGroups(listOf(level.column.id to label))
    }

    /**
     * **Una riga nata dentro un gruppo**, a qualunque livello: col valore di
     * ognuno dei gruppi in cui sta ([path]: proprietà e chiave del gruppo,
     * dal primo livello), così compare lì dove la si è chiesta.
     *
     * **[atTop]: in cima al gruppo, col cursore nel nome** (dal 17/12/2026, chiesto dall'utente, il "+" accanto al
     * nome del gruppo): anche con un ordinamento la riga sta prima delle altre (l'ordine fermo di [startTitleEdit])
     * finché se ne scrive il nome; finito (Invio), va al suo posto. Senza ordinamento resta in cima: il suo numero
     * d'ordine è prima di tutti.
     */
    fun addRowInGroups(path: List<Pair<String, String>>, templateId: String? = DEFAULT_TEMPLATE, atTop: Boolean = false) {
        val pageId = dataPageId ?: return
        val template = templateOf(templateId)
        viewModelScope.launch {
            val row = DatabaseRowEntity(pageId = pageId, orderIndex = if (atTop) firstRowOrderIndex - 1 else nextRowIndex())
            if (atTop) _frozenOrder.value = listOf(row.id) + (_frozenOrder.value ?: _tableState.value.rows.map { it.id })
            keepVisibleWhileSearching(row.id)
            repository.addRow(row)
            applyRowTemplate(row.id, template)
            path.forEach { (columnId, key) ->
                if (key.isNotEmpty()) repository.setCellValue(row.id, columnId, groupCellValue(columnId, key))
            }
            // Il valore del filtro non deve coprire quello di un gruppo.
            fillFilterValue(row.id, skip = path.map { it.first }.toSet())
            if (atTop) openTitleInGroup(row.id, path)
        }
    }

    /**
     * Il nome della riga nuova si apre quando la riga è già nel suo gruppo: prima, per un attimo, sta fra quelle
     * senza valore, e lì la cella aperta si chiuderebbe spostandosi. Se nessuna cella lo apre (il gruppo è
     * chiuso), l'ordine fermo se ne va: le righe tornano al loro posto.
     */
    private suspend fun openTitleInGroup(rowId: String, path: List<Pair<String, String>>) {
        val wanted = path.filter { it.second.isNotEmpty() }.map { (columnId, key) -> (rowId to columnId) to groupCellValue(columnId, key) }
        withTimeoutOrNull(2_000) {
            _tableState.first { state -> state.rows.any { it.id == rowId } && wanted.all { (cell, value) -> state.cellValues[cell] == value } }
        }
        _editTitleOf.value = rowId
        delay(2_000)
        if (_editTitleOf.value == rowId) {
            _editTitleOf.value = null
            endTitleEdit()
        }
    }

    /**
     * Il valore da scrivere nella cella di una riga nata dentro il gruppo
     * `key`: quasi sempre è la chiave stessa, ma i gruppi per data sono
     * giorni (`toEpochDay`) e la cella vuole l'istante della mezzanotte.
     * Fino al 14/10/2026 ci finiva il numero del giorno così com'era, e la
     * riga nuova cadeva al 1° gennaio 1970, in un gruppo tutto suo.
     */
    private fun groupCellValue(columnId: String, key: String): String {
        // Nel gruppo Complete di una Status (dal 01/12/2026): la prima etichetta di Complete.
        statusGroupOfKey(key)?.let { group ->
            return rawColumn(columnId)?.let { optionsOf(it.optionsJson).labelsIn(group).firstOrNull() }.orEmpty()
        }
        if (rawColumn(columnId)?.type != ColumnType.DATE) return key
        val day = key.toLongOrNull() ?: return key
        return LocalDate.ofEpochDay(day)
            .atStartOfDay(com.gabriele.notionlocal.data.settings.AppSettings.zoneId)
            .toInstant().toEpochMilli().toString()
    }

    // Uno più del massimo, non il numero di righe: dopo un'eliminazione
    // contarle darebbe un indice già occupato (stesso motivo spiegato
    // in addColumn).
    // **Fra tutte le righe, non solo quelle che si vedono.** Prima si
    // contava su quelle dello stato, che sono già filtrate: con un filtro
    // (o, dal 24/09/2026, una vista collegata filtrata, o una ricerca) la
    // riga nuova poteva prendere il numero di una nascosta, e due righe
    // con lo stesso numero non hanno un ordine sicuro fra loro.
    private fun nextRowIndex(): Int = lastRowOrderIndex + 1

    /** Si comincia a scrivere il nome di una riga: l'ordine si ferma com'è adesso. */
    fun startTitleEdit() {
        if (_frozenOrder.value == null) _frozenOrder.value = _tableState.value.rows.map { it.id }
    }

    /** Finito di scrivere: le righe tornano al loro ordine (se una spunta non le tiene ferme). */
    fun endTitleEdit() {
        if (!checkboxHold) _frozenOrder.value = null
    }

    /**
     * La tabella esce dalla composizione (si lascia la pagina), o cambiano
     * ordine e filtro: le righe ferme dopo una spunta vanno al loro posto.
     * Vedi [checkboxHold].
     */
    fun releaseCheckboxHold() {
        holdRelease?.cancel()
        holdRelease = null
        if (!checkboxHold) return
        checkboxHold = false
        _frozenOrder.value = null
        _heldVisible.value = null
    }

    private fun holdAfterCheckbox(row: DatabaseRowEntity, column: DatabaseColumnEntity, value: String) {
        val page = _page.value
        val sorted = sortRulesOf(page, rawColumns).any { it.column?.id == column.id }
        val filtered = page?.filterRules()?.get(column.id)?.isNotBlank() == true
        if (!sorted && !filtered) return
        val shown = _tableState.value.rows.map { it.id }
        if (_frozenOrder.value == null) _frozenOrder.value = shown
        if (_heldVisible.value == null) _heldVisible.value = shown.toSet()
        checkboxHold = true
        holdRelease?.cancel()
        holdRelease = viewModelScope.launch {
            // Prima la casella si riempie dov'è (il valore arriva dal
            // database), poi un attimo, poi le righe al loro posto.
            withTimeoutOrNull(2_000) { _tableState.first { it.cellValues[row.id to column.id] == value } }
            delay(CHECKBOX_SETTLE_MS)
            holdRelease = null
            releaseCheckboxHold()
        }
    }

    fun updateRowTitle(row: DatabaseRowEntity, newTitle: String) {
        // Le righe si chiamano come la loro colonna dei nomi (vedi `TitleColumn.kt`): il nome si cambia da lì.
        if (_dataPage.value?.titleColumnId() != null) return
        viewModelScope.launch { repository.setRowTitle(row.id, newTitle) }
    }

    /**
     * Cancella una riga **con la sua pagina** (dal 08/10/2026): prima la
     * pagina restava nel database, senza più un posto. I suoi file (icone,
     * copertine, immagini e file dei blocchi) se ne vanno da `imageStore`.
     */
    fun deleteRow(row: DatabaseRowEntity, imageStore: PageImageStore? = null) {
        viewModelScope.launch {
            val pageId = repository.deleteRow(row) ?: return@launch
            pageRepository.deleteRowPage(pageId).forEach { imageStore?.delete(it) }
        }
    }

    // --- Le sotto-righe (dal 29/09/2026) ---

    private val _editTitleOf = MutableStateFlow<String?>(null)

    /** Una riga appena nata il cui nome va scritto subito: la cella del nome si apre da sola. */
    val editTitleOf: StateFlow<String?> = _editTitleOf

    fun consumeEditTitle() {
        _editTitleOf.value = null
    }

    /**
     * **"Create sub row"**: una riga nuova sotto `parent`, in fondo alle sue
     * sotto-righe, che si aprono se erano chiuse. Prende da lei i valori di
     * `inherit` — le proprietà dei gruppi della tabella —, così compare lì
     * sotto e non in un altro gruppo; e il valore del filtro, come ogni riga
     * nuova. Poi il suo nome si apre per scriverlo. Dal 15/12/2026 prende da lei anche tutti i Select e i Multi
     * select (vedi `DatabaseRepository.setTagCell`).
     */
    fun addSubRow(parent: DatabaseRowEntity, inherit: List<String> = emptyList()) {
        val pageId = dataPageId ?: return
        val values = _tableState.value.cellValues
        viewModelScope.launch {
            val row = DatabaseRowEntity(pageId = pageId, parentRowId = parent.id, orderIndex = nextRowIndex())
            keepVisibleWhileSearching(row.id)
            repository.addRow(row)
            if (parent.subRowsCollapsed) repository.setSubRowsCollapsed(parent.id, false)
            inherit.forEach { columnId ->
                values[parent.id to columnId]?.takeIf { it.isNotEmpty() }?.let { repository.setCellValue(row.id, columnId, it) }
            }
            val tags = repository.inheritTags(row, parent.id)
            fillFilterValue(row.id, skip = inherit.toSet() + tags)
            _editTitleOf.value = row.id
        }
    }

    /** La freccia sul nome: apre o chiude le sotto-righe. */
    fun setSubRowsCollapsed(row: DatabaseRowEntity, collapsed: Boolean) {
        viewModelScope.launch { repository.setSubRowsCollapsed(row.id, collapsed) }
    }

    // --- **Le righe scelte con la casella** (dal 25/11/2026, vedi `RowSelection`) ---

    /** Trascinate insieme: subito prima o dopo [target], nel loro ordine (vedi `DatabaseRepository.moveRowsNextTo`). */
    fun moveRowsNextTo(rowIds: List<String>, target: DatabaseRowEntity, before: Boolean) {
        val pageId = dataPageId ?: return
        viewModelScope.launch { repository.moveRowsNextTo(pageId, rowIds, target.id, before) }
    }

    /** "Add to favorites": le loro pagine, che nascono adesso se non c'erano. */
    fun addRowsToFavorites(rowIds: List<String>) {
        viewModelScope.launch {
            rowIds.forEach { id -> pageRepository.ensureRowPage(id)?.let { pageRepository.setFavorite(it, true) } }
        }
    }

    /** "Edit icon": la stessa icona a tutte; le immagini delle icone di prima se ne vanno dalla cartella. */
    fun setRowIcons(rowIds: List<String>, choice: IconChoice, imageStore: PageImageStore) {
        val replaced = _tableState.value.rows.filter { it.id in rowIds }.mapNotNull { setRowIcon(it, choice) }
        viewModelScope.launch { replaced.forEach { imageStore.delete(it) } }
    }

    /** "Duplicate": ogni pagina copiata subito sotto la sua riga, come "Duplicate" di una pagina sola. */
    fun duplicateRows(rowIds: List<String>, titleSuffix: String, imageStore: PageImageStore) {
        viewModelScope.launch {
            rowIds.forEach { id ->
                val pageId = pageRepository.ensureRowPage(id) ?: return@forEach
                pageRepository.duplicatePage(pageId, PageRepository.DuplicateTarget.NextToOriginal, titleSuffix) { imageStore.copy(it) }
            }
        }
    }

    /**
     * "Move to": le pagine escono dal database e finiscono in fondo alla pagina scelta, come "Move to"
     * di una pagina sola (vedi `PageRepository.movePageTo`). `onDone` riceve quante sono arrivate.
     */
    fun moveRowsTo(rowIds: List<String>, destination: PageRepository.PageTreeNode, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val moved = rowIds.count { id ->
                val pageId = pageRepository.ensureRowPage(id) ?: return@count false
                pageRepository.movePageTo(pageId, destination) != null
            }
            onDone(moved)
        }
    }

    /**
     * **"Link to"**, scelto il database: le sue proprietà, quelle di qua, e da dove prende il valore ognuna —
     * la mappa che c'è già, se queste righe ci sono già state collegate, o quella proposta (`suggestCopyMap`).
     * Null se il database non va (questo stesso, o non c'è più).
     */
    fun loadLinkSetup(targetPageId: String, onReady: (LinkSetup?) -> Unit) {
        val sourceId = dataPageId ?: return onReady(null)
        viewModelScope.launch {
            val chosen = pageRepository.getPage(targetPageId)
            val target = chosen?.sourceDatabaseId?.let { pageRepository.getPage(it) } ?: chosen
            if (target == null || !target.isDatabase || target.id == sourceId || target.trashedAt != null) return@launch onReady(null)
            val source = pageRepository.getPage(sourceId)
            val sourceColumns = repository.columnsOnce(sourceId)
            val targetColumns = repository.columnsOnce(target.id)
            val existing = targetColumns.firstOrNull { it.copyLink()?.source == sourceId }?.copyLink()?.map
            val map = existing ?: suggestCopyMap(sourceColumns, targetColumns, source?.calendarDateColumnId, target.calendarDateColumnId)
            onReady(LinkSetup(target, targetColumns.filter { it.isCopyable() }, sourceColumns, map, source?.title.orEmpty()))
        }
    }

    /**
     * "Link to": le righe copiate in [setup], collegate; [columnName] è il nome della colonna che le collega, se
     * nasce adesso. [onDone] riceve quante sono nate.
     */
    fun linkRowsTo(rowIds: List<String>, setup: LinkSetup, map: Map<String, String>, columnName: String, onDone: (Int) -> Unit) {
        val sourceId = dataPageId ?: return
        viewModelScope.launch {
            onDone(repository.linkRows(sourceId, rowIds, setup.target.id, map, columnName))
        }
    }

    /** "Move to trash" e il cestino della barra: come "Delete" di una riga, per tutte. */
    fun deleteRows(rowIds: List<String>, imageStore: PageImageStore? = null) {
        val rows = _tableState.value.rows.filter { it.id in rowIds }
        viewModelScope.launch {
            rows.forEach { row ->
                val pageId = repository.deleteRow(row) ?: return@forEach
                pageRepository.deleteRowPage(pageId).forEach { imageStore?.delete(it) }
            }
        }
    }

    /** "Move up" / "Move down": la riga subito prima o subito dopo `target`. Vedi `DatabaseRepository.moveRowNextTo`. */
    fun moveRowNextTo(row: DatabaseRowEntity, target: DatabaseRowEntity, before: Boolean) {
        val pageId = dataPageId ?: return
        viewModelScope.launch { repository.moveRowNextTo(pageId, row.id, target.id, before) }
    }

    /** Le azioni di una proprietà Button (dal 27/10/2026): valgono per i bottoni di tutte le righe. */
    fun setButtonConfig(columnId: String, config: ButtonConfig) {
        viewModelScope.launch { repository.setColumnOptions(columnId, ButtonConfig.encode(config)) }
    }

    // --- **Spuntare un evento che si ripete** (dal 13/11/2026) ---

    private val _checkFlash = MutableStateFlow<Set<String>>(emptySet())

    /** Le caselle ("riga:colonna") che si vedono spuntate un attimo mentre la data va avanti: vedi [completeRecurring]. */
    val checkFlash: StateFlow<Set<String>> = _checkFlash

    /**
     * **Spuntare un evento che si ripete lo porta alla volta dopo** (dal
     * 13/11/2026, chiesto dall'utente: "quando checko l'evento Elena's
     * payment, essendo un evento ricorrente del mese successivo, farà
     * un'animazione veloce di checked-unchecked e mostra il mese dopo"): in
     * una vista tabella raggruppata per la casella [column], una riga con una
     * data che si ripete (fra le proprietà che la vista mostra) non passa fra
     * le spuntate. La casella si vede piena per [RECURRING_CHECK_FLASH_MS],
     * poi torna vuota e la data diventa la volta dopo (vedi
     * `nextOccurrenceValue`): la riga resta fra le non spuntate. Vero se è
     * andata così; falso per una spunta normale (un'altra vista, nessun gruppo
     * su questa casella, nessuna data che si ripete, ripetizioni finite).
     */
    private fun completeRecurring(row: DatabaseRowEntity, column: DatabaseColumnEntity): Boolean {
        val page = _page.value ?: return false
        if (page.databaseLayout != DatabaseLayout.TABLE) return false
        if (tableGroupLevels().none { it.column.id == column.id }) return false
        val state = _tableState.value
        val zone = com.gabriele.notionlocal.data.settings.AppSettings.zoneId
        val advanced = state.visibleColumns.filter { it.type == ColumnType.DATE }.mapNotNull { date ->
            val current = state.cellValues[row.id to date.id] ?: return@mapNotNull null
            nextOccurrenceValue(current, zone)?.let { date.id to it }
        }
        if (advanced.isEmpty()) return false
        val key = "${row.id}:${column.id}"
        _checkFlash.value = _checkFlash.value + key
        viewModelScope.launch {
            delay(RECURRING_CHECK_FLASH_MS)
            advanced.forEach { (columnId, next) -> repository.setCellValue(row.id, columnId, next) }
            _checkFlash.value = _checkFlash.value - key
        }
        return true
    }

    fun setCellValue(row: DatabaseRowEntity, column: DatabaseColumnEntity, value: String) {
        if (column.type == ColumnType.CHECKBOX && value == "true" && completeRecurring(row, column)) return
        if (column.type == ColumnType.CHECKBOX) holdAfterCheckbox(row, column, value)
        // Un Rollup e una formula non hanno un valore loro: si calcolano. Un bottone non ne ha.
        if (column.type == ColumnType.ROLLUP || column.type == ColumnType.BUTTON || column.type == ColumnType.FORMULA) return
        viewModelScope.launch {
            if (column.type == ColumnType.RELATION) {
                // Con la gemella, se la Relation vale nei due sensi.
                repository.setRelation(row.id, rawColumn(column.id) ?: column, value)
            } else if (column.type == ColumnType.CHECKBOX) {
                // Spuntate tutte le sotto-righe, si spunta la riga principale.
                repository.setCheckbox(row.id, column.id, value)
            } else if (column.type == ColumnType.SELECT || column.type == ColumnType.MULTI_SELECT) {
                // Le sotto-righe lo seguono.
                repository.setTagCell(row.id, column.id, value)
            } else {
                repository.setCellValue(row.id, column.id, value)
                if (column.type == ColumnType.URL) rereadLinkTitle(row.id, column.id, value)
            }
        }
    }

    /** "Show as…" di una cella URL (dal 27/10/2026): la scritta al posto del link, o null per il link. */
    fun setCellLinkLabel(row: DatabaseRowEntity, column: DatabaseColumnEntity, label: LinkLabel?) {
        // Tolta la scritta (la matita, svuotata) in una proprietà che mostra i titoli: il titolo si rilegge.
        if (label == null) titleTries.removeAll { it.first == row.id && it.second == column.id }
        viewModelScope.launch { repository.setCellLinkLabel(row.id, column.id, label) }
    }

    private val titleReads = mutableMapOf<Pair<String, String>, Job>()

    /**
     * **"Show as" di una proprietà Link** (dal 13/11/2026, chiesto
     * dall'utente: nel menu della proprietà, sotto il nome). Coi titoli, quelli
     * che mancano li legge `fetchMissingLinkTitles`. Vedi `LinkColumnShow`.
     */
    fun setLinkColumnShow(column: DatabaseColumnEntity, show: LinkColumnShow) {
        val current = rawColumn(column.id) ?: return
        if (current.type != ColumnType.URL || current.linkShow == show) return
        viewModelScope.launch { repository.updateColumn(current.copy(numberDisplay = show.name)) }
    }

    /** Le celle (riga, colonna, link) di cui si è già provato a leggere il titolo, in questa sessione. */
    private val titleTries = HashSet<Triple<String, String, String>>()
    private val titleFetches = Semaphore(LINK_TITLE_FETCHES)

    /**
     * **I titoli che mancano** (dal 13/11/2026): in una proprietà Link che
     * mostra i titoli, ogni cella col link e senza scritta lo legge dal sito,
     * una volta per link (senza rete, di nuovo la volta che si riapre il
     * database), poche alla volta, e dopo una breve pausa: il link si sta
     * forse ancora scrivendo.
     */
    // shortcut: con "Full link" le scritte non si vedono, e un link cambiato lì tiene il titolo di
    // quello di prima finché non lo si tocca con la matita; da sistemare se capita.
    private fun fetchMissingLinkTitles(state: DatabaseTableState) {
        val titled = state.columns.filter { it.linkShow == LinkColumnShow.TITLE }
        if (titled.isEmpty()) return
        for (column in titled) for (row in state.rows) {
            val key = row.id to column.id
            val raw = state.cellValues[key].orEmpty()
            if (raw.isBlank() || state.linkLabels[key] != null) continue
            val url = linkUri(raw).takeIf { hasWebTitle(it) } ?: continue
            if (!titleTries.add(Triple(row.id, column.id, raw))) continue
            titleReads.remove(key)?.cancel()
            titleReads[key] = viewModelScope.launch {
                delay(MISSING_TITLE_PAUSE_MS)
                val title = titleFetches.withPermit { LinkTitles.read(url) }
                if (title != null) repository.setCellLinkLabel(row.id, column.id, LinkLabel(title, isTitle = true), expectedValue = raw)
                titleReads.remove(key)
            }
        }
    }

    /**
     * **Il link di una cella che mostra il titolo della sua pagina è
     * cambiato** (scritto o incollato): il titolo si rilegge per il link
     * nuovo, dopo una pausa perché lo si sta forse ancora scrivendo. Se non
     * arriva (senza rete), la cella torna a mostrare il link: il titolo
     * vecchio sarebbe quello di un'altra pagina.
     */
    private fun rereadLinkTitle(rowId: String, columnId: String, value: String) {
        val key = rowId to columnId
        if (_tableState.value.linkLabels[key]?.isTitle != true || value.isBlank()) return
        titleReads.remove(key)?.cancel()
        titleReads[key] = viewModelScope.launch {
            delay(LINK_TITLE_PAUSE_MS)
            val title = LinkTitles.read(linkUri(value))
            repository.setCellLinkLabel(rowId, columnId, title?.let { LinkLabel(it, isTitle = true) }, expectedValue = value)
            titleReads.remove(key)
        }
    }

    /**
     * "Activate all" / "Deactivate all" di una colonna Checkbox: le righe che
     * la vista mostra adesso (filtro e ricerca compresi), quelle che si
     * vedono sotto l'intestazione tenuta premuta.
     */
    fun setAllChecked(column: DatabaseColumnEntity, checked: Boolean) {
        val rowIds = _tableState.value.rows.map { it.id }
        viewModelScope.launch { repository.setAllChecked(rowIds, column.id, checked) }
    }

    /**
     * Apre una riga come pagina vera e propria: crea la pagina collegata
     * al volo se non esiste ancora (isRowPage = true, così non compare
     * mai come pagina radice indipendente nella Home), altrimenti riusa
     * quella già collegata. onReady riceve l'id della pagina per
     * navigarci subito.
     *
     * **La riga si rilegge dal database** (dal 25/11/2026): quella in mano
     * può essere di quando è comparsa, senza pagina e senza nome. Riaprirla
     * creava una pagina nuova vuota e riscriveva la riga com'era allora:
     * via il nome e il collegamento alla pagina vera (Shin Megami Tensei 3).
     */
    fun openRow(row: DatabaseRowEntity, onReady: (String) -> Unit) {
        viewModelScope.launch { pageRepository.ensureRowPage(row.id)?.let(onReady) }
    }
}
