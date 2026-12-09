package com.gabriele.notionlocal.ui.navigation

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.i18n.DbStrings
import com.gabriele.notionlocal.ui.i18n.EditorStrings
import com.gabriele.notionlocal.ui.i18n.FindStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.ui.screen.PasteMode
import com.gabriele.notionlocal.viewmodel.FormatType

/**
 * **I comandi a cui l'utente dà i suoi tasti** (dal 26/11/2026, chiesto dall'utente: "una voce chiamata Custom
 * shortcut, dove posso aggiungere le shortcut come fa più o meno Word"). Ogni comando può avere più tasti; valgono
 * in tutta l'app sul PC, prima di quelli di sempre (vedi `Shortcuts.windowKey`). Si salvano in
 * `AppSettings.customShortcuts`, scritti come si leggono: "Ctrl+Shift+K".
 */
enum class ShortcutCommand(
    val format: FormatType? = null,
    val blockType: BlockType? = null,
    val pasteMode: PasteMode? = null
) {
    BOLD(format = FormatType.BOLD),
    ITALIC(format = FormatType.ITALIC),
    UNDERLINE(format = FormatType.UNDERLINE),
    STRIKETHROUGH(format = FormatType.STRIKETHROUGH),
    SPOILER(format = FormatType.SPOILER),
    SUBSCRIPT(format = FormatType.SUBSCRIPT),
    SUPERSCRIPT(format = FormatType.SUPERSCRIPT),
    TEXT(blockType = BlockType.PARAGRAPH),
    BULLETED_LIST(blockType = BlockType.BULLET_LIST_ITEM),
    NUMBERED_LIST(blockType = BlockType.NUMBERED_LIST_ITEM),
    TODO(blockType = BlockType.CHECKBOX),
    TOGGLE(blockType = BlockType.TOGGLE),
    QUOTE(blockType = BlockType.QUOTE),
    CALLOUT(blockType = BlockType.CALLOUT),
    CODE(blockType = BlockType.CODE),
    PASTE_KEEP_SOURCE(pasteMode = PasteMode.KEEP_SOURCE),
    PASTE_MATCH_DESTINATION(pasteMode = PasteMode.MATCH_DESTINATION),
    PASTE_TEXT_ONLY(pasteMode = PasteMode.TEXT_ONLY),
    NEW_PAGE,
    SEARCH,
    FIND_IN_PAGE,
    FIND_REPLACE,
    NEW_TAB,
    CLOSE_TAB;

    /** Il nome nella lingua dell'app, com'è nei menu. */
    val label: String
        get() = when (this) {
            BOLD -> EditorStrings.bold
            ITALIC -> EditorStrings.italic
            UNDERLINE -> EditorStrings.underline
            STRIKETHROUGH -> EditorStrings.strikethrough
            SPOILER -> EditorStrings.spoiler
            SUBSCRIPT -> EditorStrings.subscript
            SUPERSCRIPT -> EditorStrings.superscript
            TEXT -> EditorStrings.blockType("Text")
            BULLETED_LIST -> EditorStrings.blockType("Bulleted list")
            NUMBERED_LIST -> EditorStrings.blockType("Numbered list")
            TODO -> EditorStrings.blockType("To-do list")
            TOGGLE -> EditorStrings.blockType("Toggle list")
            QUOTE -> EditorStrings.blockType("Quote")
            CALLOUT -> EditorStrings.blockType("Callout")
            CODE -> EditorStrings.blockType("Code")
            PASTE_KEEP_SOURCE -> EditorStrings.pasteKeepSource
            PASTE_MATCH_DESTINATION -> EditorStrings.pasteMatchDestination
            PASTE_TEXT_ONLY -> EditorStrings.pasteTextOnly
            NEW_PAGE -> DbStrings.newPage
            SEARCH -> Strings.search
            FIND_IN_PAGE -> FindStrings.findInPage
            FIND_REPLACE -> FindStrings.replace
            NEW_TAB -> Strings.newTab
            CLOSE_TAB -> Strings.closeTab
        }
}

