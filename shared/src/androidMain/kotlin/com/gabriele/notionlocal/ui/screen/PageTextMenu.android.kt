package com.gabriele.notionlocal.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Sul telefono niente tasto destro: il campo resta com'è (la barra sta sopra la tastiera). */
@Composable
actual fun PageTextMenuArea(content: @Composable (keys: Modifier) -> Unit) = content(Modifier)

@Composable
actual fun PasteShortcuts(content: @Composable (keys: Modifier) -> Unit) = content(Modifier)
