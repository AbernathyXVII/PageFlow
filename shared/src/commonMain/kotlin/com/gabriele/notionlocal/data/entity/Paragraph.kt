package com.gabriele.notionlocal.data.entity

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * **"Paragraph"** (dal 21/10/2026, chiesto dall'utente, come lo spacing del
 * paragrafo di Word): quanto spazio c'è fra un blocco e l'altro, e fra il
 * numero, il pallino o la casella di un elenco e il primo carattere.
 *
 * Tre livelli, e vince il più vicino al testo: un gruppo di righe
 * (`BlockAttrs.spacing` e `BlockAttrs.markerGap`), la pagina
 * (`PageEntity.paragraphJson`), Settings (`AppSettings`). Tutte le misure
 * sono in punti; per lo spazio dopo il marcatore null vuol dire "come
 * l'app l'ha sempre disegnato".
 */

/** Lo spazio in più fra un blocco e l'altro fra cui scegliere, in punti: 0 è com'era. */
val BLOCK_SPACING_STEPS = listOf(0, 2, 4, 6, 8, 10, 12, 16, 20, 24, 32)

/** Lo spazio dopo il marcatore fra cui scegliere, in punti: null è "Default", com'era. */
val MARKER_GAP_STEPS: List<Int?> = listOf(null, 0, 2, 4, 6, 8, 10, 12, 16, 20, 24, 32)

/** Gli elenchi che hanno un marcatore davanti al testo. */
val MARKER_LIST_TYPES = listOf(BlockType.NUMBERED_LIST_ITEM, BlockType.BULLET_LIST_ITEM, BlockType.CHECKBOX)

/**
 * Lo spazio dopo il marcatore degli elenchi: uno solo per tutti
 * ([same], chiesto dall'utente) o uno per numbered, bulleted e to-do.
 */
@Serializable
data class ListGaps(
    val same: Boolean = true,
    val all: Int? = null,
    val numbered: Int? = null,
    val bulleted: Int? = null,
    val todo: Int? = null
) {
    /** Lo spazio per un elenco di questo tipo; null = come l'app l'ha sempre disegnato. */
    fun of(type: BlockType): Int? = if (same) all else when (type) {
        BlockType.NUMBERED_LIST_ITEM -> numbered
        BlockType.BULLET_LIST_ITEM -> bulleted
        BlockType.CHECKBOX -> todo
        else -> null
    }

    /** Con lo spazio di un tipo cambiato; null come tipo = quello di tutti. */
    fun with(type: BlockType?, value: Int?): ListGaps = when (type) {
        null -> copy(all = value)
        BlockType.NUMBERED_LIST_ITEM -> copy(numbered = value)
        BlockType.BULLET_LIST_ITEM -> copy(bulleted = value)
        BlockType.CHECKBOX -> copy(todo = value)
        else -> this
    }

    /**
     * Uguale per tutti o no. Accendendolo, tutti prendono quello dei
     * numerati; spegnendolo, ognuno parte da quello di tutti: così il
     * testo non salta nell'istante in cui si tocca l'interruttore.
     */
    fun withSame(value: Boolean): ListGaps = when {
        value == same -> this
        value -> copy(same = true, all = numbered)
        else -> copy(same = false, numbered = all, bulleted = all, todo = all)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        fun parse(text: String?): ListGaps? =
            text?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString<ListGaps>(it) }.getOrNull() }

        fun encode(gaps: ListGaps): String = json.encodeToString(gaps)
    }
}

/**
 * Il "Paragraph" di una pagina, in `PageEntity.paragraphJson`. Ogni parte
 * null segue Settings.
 */
