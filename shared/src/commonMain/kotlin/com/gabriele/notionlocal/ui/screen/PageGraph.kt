package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.ui.i18n.EditorStrings
import com.gabriele.notionlocal.ui.i18n.MentionStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * **La vista a grafo** (dal 08/12/2026, chiesta dall'utente): le pagine del Workspace che si richiamano, come punti,
 * e i richiami ("@" e "Link to page", gli stessi dei backlink) come linee. La pagina da cui si apre è colorata, con
 * le sue vicine. Si sposta col dito o col mouse, si ingrandisce con due dita o con la rotella; toccata una pagina,
 * la si apre.
 */
@Composable
fun PageGraphDialog(
    pages: PageRepository,
    highlightId: String?,
    onOpen: (PageEntity) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PageGraphView(pages, highlightId, onOpen, onDismiss)
    }
}

/** Quello che c'è nella finestra del grafo; a sé per i test del PC, dove dentro un Dialog non si ridisegna niente. */
@Composable
fun PageGraphView(
    pages: PageRepository,
    highlightId: String?,
    onOpen: (PageEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val graph by produceState<PageRepository.LinkGraph?>(null) { value = withContext(Dispatchers.IO) { pages.linkGraph() } }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp)) {
                Text(MentionStrings.graphView, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                graph?.takeIf { it.pages.isNotEmpty() }?.let {
                    Text(
                        MentionStrings.graphCount(it.pages.size, it.links.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = EditorStrings.close) }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val shown = graph
                when {
                    shown == null -> CircularProgressIndicator()
                    shown.pages.isEmpty() -> Text(
                        MentionStrings.graphEmpty,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(32.dp)
                    )
                    else -> GraphCanvas(shown, highlightId, onOpen)
                }
            }
        }
    }
}

@Composable
private fun GraphCanvas(graph: PageRepository.LinkGraph, highlightId: String?, onOpen: (PageEntity) -> Unit) {
    val count = graph.pages.size
    val links = remember(graph) {
        val index = graph.pages.withIndex().associate { (i, page) -> page.id to i }
        graph.links.map { index.getValue(it.first) to index.getValue(it.second) }
    }
    val positions by produceState<FloatArray?>(null, graph) { value = withContext(Dispatchers.Default) { graphLayout(count, links) } }
    val degree = remember(links) { IntArray(count).also { d -> links.forEach { (a, b) -> d[a]++; d[b]++ } } }
    val marked = remember(graph, highlightId) { graph.pages.indexOfFirst { it.id == highlightId } }
    val near = remember(links, marked) {
        links.flatMapTo(HashSet()) { (a, b) -> if (a == marked) listOf(b) else if (b == marked) listOf(a) else emptyList() }
    }
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurface)
    val labelWidth = with(androidx.compose.ui.platform.LocalDensity.current) { LABEL_WIDTH.roundToPx() }
    val labels = remember(graph, labelStyle) {
        graph.pages.map { page ->
            measurer.measure(
                page.title.ifBlank { Strings.untitled },
                labelStyle,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                constraints = Constraints(maxWidth = labelWidth)
            )
        }
    }

    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // Il grafo intero nello schermo, la prima volta.
    LaunchedEffect(positions, size) {
        val xy = positions ?: return@LaunchedEffect
        if (size.width == 0 || size.height == 0) return@LaunchedEffect
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (i in 0 until count) {
            minX = min(minX, xy[2 * i]); maxX = max(maxX, xy[2 * i])
            minY = min(minY, xy[2 * i + 1]); maxY = max(maxY, xy[2 * i + 1])
        }
        val margin = FIT_MARGIN
        zoom = min(size.width / (maxX - minX + 2 * margin), size.height / (maxY - minY + 2 * margin)).coerceIn(MIN_ZOOM, 1.5f)
        pan = Offset(size.width / 2f - (minX + maxX) / 2f * zoom, size.height / 2f - (minY + maxY) / 2f * zoom)
    }

    fun zoomAround(point: Offset, factor: Float) {
        val next = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        pan = point - (point - pan) * (next / zoom)
        zoom = next
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, move, factor, _ ->
                    zoomAround(centroid, factor)
                    pan += move
                }
            }
            // La rotella del mouse (sul PC) ingrandisce e rimpicciolisce intorno al puntatore.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.firstOrNull() ?: continue
                        zoomAround(change.position, if (change.scrollDelta.y < 0) WHEEL_STEP else 1 / WHEEL_STEP)
                        change.consume()
                    }
                }
            }
            .pointerInput(positions) {
                val xy = positions ?: return@pointerInput
                detectTapGestures { tap ->
                    var best = -1
                    var bestDistance = (TAP_SLOP.toPx() + NODE_RADIUS.toPx()).let { it * it }
                    for (i in 0 until count) {
                        val dx = xy[2 * i] * zoom + pan.x - tap.x
                        val dy = xy[2 * i + 1] * zoom + pan.y - tap.y
                        val distance = dx * dx + dy * dy
                        if (distance < bestDistance) {
                            best = i
                            bestDistance = distance
                        }
                    }
                    if (best >= 0) onOpen(graph.pages[best])
                }
            }
    ) {
        val xy = positions ?: return@Canvas
        fun at(i: Int) = Offset(xy[2 * i] * zoom + pan.x, xy[2 * i + 1] * zoom + pan.y)
        val stroke = 1.dp.toPx()
        for ((a, b) in links) {
            val lit = a == marked || b == marked
            drawLine(if (lit) colors.primary else colors.onSurface.copy(alpha = 0.22f), at(a), at(b), strokeWidth = if (lit) stroke * 1.5f else stroke)
        }
        val showAll = zoom >= LABELS_ZOOM
        for (i in 0 until count) {
            val center = at(i)
            val radius = (NODE_RADIUS.toPx() + sqrt(degree[i].toFloat()) * 2.dp.toPx()) * zoom.coerceIn(0.5f, 1.5f)
            val color = when (i) {
                marked -> colors.primary
                in near -> colors.primary.copy(alpha = 0.7f)
                else -> colors.onSurfaceVariant
            }
            drawCircle(color, radius, center)
            if (showAll || i == marked || i in near || degree[i] >= HUB_DEGREE) {
                val label = labels[i]
                drawText(label, topLeft = Offset(center.x - label.size.width / 2f, center.y + radius + 2.dp.toPx()))
            }
        }
    }
}