/** I tasti che si possono usare, col nome con cui si scrivono. */
private val KEY_NAMES: Map<Key, String> = listOf(
    Key.A to "A", Key.B to "B", Key.C to "C", Key.D to "D", Key.E to "E", Key.F to "F", Key.G to "G", Key.H to "H",
    Key.I to "I", Key.J to "J", Key.K to "K", Key.L to "L", Key.M to "M", Key.N to "N", Key.O to "O", Key.P to "P",
    Key.Q to "Q", Key.R to "R", Key.S to "S", Key.T to "T", Key.U to "U", Key.V to "V", Key.W to "W", Key.X to "X",
    Key.Y to "Y", Key.Z to "Z",
    Key.Zero to "0", Key.One to "1", Key.Two to "2", Key.Three to "3", Key.Four to "4", Key.Five to "5",
    Key.Six to "6", Key.Seven to "7", Key.Eight to "8", Key.Nine to "9",
    Key.F1 to "F1", Key.F2 to "F2", Key.F3 to "F3", Key.F4 to "F4", Key.F5 to "F5", Key.F6 to "F6",
    Key.F7 to "F7", Key.F8 to "F8", Key.F9 to "F9", Key.F10 to "F10", Key.F11 to "F11", Key.F12 to "F12",
    Key.Minus to "Minus", Key.Equals to "Equals", Key.Comma to "Comma", Key.Period to "Period", Key.Slash to "Slash",
    Key.Semicolon to "Semicolon", Key.Apostrophe to "Apostrophe", Key.LeftBracket to "LeftBracket",
    Key.RightBracket to "RightBracket", Key.Backslash to "Backslash", Key.Grave to "Grave",
    Key.Spacebar to "Space", Key.Enter to "Enter", Key.Insert to "Insert", Key.Delete to "Delete",
    Key.MoveHome to "Home", Key.MoveEnd to "End", Key.PageUp to "PageUp", Key.PageDown to "PageDown",
    Key.DirectionUp to "Up", Key.DirectionDown to "Down", Key.DirectionLeft to "Left", Key.DirectionRight to "Right"
).toMap()

private val FUNCTION_KEYS = (1..12).map { "F$it" }.toSet()

/**
 * Il tasto premuto scritto come si legge ("Ctrl+Shift+K"), o null se non può essere una scorciatoia: ci vuole Ctrl o
 * Alt, così le lettere restano da scrivere, a meno che non sia un tasto da F1 a F12.
 */
fun comboOf(event: KeyEvent): String? {
    if (event.type != KeyEventType.KeyDown) return null
    val name = KEY_NAMES[event.key] ?: return null
    if (!event.isCtrlPressed && !event.isAltPressed && name !in FUNCTION_KEYS) return null
    return buildString {
        if (event.isCtrlPressed) append("Ctrl+")
        if (event.isAltPressed) append("Alt+")
        if (event.isShiftPressed) append("Shift+")
        append(name)
    }
}

/** Le scorciatoie dell'utente: comando → i suoi tasti. */
fun customShortcuts(): Map<ShortcutCommand, List<String>> = AppSettings.customShortcuts.mapNotNull { (name, keys) ->
    ShortcutCommand.entries.firstOrNull { it.name == name }?.let { it to keys }
}.toMap()

/** Il comando a cui l'utente ha dato i tasti [combo], o null. */
fun customCommandFor(combo: String): ShortcutCommand? =
    customShortcuts().entries.firstOrNull { combo in it.value }?.key

/** Il comando dell'utente per il tasto premuto, o null. */
fun customCommandOf(event: KeyEvent): ShortcutCommand? = comboOf(event)?.let(::customCommandFor)

