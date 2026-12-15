package com.gabriele.notionlocal.ui.navigation

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.ui.screen.undoKeyOf
import com.gabriele.notionlocal.ui.theme.PcZoom
import com.gabriele.notionlocal.ui.theme.zoomKeyOf
import com.gabriele.notionlocal.viewmodel.FormatType

/**
 * **Le scorciatoie del testo selezionato in una pagina** (dal 16/11/2026,
 * chiesto dall'utente): ogni pagina aperta nella finestra dice qui se ha del
 * testo selezionato e, se sì, lo cambia. Senza testo selezionato rispondono
 * falso, e il tasto fa quello di sempre (Ctrl + e Ctrl − lo zoom).
 */
interface SelectionShortcuts {
    /** Lo stile [type] sul testo selezionato, come il pulsante della barra Aa; falso senza testo selezionato. */
    fun format(type: FormatType): Boolean

    /** Il corpo del testo selezionato di uno scatto più grande ([bigger]) o più piccolo; falso senza testo selezionato. */
    fun resize(bigger: Boolean): Boolean

    /**
     * Le righe scelte (o quella col cursore) diventano del tipo [type], da una scorciatoia di "Custom shortcuts"
     * (dal 26/11/2026); falso se la pagina non ha righe da cambiare.
     */
    fun turnInto(type: BlockType): Boolean = false
}

/**
 * **Su e giù fra le pagine di un database nel peek** (dal 24/11/2026, chiesto dall'utente sul PC): ogni
 * pagina aperta dice se la si sta usando e, se può, va alla riga prima o dopo (vedi `RowNavigation`).
 */
interface RowArrows {
    /** Vero se la pagina ha il cursore o qualcosa di selezionato: allora le frecce sono sue. */
    fun busy(): Boolean

    /** Alla riga sotto ([down]) o sopra; falso se questa pagina non lo fa o lì non c'è una riga. */
    fun move(down: Boolean): Boolean
}

/** Ctrl+B, Ctrl+I, Ctrl+U, Ctrl+S e Ctrl+Maiusc+S: lo stile che chiedono, null per gli altri tasti. */
fun selectionFormatOf(event: KeyEvent): FormatType? {
    if (event.type != KeyEventType.KeyDown || !event.isCtrlPressed || event.isAltPressed) return null
    return when (event.key) {
        Key.B -> FormatType.BOLD.takeUnless { event.isShiftPressed }
        Key.I -> FormatType.ITALIC.takeUnless { event.isShiftPressed }
        Key.U -> FormatType.UNDERLINE.takeUnless { event.isShiftPressed }
        Key.S -> if (event.isShiftPressed) FormatType.SPOILER else FormatType.STRIKETHROUGH
        else -> null
    }
}

/**
 * **Le scorciatoie da tastiera del PC** (dal 09/11/2026): la finestra le
 * riceve tutte (anche senza un campo col cursore) e chiede qui; a rispondere è
 * la navigazione aperta (`AppNavHost`), finché c'è.
 */
open class Shortcuts {
    /** La ricerca in tutta l'app: Ctrl+P, e Ctrl+F fuori dalle pagine. */
    var openSearch: (() -> Unit)? = null

    /**
     * **"Find in page"** (dal 01/12/2026): le pagine aperte, l'ultima arrivata per ultima (un peek sopra la pagina).
     * Ctrl+F apre la barra, Ctrl+H anche "Replace" (vero). Vedi `FindInPage.kt`.
     */
    val findInPage = mutableListOf<(Boolean) -> Unit>()

    /** Ctrl+N: una pagina nuova (dal 10/11/2026). */
    var newPage: (() -> Unit)? = null

    /** Ctrl+T: una scheda nuova sul menu principale, come il + (dal 12/11/2026, vedi `PcTabs`). */
    var newTab: (() -> Unit)? = null

    /** Ctrl+W: chiude la scheda aperta, come la sua × (dal 12/11/2026). */
    var closeTab: (() -> Unit)? = null

    /** Le pagine aperte (anche più di una, con un'anteprima di lato): l'ultima arrivata per prima. */
    val selection = mutableListOf<SelectionShortcuts>()

    /** Le pagine aperte che sanno andare alla riga prima o dopo con le frecce (vedi [RowArrows]). */
    val rowArrows = mutableListOf<RowArrows>()

