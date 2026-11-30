package com.gabriele.notionlocal.data

import androidx.room.useReaderConnection
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.PageEntity

/** Quanto pesa una pagina sul dispositivo (vedi [measurePages]). */
data class PageSize(val page: PageEntity, val dataBytes: Long, val fileBytes: Long) {
    val bytes: Long get() = dataBytes + fileBytes
}

/**
 * **Quanto pesa ogni pagina sul dispositivo** (dal 30/11/2026, chiesto dall'utente in Settings), dalla più
 * pesante. I dati sono i byte di quello che la pagina tiene nel database: il testo e le impostazioni dei suoi
 * blocchi, le celle delle sue tabelle, righe e celle se è un database, la sua cronologia ("Page history" e
 * "Updates") e i suoi disegni; i file sono quelli che usa, sul disco: immagini, allegati e registrazioni dei
 * blocchi, icona e copertina, immagini delle celle "Image". Il database ha in più un po' di spazio suo (indici,
 * pagine vuote), che non è di nessuna pagina.
 */
suspend fun measurePages(db: AppDatabase, store: PageImageStore): List<PageSize> {
    val data = HashMap<String, Long>()
    fun add(pageId: String, bytes: Long) {
        data[pageId] = (data[pageId] ?: 0L) + bytes
    }
    val files = HashMap<String, MutableSet<String>>()
    fun file(pageId: String, name: String?) {
        if (!name.isNullOrBlank()) files.getOrPut(pageId) { HashSet() } += name
    }
    // Byte veri (UTF-8), non lettere: `length` di un BLOB.
    fun bytes(column: String) = "COALESCE(length(CAST($column AS BLOB)), 0)"
    db.useReaderConnection { connection ->
        suspend fun sums(sql: String) = connection.usePrepared(sql) { st ->
            while (st.step()) add(st.getText(0), st.getLong(1))
        }
        sums("SELECT pageId, SUM(${bytes("textJson")} + ${bytes("attrsJson")}) FROM blocks GROUP BY pageId")
        sums("SELECT b.pageId, SUM(${bytes("c.text")}) FROM table_cells c JOIN blocks b ON b.id = c.blockId GROUP BY b.pageId")
        sums("SELECT pageId, SUM(${bytes("title")}) FROM database_rows GROUP BY pageId")
        sums("SELECT r.pageId, SUM(${bytes("c.value")}) FROM database_cells c JOIN database_rows r ON r.id = c.rowId GROUP BY r.pageId")
        sums("SELECT pageId, SUM(${bytes("name")} + ${bytes("optionsJson")}) FROM database_columns GROUP BY pageId")
        sums("SELECT pageId, SUM(${bytes("content")}) FROM page_versions GROUP BY pageId")
        sums("SELECT pageId, SUM(${bytes("before")} + ${bytes("after")}) FROM page_edits GROUP BY pageId")
        sums("SELECT pageId, SUM(${bytes("points")}) FROM ink_strokes GROUP BY pageId")
        connection.usePrepared("SELECT pageId, attrsJson FROM blocks WHERE attrsJson IS NOT NULL AND length(attrsJson) > 2") { st ->
            while (st.step()) {
                val pageId = st.getText(0)
                BlockAttrs.parse(st.getText(1)).files.forEach { file(pageId, it) }
            }
        }
        connection.usePrepared(
            "SELECT r.pageId, c.value FROM database_cells c JOIN database_rows r ON r.id = c.rowId " +
                "JOIN database_columns col ON col.id = c.columnId WHERE col.type = 'IMAGE' AND c.value != ''"
        ) { st ->
            while (st.step()) file(st.getText(0), st.getText(1))
        }
    }
    val pages = db.pageDao().getAllPagesOnce()
    for (page in pages) {
        // Il resto della riga della pagina: nome, icona, impostazioni, commenti.
        add(page.id, page.title.encodeToByteArray().size.toLong() + listOfNotNull(page.paragraphJson, page.commentsJson, page.chartSettings, page.columnWidths)
            .sumOf { it.encodeToByteArray().size.toLong() })
        file(page.id, page.iconImage)
        file(page.id, page.coverImage)
    }
    // Le viste di un database non sono pagine da elencare: quel poco che hanno va al database.
    for (view in pages) view.viewHostId?.let { host -> add(host, data.remove(view.id) ?: 0L) }
    return pages.filter { it.viewHostId == null }.map { page ->
        val fileBytes = files[page.id].orEmpty().sumOf { name -> store.fileFor(name).takeIf { it.isFile }?.length() ?: 0L }
        PageSize(page, data[page.id] ?: 0L, fileBytes)
    }.sortedByDescending { it.bytes }
}
