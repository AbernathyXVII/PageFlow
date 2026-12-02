package com.gabriele.notionlocal.data.importer

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.RichTextSpan
import com.gabriele.notionlocal.data.entity.TableCellEntity
import com.gabriele.notionlocal.data.settings.AppSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/*
 * **Importare da Notion e da Evernote** (dal 01/12/2026, chiesto dall'utente): i due lettori (`NotionImport`,
 * `EvernoteImport`) trasformano quello che leggono in [ImportItem], e [ImportWriter] li scrive come blocchi.
 */

/** Una cosa letta da un file da importare, pronta per diventare un blocco. */
sealed class ImportItem {
    data class Text(
        val type: BlockType,
        val spans: List<RichTextSpan>,
        val indent: Int = 0,
        val checked: Boolean = false,
        val attrs: BlockAttrs? = null
    ) : ImportItem()

    data class Table(val cells: List<List<String>>) : ImportItem()

    /** Un'immagine: `file:` o `data:image/…` (vedi `PageImageStore.savePastedImage`). */
    data class Image(val source: String) : ImportItem()

    /** Un file allegato (di Evernote): nome, tipo e contenuto. */
    class Attachment(val name: String, val mime: String?, val bytes: ByteArray) : ImportItem()

    /** Un collegamento ancora da risolvere a un'altra pagina del file importato ([target] com'è scritto). */
    data class SubPage(val target: String) : ImportItem()

    /** Il collegamento a una pagina (o a un database, dentro la pagina) già importata. */
    data class Link(val pageId: String, val database: Boolean) : ImportItem()

    object Divider : ImportItem()
}

/** Com'è andata: la pagina che contiene tutto, e quante pagine e righe sono arrivate. */
data class ImportResult(val pageId: String, val pages: Int, val rows: Int)

class ImportWriter(private val db: AppDatabase, private val images: PageImageStore) {
    private val blockDao = db.blockDao()
    private val cellDao = db.tableCellDao()
    private val json = Json { encodeDefaults = false }

    /** Una pagina nuova in fondo al menu principale, che conterrà quello che si importa. */
    suspend fun rootPage(title: String, icon: String): String {
        val page = PageEntity(title = title, icon = icon)
        db.pageDao().insert(page)
        write(AppSettings.homePageId, listOf(ImportItem.Link(page.id, database = false)))
        return page.id
    }

    /** I blocchi in fondo alla pagina [pageId], nell'ordine. Un'immagine o un file che non si legge non c'è. */
    suspend fun write(pageId: String, items: List<ImportItem>) {
        var order = (blockDao.lastOrderIndex(pageId) ?: -1) + 1
        val blocks = ArrayList<BlockEntity>()
        val cells = ArrayList<TableCellEntity>()
        for (item in items) {
            val block = when (item) {
                is ImportItem.Text -> BlockEntity(
                    pageId = pageId,
                    type = item.type,
                    textJson = json.encodeToString(item.spans.filter { it.text.isNotEmpty() }),
                    isChecked = item.checked,
                    indentLevel = item.indent,
                    attrsJson = item.attrs?.let { BlockAttrs.encode(it) } ?: "{}"
                )
                is ImportItem.Table -> {
                    val columns = item.cells.maxOfOrNull { it.size } ?: 0
                    if (columns == 0) continue
                    val table = BlockEntity(pageId = pageId, type = BlockType.TABLE, tableRows = item.cells.size, tableCols = columns)
                    item.cells.forEachIndexed { row, line ->
                        line.forEachIndexed { col, text ->
                            if (text.isNotEmpty()) cells += TableCellEntity(blockId = table.id, rowIndex = row, colIndex = col, text = text)
                        }
                    }
                    table
                }
                is ImportItem.Image -> {
                    val file = images.savePastedImage(item.source) ?: continue
                    BlockEntity(pageId = pageId, type = BlockType.IMAGE, attrsJson = BlockAttrs.encode(BlockAttrs(file = file)))
                }
                is ImportItem.Attachment -> {
                    val extension = images.cleanExtension(item.name.substringAfterLast('.', ""))
                    val file = images.saveFromStream({ item.bytes.inputStream() }, extension, mustBeImage = false, cannotOpen = item.name).getOrNull()
                        ?: continue
                    BlockEntity(
                        pageId = pageId,
                        type = BlockType.FILE,
                        attrsJson = BlockAttrs.encode(BlockAttrs(file = file, name = item.name, mime = item.mime, size = item.bytes.size.toLong()))
                    )
                }
                is ImportItem.Link -> BlockEntity(
                    pageId = pageId,
                    type = if (item.database) BlockType.DATABASE_LINK else BlockType.PAGE_LINK,
                    linkedPageId = item.pageId
                )
                ImportItem.Divider -> BlockEntity(pageId = pageId, type = BlockType.DIVIDER)
                // Chi legge li risolve prima: uno rimasto qui porta a un file che non c'è.
                is ImportItem.SubPage -> continue
            }
            block.orderIndex = order++
            blocks += block
        }
        if (blocks.isNotEmpty()) blockDao.insertAll(blocks)
        cells.forEach { cellDao.insertCell(it) }
    }
}
