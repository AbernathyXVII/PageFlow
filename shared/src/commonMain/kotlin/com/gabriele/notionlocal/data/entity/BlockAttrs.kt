package com.gabriele.notionlocal.data.entity

import com.gabriele.notionlocal.data.buttons.ButtonConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * **Quello che un blocco ha in più del testo** (dal 06/10/2026), salvato in
 * `BlockEntity.attrsJson`.
 *
 * Serve ai blocchi chiesti dall'utente quel giorno — riquadro, codice,
 * immagine, video, audio, file, segnalibro, link a una pagina — e ognuno
 * usa solo le voci che lo riguardano. Una colonna sola in JSON invece di
 * dieci colonne quasi sempre vuote: ogni voce ha un valore predefinito,
 * quindi aggiungerne una domani non chiede una migrazione, come per
 * `RichTextSpan`.
 *
 * I file stanno nella cartella delle immagini dell'app (`PageImageStore`),
 * per **nome** e non per percorso: lo stesso motivo per cui ci stanno le
 * icone e le copertine.
 */
@Serializable
data class BlockAttrs(
    /** Il file copiato dentro l'app: l'immagine, il video, l'audio o il file. */
    val file: String? = null,
    /** Un indirizzo: il video o l'audio presi da un link, il sito del segnalibro, il file da un link. */
    val url: String? = null,
    /** Il nome del file com'era sul telefono; per il segnalibro, il titolo del sito. */
    val name: String? = null,
    /** Il tipo del file ("video/mp4", "application/pdf"…): serve per aprirlo con l'app giusta. */
    val mime: String? = null,
    /** Quanto pesa il file, in byte. */
    val size: Long? = null,
    /** L'immagine: quanto è larga, in frazione della larghezza della pagina (da 0,2 a 1). */
    val width: Float? = null,
    /**
     * L'immagine, dopo "Full resize" (dal 20/10/2026): dove comincia da
     * sinistra, in frazione della larghezza della pagina; null = al centro.
     */
    val left: Float? = null,
    /**
     * L'immagine, dopo "Full resize": quanto è alta rispetto a quanto è larga
     * (il riquadro, che l'immagine riempie); null = la sua forma.
     */
    val aspect: Float? = null,
    /** Il codice: il linguaggio scelto, col nome com'è nell'elenco (`CODE_LANGUAGES`). */
    val language: String? = null,
    /** Il riquadro: l'emoji dell'icona; null = 💡, "" = nessuna icona. */
    val icon: String? = null,
    /** Il riquadro: l'immagine messa al posto dell'emoji. */
    val iconImage: String? = null,
    /** Il riquadro: un'icona di Material, "Home" o "Home|#E03E3E" (vedi `IconSymbol`). */
    val symbol: String? = null,
    /** Il riquadro: il colore dello sfondo, "#RRGGBB"; null = il grigio di sempre. */
    val color: String? = null,
    /** "Link to page": la pagina richiamata. */
    val pageId: String? = null,
    /** Il segnalibro: la descrizione del sito. */
    val description: String? = null,
    /** Il segnalibro: l'immagine di anteprima del sito, scaricata nell'app. */
    val image: String? = null,
    /**
     * **Testo che tiene il posto di un elenco** (dal 18/10/2026, chiesto
     * dall'utente, come su Word): il tipo dell'elenco da cui viene
     * ("BULLET_LIST_ITEM" o "NUMBERED_LIST_ITEM"). Il primo backspace a
     * inizio di un elemento toglie il numero o il pallino ma il testo resta
     * dov'era, allineato agli altri; il secondo lo porta a sinistra. Conta
     * solo su un paragrafo, e cambiando tipo se ne va (vedi
     * `PageRepository.setBlockType`).
     */
    val listIndent: String? = null,
    /**
     * **Un punto di arrivo dei collegamenti** (dal 20/10/2026, chiesto
     * dall'utente, come l'indice di un libro su Kindle): segnato dal menu dei
     * sei puntini, compare in "In this page" nella finestra del collegamento.
     * Vedi `BlockLinks.kt`.
     */
    val linkTarget: Boolean = false,
    /**
     * **Una voce dell'indice a destra della pagina** (dal 18/11/2026, chiesto
     * dall'utente: "un'opzione specifica chiamata Flag (for Table of content)"):
     * segnato dal menu dei sei puntini. Nell'indice ci sono solo i blocchi così,
     * non più da soli i titoli grandi. Vedi `tocTargetsOf`.
     */
    val tocFlag: Boolean = false,
    /**
     * **Il segno scelto di una voce di elenco** (dal 25/11/2026, chiesto
     * dall'utente: "anche se l'indentazione non lo rispetta, io vorrei scrivere
     * 1), 1. o il resto"): quale dei pallini (`BULLET_MARKERS`) o dei modi di
     * scrivere i numeri (`NUMBERED_STYLES`); null = quello del livello di rientro.
     */
    val listMarker: Int? = null,
    /**
     * **"Paragraph" di un gruppo di righe** (dal 21/10/2026, chiesto
     * dall'utente, come su Word): lo spazio in più fra questo blocco e quelli
     * vicini, in punti; null = quello della pagina. Vedi `ParagraphLook`.
     */
    val spacing: Int? = null,
    /**
     * Lo spazio fra il numero, il pallino o la casella e il primo carattere,
     * in punti; null = quello della pagina. Vedi `ParagraphLook`.
     */
    val markerGap: Int? = null,
    /**
     * **Il bottone** (dal 27/10/2026): nome, emoji e azioni. Vedi
     * `data/buttons/Buttons.kt`.
     */
    val button: ButtonConfig? = null,
    /**
     * **La copia collegata di un bottone** (dal 27/10/2026, chiesto
     * dall'utente: "effettuare dei collegamenti ai bottoni se li voglio
     * spostare da qualche altra parte"): l'id del blocco del bottone vero, di
     * cui questo mostra il nome ed esegue le azioni. Cambiando le azioni da
     * una copia cambiano quelle del bottone vero, quindi di tutte.
     */
    val buttonLink: String? = null,
    /** **Il widget del blocco** (dal 02/12/2026, `BlockType.WIDGET`): vedi `WidgetRef`. */
    val widget: com.gabriele.notionlocal.data.widgets.WidgetRef? = null,
    /**
     * **Il gruppo di un blocco sincronizzato** (dal 03/11/2026): le copie con
     * lo stesso id hanno le stesse righe, in qualunque pagina stiano.
     */
    val syncId: String? = null,
    /**
     * **Lo stile di un divisore** (dal 18/11/2026, chiesto dall'utente, come in Word): null = la riga
     * sottile di sempre ("---"), poi [DividerStyle] per nome ("===" doppia, "___" spessa, "***" a
     * puntini, "~~~" a onda).
     */
    val divider: String? = null,
    /**
     * **L'immagine a sinistra, al centro o a destra** (dal 18/11/2026, chiesto dall'utente, come su
     * Notion): "LEFT", "CENTER" o "RIGHT"; null = com'era (al centro, o dove l'ha messa "Full resize").
     * Dal 08/12/2026 anche il testo dei tipi in [ALIGNABLE_TYPES] (vedi `BlockEntity.textAlign`).
     */
    val align: String? = null,
    /** La didascalia sotto l'immagine, che ne segue l'allineamento; null = nessuna. */
    val caption: String? = null,
    /**
     * **La didascalia di lato** (dal 26/11/2026, chiesto dall'utente): [IMAGE_LEFT] o [IMAGE_RIGHT] dell'immagine;
     * null = sotto.
     */
    val captionSide: String? = null,
    /**
     * **Come sta la didascalia** (dal 26/11/2026, chiesto dall'utente): [CAPTION_START], [CAPTION_CENTER] o
     * [CAPTION_END], cioè sotto l'immagine a sinistra, al centro o a destra, e di lato in alto, al centro o in
     * basso. Null = sotto segue l'allineamento dell'immagine, di lato in alto.
     */
    val captionAlign: String? = null,
    /** Il titolo sopra l'immagine, che ne segue l'allineamento; null = nessuno. */
    val imageTitle: String? = null,
    /**
     * Le larghezze delle colonne di una tabella in proporzione fra loro, come le scriveva la v0.156.6 (la tabella
     * riempiva sempre la pagina). Si leggono ancora finché non c'è [tableColWidthsDp]; null = tutte uguali.
     */
    val tableColWidths: List<Float>? = null,
    /**
     * **Le larghezze delle colonne di una tabella, in punti** (dal 24/11/2026, chiesto dall'utente: "Vorrei che la
     * tabella sia larga fin quando desidero io"): una per colonna, scelte trascinandone il bordo col mouse; la
     * tabella è larga quanto la loro somma. Quelle che mancano, come una colonna aggiunta dopo, valgono 160.
     * Null = le colonne riempiono la pagina.
     */
    val tableColWidthsDp: List<Float>? = null,
    /**
     * **Lo stile delle celle di una tabella** (dal 26/11/2026, chiesto dall'utente: Ctrl+B, Ctrl+U e Ctrl+I sulle
     * celle scelte): "riga:colonna" → le lettere degli stili della cella intera, "B" grassetto, "I" corsivo, "U"
     * sottolineato, "S" barrato. Null = nessuna cella con uno stile.
     */
    val tableCellStyles: Map<String, String>? = null
) {
    /** L'elenco di cui questo paragrafo tiene il posto, o null. */
    val listIndentType: BlockType?
        get() = listIndent?.let { name -> LIST_INDENT_TYPES.find { it.name == name } }

    /** I file dell'app che questo blocco usa: vanno copiati con lui e cancellati con lui. */
    val files: List<String> get() = listOfNotNull(file, iconImage, image, button?.iconImage)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /** Le voci di un blocco; un JSON rovinato vale come vuoto, invece di far chiudere l'app. */
        fun parse(attrsJson: String?): BlockAttrs =
            attrsJson?.takeIf { it.isNotBlank() }
                ?.let { runCatching { json.decodeFromString<BlockAttrs>(it) }.getOrNull() }
                ?: BlockAttrs()

        fun encode(attrs: BlockAttrs): String = json.encodeToString(attrs)
    }
}

