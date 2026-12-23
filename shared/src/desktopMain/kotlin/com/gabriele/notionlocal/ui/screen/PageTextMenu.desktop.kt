package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.LocalTextContextMenu
import androidx.compose.foundation.text.TextContextMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import com.gabriele.notionlocal.ui.navigation.pasteModeOf

/**
 * Sul PC il campo di testo apre il suo menu del tasto destro da
 * `LocalTextContextMenu`: qui al suo posto c'è quello della pagina. Da Compose
 * arrivano le azioni vere del campo (taglia, copia, incolla: quelle di Ctrl+X,
 * Ctrl+C, Ctrl+V), che la pagina mette nel suo menu. Esc lo chiude, perché il
 * menu non prende il fuoco e i tasti arrivano al campo.
 *
 * I tasti li legge `keys`, nel modifier del campo: il riquadro di [TextContextMenu.Area] sta dentro il campo, e i
 * tasti vanno al campo e a quello che lo contiene, non dentro (fino al 23/12/2026 Ctrl+Maiusc+V non incollava
 * niente, trovato dall'utente).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun PageTextMenuArea(content: @Composable (keys: Modifier) -> Unit) {
    val host = LocalPageTextMenu.current
    if (host == null) {
        PasteShortcuts(content)
        return
    }
    val menu = remember(host) { PageTextContextMenu(host) }
    CompositionLocalProvider(LocalTextContextMenu provides menu) {
        PasteShortcuts { paste -> content(Modifier.onPreviewKeyEvent(menu::onKey).then(paste)) }
    }
}

/**
 * Il menu di prima (quello della pagina, o di Compose) con in più l'incolla del campo da tenere a mano: lo dà
 * Compose solo al menu, in [TextContextMenu.Area]. Dal 23/12/2026 anche nelle celle dei database (chiesto
 * dall'utente).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun PasteShortcuts(content: @Composable (keys: Modifier) -> Unit) {
    val outer = LocalTextContextMenu.current
    val clipboard = LocalClipboardManager.current as? LinkClipboard
    val menu = remember(outer) { PasteKeysMenu(outer) }
    CompositionLocalProvider(LocalTextContextMenu provides menu) {
        content(
            Modifier.onPreviewKeyEvent { event ->
                // **Ctrl+Maiusc+V** incolla con la formattazione di dove arriva (dal 26/11/2026, chiesto dall'utente),
                // come "Match Destination Formatting" del menu; e così i tasti dati a un incolla in "Custom shortcuts".
                val mode = pasteModeOf(event) ?: return@onPreviewKeyEvent false
                val paste = menu.manager?.paste?.takeIf { it.enabled } ?: return@onPreviewKeyEvent false
                clipboard?.nextPasteMode = mode
                paste.execute?.invoke()
                true
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class PasteKeysMenu(private val outer: TextContextMenu) : TextContextMenu {
    var manager: TextContextMenu.TextManager? = null

    @Composable
    override fun Area(textManager: TextContextMenu.TextManager, state: ContextMenuState, content: @Composable () -> Unit) {
        SideEffect { manager = textManager }
        outer.Area(textManager, state, content)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class PageTextContextMenu(private val host: PageTextMenuHost) : TextContextMenu {
    fun onKey(event: KeyEvent): Boolean {
        if (event.key == Key.Escape && event.type == KeyEventType.KeyDown && host.isOpen()) {
            host.close()
            return true
        }
        return false
    }

    @Composable
    override fun Area(textManager: TextContextMenu.TextManager, state: ContextMenuState, content: @Composable () -> Unit) {
        val manager by rememberUpdatedState(textManager)
        val where = remember { arrayOfNulls<LayoutCoordinates>(1) }
        val edit = remember {
            fun run(action: () -> TextContextMenu.Action?) {
                action()?.takeIf { it.enabled }?.execute?.invoke()
            }
            TextEditActions(
                cut = { run { manager.cut } },
                copy = { run { manager.copy } },
                paste = { run { manager.paste } }
            )
        }
        Box(
            modifier = Modifier
                .onGloballyPositioned { where[0] = it }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
                            val at = where[0]?.takeIf { it.isAttached }?.localToWindow(event.changes.first().position) ?: continue
                            // Fermato qui: il menu di Compose non si apre anche lui.
                            event.changes.forEach { it.consume() }
                            host.open(at, edit)
                        }
                    }
                }
        ) {
            content()
        }
    }
}
