package com.gabriele.notionlocal.ui.theme

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import com.gabriele.notionlocal.platform.isPc

/**
 * **Sul PC le misure di Notion, sul telefono quelle per il dito** (dal
 * 11/11/2026, seconda fase dell'aspetto da Notion, chiesto dall'utente):
 * righe, icone e margini misurati nelle foto di Notion dell'utente. Per
 * esempio le voci della barra laterale stanno a 28 l'una dall'altra in
 * Notion e a 36 qui, le righe delle tabelle a 32 e a 44.
 */
@Composable
@ReadOnlyComposable
fun pcOr(pc: Dp, phone: Dp): Dp = if (LocalPcLook.current) pc else phone

/**
 * **Le misure del PC**: vero sul PC, e sul telefono dentro la vista "come sul PC" di una pagina disegnata sul PC
 * (dal 16/12/2026, vedi `PcView.kt`). Quello che cambia la disposizione della pagina chiede questo, non `isPc`.
 */
val LocalPcLook = staticCompositionLocalOf { isPc }

/** Vero con le misure del PC: vedi [LocalPcLook]. */
val pcLook: Boolean
    @Composable @ReadOnlyComposable get() = LocalPcLook.current

/**
 * **Il contenuto con le misure del PC** se [on] (sul telefono, vedi `PcView.kt`): il testo rimpicciolito come fa il
 * tema del PC (`PC_TEXT_SCALE`), i caratteri del PC (`PcTypography`), i pulsanti non allargati per il dito. Sul PC
 * le ha già il tema. Sempre gli stessi nodi, così passando dall'una all'altra la pagina non si rifà da capo.
 */
@Composable
fun PcLook(on: Boolean, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val phone = on && !isPc
    CompositionLocalProvider(
        LocalPcLook provides (on || isPc),
        LocalDensity provides if (phone) Density(density.density, density.fontScale * PC_TEXT_SCALE) else density,
        LocalMinimumInteractiveComponentSize provides if (phone) Dp.Unspecified else LocalMinimumInteractiveComponentSize.current
    ) {
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme,
            typography = if (phone) PcTypography else MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = content
        )
    }
}

/**
 * Sul PC, dentro un gruppo di voci di un menu, le linee fra una voce e
 * l'altra non si vedono, come nei menu di Notion: il colore delle linee
 * (`outlineVariant`, quello di `HorizontalDivider`) diventa trasparente.
 * Sul telefono restano.
 */
@Composable
fun NoRowLinesOnPc(content: @Composable () -> Unit) {
    if (!isPc) return content()
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(outlineVariant = Color.Transparent),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content
    )
}