    /**
     * Un tasto che nella finestra non ha preso nessuno (un campo col cursore o una cella prendono le frecce
     * prima): su e giù, senza altri tasti e con le pagine libere, vanno alla riga prima o dopo nel peek.
     */
    fun unhandledKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed || event.isShiftPressed) return false
        val down = when (event.key) {
            Key.DirectionDown -> true
            Key.DirectionUp -> false
            else -> return false
        }
        if (rowArrows.any { it.busy() }) return false
        return rowArrows.asReversed().any { it.move(down) }
    }

    /** Vero se una pagina aveva del testo selezionato e ci ha messo lo stile. */
    fun formatSelection(type: FormatType): Boolean = selection.asReversed().any { it.format(type) }

    /** Vero se una pagina aveva del testo selezionato e ne ha cambiato il corpo. */
    fun resizeSelection(bigger: Boolean): Boolean = selection.asReversed().any { it.resize(bigger) }

    /** Mentre "Custom shortcuts" aspetta i tasti nuovi (dal 26/11/2026): la finestra non ne fa niente. */
    var capturing = false

    /**
     * **Ctrl+Z e Ctrl+Y sulle misure delle tabelle** (dal 08/12/2026, chiesto dall'utente) **e sul pallino per
     * riempire** (dal 15/12/2026): la tabella che ha cambiato per ultima una larghezza, un'altezza o delle celle col
     * pallino (vero = annulla; risponde se l'ha fatto). Sono suoi finché non si preme un altro tasto o non ha più
     * niente da annullare; poi tornano alla pagina.
     */
    var tableUndo: ((Boolean) -> Boolean)? = null

    /** Una scorciatoia dell'utente (non un incolla: quelli li fa il campo, vedi `pasteModeOf`). */
    private fun runCustom(command: ShortcutCommand) {
        command.format?.let { formatSelection(it) }
        command.blockType?.let { type -> selection.asReversed().any { it.turnInto(type) } }
        when (command) {
            ShortcutCommand.NEW_PAGE -> newPage
            ShortcutCommand.SEARCH -> openSearch
            ShortcutCommand.FIND_IN_PAGE -> findInPage.lastOrNull()?.let { open -> { open(false) } }
            ShortcutCommand.FIND_REPLACE -> findInPage.lastOrNull()?.let { open -> { open(true) } }
            ShortcutCommand.NEW_TAB -> newTab
            ShortcutCommand.CLOSE_TAB -> closeTab
            else -> null
        }?.invoke()
    }

    /** Un tasto arrivato alla finestra del PC, prima di tutti: vero se era una scorciatoia ed è stata fatta. */
    fun windowKey(event: KeyEvent): Boolean {
        if (capturing) return false
        tableUndo?.let { table ->
            val undo = undoKeyOf(event)
            if (undo != null) {
                if (table(undo)) return true
            } else if (event.type == KeyEventType.KeyDown && event.key !in MODIFIER_KEYS) {
                tableUndo = null
            }
        }
        // Prima quelle scelte dall'utente in "Custom shortcuts" (dal 26/11/2026): valgono più di quelle di sempre.
        // I tasti dati a un comando non fanno più quello di sempre; quelli di un incolla vanno al campo col cursore.
        customCommandOf(event)?.let { command ->
            if (command.pasteMode != null) return false
            runCustom(command)
            return true
        }
        // Lo zoom come nei browser: Ctrl + e Ctrl − (vedi `PcZoom`). Con del testo
        // selezionato in una pagina, invece, il suo corpo (dal 16/11/2026).
        zoomKeyOf(event)?.let { bigger ->
            if (!resizeSelection(bigger)) PcZoom.step(bigger)
            return true
        }
        // Grassetto, corsivo, sottolineato, barrato e spoiler sul testo selezionato (vedi `SelectionShortcuts`).
        selectionFormatOf(event)?.let { type ->
            if (formatSelection(type)) return true
        }
        val shortcut = when {
            event.type != KeyEventType.KeyDown || !event.isCtrlPressed -> null
            // In una pagina Ctrl+F cerca dentro di lei, come in Word, in Notion e nei browser (dal 01/12/2026);
            // la ricerca in tutta l'app è Ctrl+P, come in Notion.
            event.key == Key.F -> findInPage.lastOrNull()?.let { open -> { open(false) } } ?: openSearch
            event.key == Key.H -> findInPage.lastOrNull()?.let { open -> { open(true) } }
            event.key == Key.P -> openSearch
            event.key == Key.N -> newPage
            // Le schede, come nei browser (vedi `PcTabs`).
            event.key == Key.T -> newTab
            event.key == Key.W -> closeTab
            else -> null
        }
        shortcut?.invoke()
        return shortcut != null
    }
}

/** Ctrl, Maiusc, Alt e Windows da soli: premuti per arrivare a Ctrl+Z non contano come "un altro tasto". */
private val MODIFIER_KEYS = setOf(Key.CtrlLeft, Key.CtrlRight, Key.ShiftLeft, Key.ShiftRight, Key.AltLeft, Key.AltRight, Key.MetaLeft, Key.MetaRight)

/** Quelle di sempre: sul telefono, nei test e dove una finestra non ne dà di sue. */
object AppShortcuts : Shortcuts()

/**
 * **Le scorciatoie della finestra** (dal 13/11/2026): con le schede staccate
 * in un'altra finestra (vedi `PcTabs`) ogni finestra ha le sue, e Ctrl+T apre
 * la scheda in quella dove si è.
 */
val LocalShortcuts = staticCompositionLocalOf<Shortcuts> { AppShortcuts }
