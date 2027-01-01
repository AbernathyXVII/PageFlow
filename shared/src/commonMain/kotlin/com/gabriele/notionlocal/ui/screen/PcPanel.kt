package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color

/**
 * Sul PC le finestrelle sono un riquadro accanto al clic (vedi
 * `PcPanel.desktop.kt`), chiamato da `NoteBottomSheet` al posto del pannello
 * che sale dal basso. Sul telefono non si usa. [avoid] è la parte della
 * finestra da lasciare scoperta (il widget per cui si sceglie), se c'è.
 */
@Composable
expect fun PcPanel(
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    containerColor: Color,
    avoid: Rect?,
    content: @Composable ColumnScope.() -> Unit
)