@Serializable
data class PageParagraph(
    val blockSpacing: Int? = null,
    val gaps: ListGaps? = null,
    /**
     * **"Full width"** (dal 12/11/2026, solo sul PC, chiesto dall'utente come
     * in Notion): `false` = il testo in una colonna al centro, null = largo
     * quanto lo spazio, com'era. Sta qui, con le altre misure della pagina,
     * per non cambiare il database.
     */
    val fullWidth: Boolean? = null,
    /**
     * **"Cell spoiler"** di un database (dal 13/11/2026, chiesto
     * dall'utente): acceso, un tocco su una cella della tabella la copre col
     * velo dello spoiler. [coveredCells] = le celle coperte, "idRiga/colonna";
     * restano anche a spento, per quando si riaccende. Qui, come
     * [fullWidth], per non cambiare il database. Vedi `CellSpoiler.kt`.
     */
    val cellSpoiler: Boolean? = null,
    val coveredCells: List<String>? = null,
    /**
     * **Le colonne coperte per intero** (dal 24/11/2026, chiesto dall'utente "tipo Anki"): le chiavi
     * delle colonne (Name = `NAME_COLUMN_KEY`) coperte dallo spoiler anche col "Cell spoiler" spento.
     * In queste colonne una cella fra [coveredCells] è invece **scoperta**: un clic la mostra, uno la
     * ricopre. Vedi `CellSpoiler.kt`.
     */
    val coveredColumns: List<String>? = null,
    /**
     * **I Workspace** (dal 24/11/2026, chiesto dall'utente come in Notion): [workspace] = questa pagina è
     * la pagina principale di un Workspace creato dopo (quella di sempre è `PageEntity.ROOT_PAGE_ID`).
     * [workspaceId] = il Workspace di una pagina che non sta nell'albero, un template o una pagina nel
     * cestino; null = quello di sempre. Vedi `PageRepository.workspaceOf`.
     */
    val workspace: Boolean? = null,
    val workspaceId: String? = null,
    /**
     * **"Display as" della scheda di una vista** (dal 30/11/2026, chiesto dall'utente come su Notion): "TEXT" solo
     * il nome, "ICON" solo l'icona del layout; null = tutti e due. Dal 10/12/2026 (chiesto dall'utente: «Su Notion,
     * usando Display as, lo fa per tutte le viste di quel database») sta nella vista di partenza e vale per tutte;
     * quello scritto prima nelle viste in più non conta più.
     */
    val viewTabDisplay: String? = null,
    /**
     * **"Diagonal headers"** della tabella (dal 01/12/2026, chiesto dall'utente come in Excel): i nomi delle
     * colonne inclinati, per leggere quelli lunghi in colonne strette. Null = dritti.
     */
    val diagonalHeaders: Boolean? = null,
    /**
     * **"Hide No …" della bacheca** (dal 03/12/2026, chiesto dall'utente): niente colonna grigia delle schede senza
     * valore ("No Select"). Null = c'è, come prima.
     */
    val boardHideNoValue: Boolean? = null,
    /**
     * **I template delle righe di un database** (dal 01/12/2026, chiesto dall'utente come su Notion): questa pagina
     * (`isTemplate`) è un template delle righe del database [rowTemplateOf]. Il suo titolo è il nome della riga
     * nuova, i suoi blocchi il contenuto della sua pagina, [rowTemplateCells] i valori delle proprietà (id della
     * colonna → valore della cella). Non compare fra i template delle pagine. Vedi `RowTemplates.kt`.
     */
    val rowTemplateOf: String? = null,
    val rowTemplateCells: Map<String, String>? = null,
    /** Sul database: il template che prende ogni riga nuova ("Set as default"), o null. */
    val defaultRowTemplate: String? = null,
    /**
     * **Il template di sempre di una vista** (dal 09/12/2026, chiesto dall'utente per il Diario con dentro sogni e
     * settimane): sulla vista, il template delle righe nuove nate lì, "" per la pagina vuota; null = quello del
     * database ([defaultRowTemplate]). Vedi `defaultRowTemplateOf`.
     */
    val viewRowTemplate: String? = null,
    /**
     * **"Hide when empty"** (dal 09/12/2026, come su Notion): sul database, le proprietà che la pagina di una riga
     * non mostra quando sono vuote; "N more properties" le fa vedere. Null = tutte, come prima.
     */
    val hideWhenEmpty: List<String>? = null,
    /**
     * **Una proprietà Image come anteprima delle schede della galleria** (dal 02/12/2026, chiesto dall'utente, come
     * "Files & media" su Notion): l'id della colonna. Con lei `galleryCardPreview` vale "copertina", così una
     * versione vecchia mostra la copertina. Null: quello che dice `galleryCardPreview`.
     */
    val galleryPreviewColumn: String? = null,
    /**
     * **L'ordine delle viste** (dal 02/12/2026, chiesto dall'utente: sul telefono non si potevano riordinare), sul
     * database: gli id delle viste, compreso il suo. Null, o una vista che non c'è: quella di partenza e poi le
     * altre come sono nate. Vedi [inViewOrder].
     */
    val viewOrder: List<String>? = null,
    /**
     * **La copertina sul PC** (dal 13/11/2026, chiesto dall'utente: le
     * modifiche fatte sul PC non devono cambiarla sul telefono): l'altezza in
     * dp, scelta trascinandone il bordo di sotto, e ingrandimento e
     * spostamento scelti col "Reposition" del PC. Il telefono non li legge
     * (ha `PageEntity.coverScale`…); null = come prima (alta 160, inquadrata
     * come sul telefono).
     */
    val pcCoverHeight: Float? = null,
    val pcCoverScale: Float? = null,
    val pcCoverOffsetX: Float? = null,
    val pcCoverOffsetY: Float? = null,
    /**
     * **La copertina intera** (dal 16/11/2026, chiesto dall'utente per le
     * pagine di un suo database): `true` = nella striscia della pagina
     * l'immagine si vede tutta, ridotta per starci e al centro, invece di
     * riempirla tagliando sopra e sotto (sul PC la striscia è molto più larga
     * che alta). Senza voce nei menu: la mette uno script sulle pagine che la
     * vogliono.
     */
    val coverFit: Boolean? = null
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /** Un JSON rovinato vale come "tutto come Settings", invece di far chiudere l'app. */
        fun parse(text: String?): PageParagraph =
            text?.takeIf { it.isNotBlank() }
                ?.let { runCatching { json.decodeFromString<PageParagraph>(it) }.getOrNull() }
                ?: PageParagraph()

        /** Null quando la pagina segue Settings in tutto: la colonna resta vuota. */
        fun encode(paragraph: PageParagraph): String? =
            if (paragraph == PageParagraph()) null else json.encodeToString(paragraph)
    }
}

