package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButtonColors
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.platform.isPc

/**
 * **Interruttori e pallini di scelta senza l'alone sul PC** (dal 18/11/2026, chiesto dall'utente):
 * cliccando sul pallino di un interruttore, come "Full width", gli compariva intorno un cerchio
 * più grande, chiaro e trasparente (l'onda di Material). Sul PC niente onda; sul telefono resta,
 * sotto il dito dice che il tocco è arrivato. Hanno i nomi di quelli di Material: nel pacchetto
 * `ui.screen` prendono il loro posto (chi importa quelli di Material li salta).
 *
 * **Alti quanto una riga di testo** (dal 07/12/2026, chiesto dall'utente: "lo spazio tra una voce e
 * l'altra sia uguale"): nei menu una voce con l'interruttore era più alta delle altre. Disegnati più
 * piccoli e senza la misura minima da toccare; sul telefono il tocco vicino arriva lo stesso (Compose
 * allarga da sé la zona di un bersaglio piccolo).
 */
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors()
) = NoHaloOnPc {
    LineHigh(SWITCH_WIDTH, SWITCH_HEIGHT, modifier) { inner ->
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = inner, enabled = enabled, colors = colors)
    }
}

/** Vedi [Switch]. */
@Composable
fun RadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: RadioButtonColors = RadioButtonDefaults.colors()
) = NoHaloOnPc {
    LineHigh(RADIO_SIZE, RADIO_SIZE, modifier) { inner ->
        androidx.compose.material3.RadioButton(selected = selected, onClick = onClick, modifier = inner, enabled = enabled, colors = colors)
    }
}

// Le misure di Material: binario dell'interruttore, pallino di scelta col suo margine.
private val SWITCH_WIDTH = 52.dp
private val SWITCH_HEIGHT = 32.dp
private val RADIO_SIZE = 24.dp

/** [content] (largo [width], alto [height]) rimpicciolito fin quanto una riga del testo delle voci, mai ingrandito. */
@Composable
private fun LineHigh(width: Dp, height: Dp, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    val line = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() }
    val scale = (line / height).coerceAtMost(1f)
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Box(modifier.size(width * scale, height * scale), contentAlignment = Alignment.Center) {
            content(Modifier.requiredSize(width, height).scale(scale))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoHaloOnPc(content: @Composable () -> Unit) {
    if (isPc) CompositionLocalProvider(LocalRippleConfiguration provides null, content = content) else content()
}
