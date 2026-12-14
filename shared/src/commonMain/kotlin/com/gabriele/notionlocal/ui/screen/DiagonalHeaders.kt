package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * **"Diagonal headers"** (dal 01/12/2026, chiesto dall'utente come in Excel, per leggere i nomi lunghi delle
 * proprietà in colonne strette): la riga dei titoli si alza quanto serve al nome più lungo, ogni nome sale
 * inclinato a 45° nella sua striscia, e le linee fra le colonne si inclinano con lui. Una voce delle
 * impostazioni della vista (`PageParagraph.diagonalHeaders`).
 */
val LocalDiagonalHeaders = compositionLocalOf { false }

/** Dentro la riga dei titoli inclinati, quanto è alta; null fuori da lei o con i titoli dritti. */
val LocalDiagonalHeaderHeight = compositionLocalOf<Dp?> { null }

/** La colonna il cui titolo inclinato è stato toccato: la sua cella apre il menu (vedi [diagonalHeaderTaps]). */
val LocalHeaderMenuRequest = compositionLocalOf<MutableState<String?>?> { null }

/**
 * **Un tocco sulla riga dei titoli inclinati va alla colonna della sua striscia** (dal 01/12/2026): un nome
 * inclinato passa sopra le colonne alla sua destra, e il riquadro di ognuna sta solo sopra di lei. Il punto
 * scende a 45° fino al fondo della riga, dove le colonne ([columns] da sinistra, con la loro larghezza) stanno
 * una accanto all'altra, separate da [separator]. Prima dei figli: fuori dalle strisce (il "+") il tocco passa.
 */
fun Modifier.diagonalHeaderTaps(columns: List<Pair<String, Dp>>, separator: Dp, onTap: (String) -> Unit): Modifier =
    pointerInput(columns, separator) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val x = down.position.x - (size.height - down.position.y)
            var left = 0f
            var hit: String? = null
            for ((key, width) in columns) {
                val right = left + width.toPx()
                if (x >= left && x < right) {
                    hit = key
                    break
                }
                left = right + separator.toPx()
            }
            val key = hit ?: return@awaitEachGesture
            down.consume()
            val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
            up.consume()
            onTap(key)
        }
    }

private const val SIN45 = 0.70710677f

/** L'altezza della riga del nome (icona e testo) prima di inclinarla. */
private val LABEL_HEIGHT = 20.dp

/** Lo spazio fra il nome e il fondo della riga. */
private val BOTTOM_PAD = 6.dp

/** Più alta di così la riga non va: un nome lunghissimo finisce coi tre puntini. */
private val MAX_HEADER_HEIGHT = 220.dp

/** Quanto è alta la riga perché ci stia, inclinato, il nome più lungo ([labels]: il nome e se ha l'icona davanti). */
@Composable
fun diagonalHeaderHeight(labels: List<Pair<String, Boolean>>, min: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    return remember(labels, style, density, min) {
        val longest = labels.maxOfOrNull { (text, icon) ->
            with(density) { measurer.measure(AnnotatedString(text), style, maxLines = 1, softWrap = false).size.width.toDp() } +
                if (icon) 24.dp else 0.dp
        } ?: 0.dp
        ((longest + LABEL_HEIGHT) * SIN45 + BOTTOM_PAD * 2).coerceIn(min, MAX_HEADER_HEIGHT)
    }
}

/**
 * Il titolo della colonna [key], larga [width], inclinato: parte dal fondo della riga, a metà della striscia fra la
 * linea a sinistra e quella a destra, e sale verso destra oltre la colonna. Toccato (vedi [diagonalHeaderTaps]) apre
 * il suo menu ([open]), e la sua striscia si illumina come le celle dei titoli dritti (dal 14/12/2026, chiesto
 * dall'utente: «lo stesso colore di focus come quando si trovano orizzontali»).
 */
@Composable
fun DiagonalHeaderCell(key: String, width: Dp, height: Dp, open: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val maxLength = ((height - BOTTOM_PAD * 2) / SIN45 - LABEL_HEIGHT).coerceAtLeast(24.dp)
    val shows = remember { MutableInteractionSource() }
    val density = LocalDensity.current
    LocalHeaderMenuRequest.current?.let { request ->
        LaunchedEffect(request.value) {
            if (request.value == key) {
                request.value = null
                // Premuto e lasciato a metà della striscia, come fa il clic destro sui titoli dritti.
                val press = PressInteraction.Press(with(density) { Offset((width + height).toPx() / 2, height.toPx() / 2) })
                shows.emit(press)
                shows.emit(PressInteraction.Release(press))
                open()
            }
        }
    }
    Box(Modifier.width(width).height(height)) {
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .width(width + height)
                .fillMaxHeight()
                .clip(SlantedStripe)
                .indication(shows, LocalIndication.current)
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                // A metà della striscia: le linee partono dagli angoli in basso della colonna.
                .offset(x = width / 2 + LABEL_HEIGHT * SIN45 + BOTTOM_PAD, y = -BOTTOM_PAD)
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .widthIn(max = maxLength)
                .height(LABEL_HEIGHT)
                .graphicsLayer {
                    rotationZ = -45f
                    transformOrigin = TransformOrigin(0f, 1f)
                },
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/** La striscia di una colonna fra le sue due linee inclinate: in fondo larga quanto lei, sale a 45° verso destra. */
private val SlantedStripe = GenericShape { size, _ ->
    moveTo(0f, size.height)
    lineTo(size.width - size.height, size.height)
    lineTo(size.width, 0f)
    lineTo(size.height, 0f)
    close()
}

/** La linea fra due titoli inclinati: dal fondo della riga sale verso destra, a 45°. */
@Composable
fun DiagonalSeparator(width: Dp, height: Dp, color: Color) {
    Box(
        Modifier.width(width).height(height).drawBehind {
            drawLine(color, Offset(size.width / 2, size.height), Offset(size.width / 2 + size.height, 0f), strokeWidth = 1.dp.toPx())
        }
    )
}