/** Dà i tasti [combo] a [command], togliendoli al comando che li aveva. */
fun assignShortcut(command: ShortcutCommand, combo: String) {
    val next = AppSettings.customShortcuts.mapValues { (_, keys) -> keys - combo }.toMutableMap()
    next[command.name] = next[command.name].orEmpty() + combo
    AppSettings.customShortcuts = next.filterValues { it.isNotEmpty() }
}

/** Toglie i tasti [combo] a [command]. */
fun removeShortcut(command: ShortcutCommand, combo: String) {
    val next = AppSettings.customShortcuts.toMutableMap()
    next[command.name] = next[command.name].orEmpty() - combo
    AppSettings.customShortcuts = next.filterValues { it.isNotEmpty() }
}

/**
 * **Le scorciatoie di sempre dei comandi della lista**: dal 09/12/2026 la lista le mostra accanto al comando (trovato
 * dall'utente nel collaudo: la finestra diceva che dei tasti erano già usati, ma nella lista non si vedevano).
 */
private val BUILT_IN_KEYS: Map<String, ShortcutCommand> = mapOf(
    "Ctrl+Shift+V" to ShortcutCommand.PASTE_MATCH_DESTINATION,
    "Ctrl+B" to ShortcutCommand.BOLD,
    "Ctrl+I" to ShortcutCommand.ITALIC,
    "Ctrl+U" to ShortcutCommand.UNDERLINE,
    "Ctrl+S" to ShortcutCommand.STRIKETHROUGH,
    "Ctrl+Shift+S" to ShortcutCommand.SPOILER,
    "Ctrl+F" to ShortcutCommand.FIND_IN_PAGE,
    "Ctrl+H" to ShortcutCommand.FIND_REPLACE,
    "Ctrl+P" to ShortcutCommand.SEARCH,
    "Ctrl+N" to ShortcutCommand.NEW_PAGE,
    "Ctrl+T" to ShortcutCommand.NEW_TAB,
    "Ctrl+W" to ShortcutCommand.CLOSE_TAB
)

/** Le scorciatoie di sempre che non sono comandi della lista: il nome e i tasti. La lista le mostra in fondo. */
val fixedShortcuts: List<Pair<String, List<String>>>
    get() = listOf(
        EditorStrings.copy to listOf("Ctrl+C"),
        EditorStrings.cut to listOf("Ctrl+X"),
        EditorStrings.paste to listOf("Ctrl+V"),
        EditorStrings.undo to listOf("Ctrl+Z"),
        EditorStrings.redo to listOf("Ctrl+Y", "Ctrl+Shift+Z"),
        EditorStrings.selectAll to listOf("Ctrl+A")
    )

/** La scorciatoia di sempre che i tasti [combo] sostituiscono, per dirlo prima di assegnarli. */
fun builtInShortcutName(combo: String): String? =
    BUILT_IN_KEYS[combo]?.label ?: fixedShortcuts.firstOrNull { combo in it.second }?.first

/** I tasti di sempre di [command] che valgono ancora: quelli che l'utente non ha dato a un comando. */
fun builtInShortcutsOf(command: ShortcutCommand): List<String> =
    BUILT_IN_KEYS.filterValues { it == command }.keys.filter { customCommandFor(it) == null }

/**
 * **Come incollare con il tasto premuto in un campo di testo**: quello che l'utente ha dato a un incolla, o
 * **Ctrl+Maiusc+V** con la formattazione di dove arriva (dal 26/11/2026, chiesto dall'utente), come "Match
 * Destination Formatting" del menu. Null: il tasto non incolla (anche Ctrl+Maiusc+V, se l'utente l'ha dato ad altro).
 */
fun pasteModeOf(event: KeyEvent): PasteMode? {
    val combo = comboOf(event) ?: return null
    customCommandFor(combo)?.let { return it.pasteMode }
    return PasteMode.MATCH_DESTINATION.takeIf { combo == "Ctrl+Shift+V" }
}