/** Le voci in più di un blocco: vedi `BlockAttrs`. */
val BlockEntity.attrs: BlockAttrs get() = BlockAttrs.parse(attrsJson)

/** I valori di `BlockAttrs.align`. */
const val IMAGE_LEFT = "LEFT"
const val IMAGE_CENTER = "CENTER"
const val IMAGE_RIGHT = "RIGHT"

// I tre allineamenti della didascalia (vedi `BlockAttrs.captionAlign`).
const val CAPTION_START = "START"
const val CAPTION_CENTER = "CENTER"
const val CAPTION_END = "END"

/** Gli stili dei divisori, coi tre caratteri che scritti da soli in una riga li fanno (vedi `BlockAttrs.divider`). */
enum class DividerStyle(val shortcut: String) { SINGLE("---"), DOUBLE("==="), THICK("___"), DOTTED("***"), WAVY("~~~") }

/** Lo stile di questo divisore. */
val BlockEntity.dividerStyle: DividerStyle
    get() = attrs.divider?.let { name -> DividerStyle.entries.find { it.name == name } } ?: DividerStyle.SINGLE

/** Gli elenchi di cui un paragrafo può tenere il posto: vedi `BlockAttrs.listIndent`. */
val LIST_INDENT_TYPES = setOf(BlockType.BULLET_LIST_ITEM, BlockType.NUMBERED_LIST_ITEM)