/**
 * **Dove stanno i punti del grafo**: [count] punti, legati da [links] (indici), con le forze di Fruchterman e
 * Reingold — i punti si respingono, i collegamenti li tirano, un filo li tiene verso il centro perché i gruppi
 * staccati non si allontanino. Ritorna x e y di ogni punto, di seguito, in unità dove [SPACING] è la distanza
 * giusta fra due pagine collegate. Sempre uguale a parità di grafo (niente caso).
 */
fun graphLayout(count: Int, links: List<Pair<Int, Int>>): FloatArray {
    val xy = FloatArray(2 * count)
    // Una spirale (l'angolo aureo): punti già sparsi e mai uno sopra l'altro.
    for (i in 0 until count) {
        val r = SPACING * sqrt(i + 0.5f)
        val angle = i * 2.3999632f
        xy[2 * i] = r * kotlin.math.cos(angle)
        xy[2 * i + 1] = r * kotlin.math.sin(angle)
    }
    if (count < 2) return xy
    // Meno giri coi grafi grandi: il conto cresce col quadrato delle pagine.
    val rounds = (ROUNDS * (200f / count).let { it * it }).toInt().coerceIn(40, ROUNDS)
    val k2 = SPACING * SPACING
    val move = FloatArray(2 * count)
    var heat = SPACING * sqrt(count.toFloat())
    val cooling = heat / rounds
    repeat(rounds) {
        move.fill(0f)
        for (i in 0 until count) {
            for (j in i + 1 until count) {
                val dx = xy[2 * i] - xy[2 * j]
                val dy = xy[2 * i + 1] - xy[2 * j + 1]
                val d2 = max(dx * dx + dy * dy, 0.01f)
                val push = k2 / d2
                move[2 * i] += dx * push; move[2 * i + 1] += dy * push
                move[2 * j] -= dx * push; move[2 * j + 1] -= dy * push
            }
        }
        for ((a, b) in links) {
            val dx = xy[2 * a] - xy[2 * b]
            val dy = xy[2 * a + 1] - xy[2 * b + 1]
            val pull = sqrt(dx * dx + dy * dy) / SPACING
            move[2 * a] -= dx * pull; move[2 * a + 1] -= dy * pull
            move[2 * b] += dx * pull; move[2 * b + 1] += dy * pull
        }
        for (i in 0 until count) {
            move[2 * i] -= xy[2 * i] * GRAVITY
            move[2 * i + 1] -= xy[2 * i + 1] * GRAVITY
            val length = sqrt(move[2 * i] * move[2 * i] + move[2 * i + 1] * move[2 * i + 1])
            if (length > 0f) {
                val step = min(length, heat) / length
                xy[2 * i] += move[2 * i] * step
                xy[2 * i + 1] += move[2 * i + 1] * step
            }
        }
        heat = max(heat - cooling, SPACING * 0.02f)
    }
    return xy
}

/** La distanza giusta fra due pagine collegate, in unità del grafo (a zoom 1, punti dello schermo). */
private const val SPACING = 90f
private const val ROUNDS = 300
private const val GRAVITY = 1f
private const val MIN_ZOOM = 0.05f
private const val MAX_ZOOM = 6f
private const val WHEEL_STEP = 1.15f
private const val FIT_MARGIN = 80f
/** Da quanto ingrandito si leggono i nomi di tutte le pagine (prima solo le più collegate e quelle colorate). */
private const val LABELS_ZOOM = 0.7f
private const val HUB_DEGREE = 4
private val NODE_RADIUS = 5.dp
private val TAP_SLOP = 10.dp
private val LABEL_WIDTH = 140.dp
