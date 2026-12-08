package com.gabriele.notionlocal.ui

import com.gabriele.notionlocal.ui.screen.graphLayout
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * **La vista a grafo** (08/12/2026): i punti non finiscono uno sopra l'altro, le pagine collegate stanno più vicine
 * di quelle non collegate, i gruppi staccati non volano lontano.
 */
class PageGraphLayoutTest {

    @Test
    fun linkedPagesStayCloseAndNoneOverlap() {
        val count = 40
        // Una pagina con dieci richiami, una catena, due coppie staccate, e pagine sole fra loro.
        val links = (1..10).map { 0 to it } + (11..20).map { it to it + 1 } + listOf(22 to 23, 24 to 25)
        val xy = graphLayout(count, links)
        fun distance(a: Int, b: Int) = hypot(xy[2 * a] - xy[2 * b], xy[2 * a + 1] - xy[2 * b + 1])
        assertTrue(xy.all { it.isFinite() })
        val pairs = (0 until count).flatMap { a -> (a + 1 until count).map { a to it } }
        assertTrue("due punti uno sopra l'altro", pairs.minOf { (a, b) -> distance(a, b) } > 30f)
        val linked = links.map { (a, b) -> distance(a, b) }.average()
        val unlinked = pairs.filter { it !in links }.map { (a, b) -> distance(a, b) }.average()
        assertTrue("collegate $linked, non collegate $unlinked", linked * 2 < unlinked)
        val radius = (0 until count).maxOf { hypot(xy[2 * it], xy[2 * it + 1]) }
        assertTrue("troppo larga: $radius", radius < 90f * 15)
        // Sempre uguale.
        assertTrue(xy.contentEquals(graphLayout(count, links)))
    }
}