/** Il "Paragraph" di questa pagina: vedi `PageParagraph`. */
val PageEntity.paragraph: PageParagraph get() = PageParagraph.parse(paragraphJson)

/**
 * **Le misure che valgono per ogni blocco di una pagina**: quelle del
 * blocco, se ne ha, poi quelle della pagina, poi quelle di Settings.
 */
data class ParagraphLook(
    val page: PageParagraph = PageParagraph(),
    val appSpacing: Int = 0,
    val appGaps: ListGaps = ListGaps()
) {
    /** Lo spazio in più sopra e sotto il blocco, in punti (metà per parte). */
    fun spacingOf(block: BlockEntity): Int =
        block.paragraphAttrs?.spacing ?: page.blockSpacing ?: appSpacing

    /** Lo spazio della pagina, senza guardare i blocchi. */
    val pageSpacing: Int get() = page.blockSpacing ?: appSpacing

    /** Gli spazi dopo i marcatori della pagina, senza guardare i blocchi. */
    val pageGaps: ListGaps get() = page.gaps ?: appGaps

    /**
     * Lo spazio dopo il marcatore di [block], che è (o tiene il posto di) un
     * elenco di tipo [type]; null = come l'app l'ha sempre disegnato.
     */
    fun gapOf(block: BlockEntity?, type: BlockType): Int? =
        block?.paragraphAttrs?.markerGap ?: pageGaps.of(type)

    /** Vero se nessun livello cambia niente: la pagina si disegna come prima. */
    val isPlain: Boolean
        // La larghezza della pagina non cambia gli spazi fra i blocchi.
        get() = page.copy(fullWidth = null, coverFit = null) == PageParagraph() && appSpacing == 0 && appGaps.of(BlockType.NUMBERED_LIST_ITEM) == null &&
            appGaps.of(BlockType.BULLET_LIST_ITEM) == null && appGaps.of(BlockType.CHECKBOX) == null
}

/**
 * Dove cambia lo spazio fra i blocchi, fra queste righe in fila (quelle in
 * cima alla pagina, nel loro ordine): id della prima riga di testo che ha
 * uno spazio diverso da quella sopra → chiave del suo campo. Il campo di
 * testo condiviso ha una sola altezza di riga (vedi `CHECKBOX_LINE_HEIGHT`
 * nella schermata), quindi un gruppo con uno spazio suo è un campo a sé.
 *
 * La chiave è la riga **sopra** il confine: scrivendo nel gruppo, anche
 * con un Invio a inizio della sua prima riga, non cambia, e il campo col
 * cursore non si rifà.
 */
fun spacingStartsOf(
    blocks: List<BlockEntity>,
    look: ParagraphLook,
    isFlowing: (BlockType) -> Boolean
): Map<String, String> {
    var previous: BlockEntity? = null
    var previousSpacing = 0
    var starts: HashMap<String, String>? = null
    for (block in blocks) {
        if (!isFlowing(block.type)) {
            previous = null
            continue
        }
        val spacing = look.spacingOf(block)
        val above = previous
        if (above != null && spacing != previousSpacing) {
            if (starts == null) starts = HashMap()
            starts[block.id] = SPACING_KEY_PREFIX + above.id
        }
        previous = block
        previousSpacing = spacing
    }
    return starts ?: emptyMap()
}

/** Come comincia la chiave del campo di un gruppo di righe con uno spazio suo. */
const val SPACING_KEY_PREFIX = "space:"

/** La pagina principale di un Workspace: quella di sempre o una creata dopo (vedi `PageParagraph.workspace`). */
val PageEntity.isWorkspaceRoot: Boolean
    get() = id == PageEntity.ROOT_PAGE_ID || PageParagraph.parse(paragraphJson).workspace == true

/** Le viste nell'ordine scelto ([order], vedi `PageParagraph.viewOrder`); quelle che non ci sono restano in fondo, come erano. */
fun <T> List<T>.inViewOrder(order: List<String>?, id: (T) -> String): List<T> {
    if (order.isNullOrEmpty()) return this
    val place = order.withIndex().associate { it.value to it.index }
    return withIndex().sortedWith(compareBy({ place[id(it.value)] ?: Int.MAX_VALUE }, { it.index })).map { it.value }
}
