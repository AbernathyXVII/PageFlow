package com.gabriele.notionlocal.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.io.File

/** Da dove viene un video o un audio da ascoltare: un file dell'app o un indirizzo. */
sealed class MediaSource {
    data class LocalFile(val file: File) : MediaSource()
    data class Link(val url: String) : MediaSource()
}

/*
 * **I lettori dei blocchi video e audio** (dal 04/11/2026, per i blocchi nel
 * codice comune): sul telefono quelli dell'app (`MediaPlayers.kt`: il
 * lettore di Android, e YouTube e Vimeo nel loro lettore dentro la pagina);
 * sul PC, per ora, un riquadro che apre il video o l'audio col programma del
 * computer.
 */

/** Un video da guardare qui; tenendolo premuto, [onLongPress]. */
@Composable
expect fun InlineVideoPlayer(source: MediaSource, modifier: Modifier = Modifier, onLongPress: (() -> Unit)? = null)

/** Un audio da ascoltare qui, col suo titolo. */
@Composable
expect fun InlineAudioPlayer(source: MediaSource, title: String, modifier: Modifier = Modifier)

/** Il lettore di YouTube o di Vimeo, dentro la pagina. */
@Composable
expect fun EmbeddedVideoPlayer(embedUrl: String, modifier: Modifier = Modifier)

/** L'id di un video di YouTube, da tutti i modi in cui si scrive il suo indirizzo; null se non lo è. */
expect fun youTubeId(url: String): String?

/** Il numero di un video di Vimeo ("vimeo.com/123456"); null se non lo è. */
expect fun vimeoId(url: String): String?

/** Il lettore di YouTube o di Vimeo per il video di [url]; null se non è un loro video. */
fun playerAddress(url: String): String? {
    youTubeId(url)?.let { return "https://www.youtube-nocookie.com/embed/$it?playsinline=1&rel=0" }
    vimeoId(url)?.let { return "https://player.vimeo.com/video/$it" }
    return null
}

/**
 * **Un sito dentro la pagina** (il blocco Embed, dal 08/12/2026): sul telefono lì dentro (una mappa di Google
 * Maps nella sua versione da incorporare, `mapEmbedAddress`); sul PC una riga che lo apre nel browser.
 */
@Composable
expect fun EmbeddedWebPage(url: String, modifier: Modifier = Modifier)

private val GOOGLE_MAPS = Regex("""^https?://(?:www\.|maps\.)?google\.[a-z.]+/maps(?:[/?#]|$)""", RegexOption.IGNORE_CASE)
private val MAP_CENTER = Regex("""/@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)(?:,(\d+(?:\.\d+)?)z)?""")

/**
 * **La mappa da incorporare per un link di Google Maps** (dal 08/12/2026): il posto o la ricerca
 * ("/maps/place/Colosseo/@41.89,12.49,17z", "/maps/search/…", "?q=…") e il punto della mappa, nella forma
 * che Google lascia mettere dentro una pagina (solo in un iframe). Null se [url] non è una mappa di Google;
 * i link corti (maps.app.goo.gl) si riconoscono solo dopo, quando il sito li ha aperti.
 */
fun mapEmbedAddress(url: String): String? {
    val link = url.trim()
    if (!GOOGLE_MAPS.containsMatchIn(link)) return null
    val path = link.substringBefore('?').substringBefore('#')
    val params = link.substringAfter('?', "").substringBefore('#').split('&')
        .filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
    val segments = path.split('/')
    val named = segments.indexOfFirst { it == "place" || it == "search" }
        .takeIf { it >= 0 }?.let { segments.getOrNull(it + 1) }?.takeIf { it.isNotEmpty() && !it.startsWith("@") }
    val center = MAP_CENTER.find(path)
    val query = named ?: params["q"] ?: params["query"]
    val zoom = center?.groupValues?.get(3)?.takeIf { it.isNotEmpty() }?.toDouble()?.toInt() ?: params["z"]?.toIntOrNull()
    val parts = buildList {
        when {
            query != null -> add("q=$query")
            center != null -> add("q=${center.groupValues[1]},${center.groupValues[2]}")
            else -> return null
        }
        if (query != null && center != null) add("ll=${center.groupValues[1]},${center.groupValues[2]}")
        zoom?.let { add("z=$it") }
        add("output=embed")
    }
    return "https://maps.google.com/maps?" + parts.joinToString("&")
}