/**
 * L'elenco di cui questo blocco tiene il posto, se è un paragrafo che lo
 * tiene; null per tutti gli altri.
 */
val BlockEntity.heldListType: BlockType?
    get() = if (type == BlockType.PARAGRAPH) attrs.listIndentType else null

/**
 * Le voci di una riga nuova nata andando a capo da questa: il posto
 * dell'elenco, se questa lo tiene (resta allineata anche lei, come su
 * Word), e il suo "Paragraph" (dal 21/10/2026: come su Word, il paragrafo
 * nuovo ha le misure di quello da cui nasce); nient'altro.
 */
fun BlockEntity.attrsForNewLine(): String {
    val paragraph = paragraphAttrs
    val kept = BlockAttrs(
        listIndent = heldListType?.name,
        spacing = paragraph?.spacing,
        markerGap = paragraph?.markerGap,
        // La voce dopo ha lo stesso segno scelto (vedi `BlockAttrs.listMarker`).
        listMarker = listMarker,
        // E lo stesso allineamento, come su Word.
        align = textAlign
    )
    return if (kept == BlockAttrs()) "{}" else BlockAttrs.encode(kept)
}

/**
 * **Le righe di testo a sinistra, al centro o a destra** (dal 08/12/2026, chiesto dall'utente: "l'Allign a destra,
 * centro e sinistra anche dei blocchi"): i tipi il cui testo segue `BlockAttrs.align`.
 */
val ALIGNABLE_TYPES = setOf(
    BlockType.PARAGRAPH, BlockType.BULLET_LIST_ITEM, BlockType.NUMBERED_LIST_ITEM, BlockType.CHECKBOX,
    BlockType.TOGGLE, BlockType.CALLOUT, BlockType.QUOTE
)

/** Dove sta il testo di questa riga, [IMAGE_CENTER] o [IMAGE_RIGHT]; null = a sinistra. Il JSON si apre solo se c'è. */
val BlockEntity.textAlign: String?
    get() = if (type in ALIGNABLE_TYPES && attrsJson.contains("\"align\"")) attrs.align?.takeIf { it != IMAGE_LEFT } else null

/** Il segno scelto di una voce di elenco (`BlockAttrs.listMarker`); il JSON si apre solo se c'è. */
val BlockEntity.listMarker: Int?
    get() = if (attrsJson.contains("\"listMarker\"")) attrs.listMarker else null

/**
 * Le voci del blocco, solo se ha un "Paragraph" suo; null altrimenti. Si
 * legge per ogni riga a ogni tasto: senza quelle due parole nel testo il
 * JSON non si apre nemmeno.
 */
val BlockEntity.paragraphAttrs: BlockAttrs?
    get() = if (attrsJson.contains("\"spacing\"") || attrsJson.contains("\"markerGap\"")) attrs else null

/** L'emoji di riserva di un riquadro, quella con cui nasce: la lampadina, come su Notion. */
const val DEFAULT_CALLOUT_ICON = "💡"

/**
 * I tipi che si scrivono **su più righe dentro un blocco solo**: l'Invio
 * va a capo dentro il riquadro, la citazione o il codice invece di fare
 * una riga nuova sotto. Diventando un tipo che sta su una riga, il loro
 * testo si divide in tante righe quante sono le sue (vedi
 * `PageRepository.convertMultiline`).
 */
val MULTILINE_TYPES = setOf(BlockType.CALLOUT, BlockType.QUOTE, BlockType.CODE)

/** I blocchi che mostrano un file o un indirizzo e non hanno testo da scrivere. */
val MEDIA_TYPES = setOf(BlockType.IMAGE, BlockType.VIDEO, BlockType.AUDIO, BlockType.FILE, BlockType.BOOKMARK, BlockType.EMBED)
