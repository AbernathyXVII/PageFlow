package com.gabriele.notionlocal.data.importer

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.MULTI_VALUE_SEPARATOR
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.RichTextSpan
import com.gabriele.notionlocal.data.entity.SelectOption
import com.gabriele.notionlocal.data.entity.TAG_COLORS
import com.gabriele.notionlocal.data.entity.encodeDateRange
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.ui.screen.ClipLine
import com.gabriele.notionlocal.ui.screen.noteSizes
import com.gabriele.notionlocal.ui.screen.parseClipHtml
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.dom.Element
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory

/**
 * **Un taccuino di Evernote** (il file `.enex`, dal 01/12/2026): diventa un database con le colonne Created e
 * Tags, e ogni nota una sua riga, col testo nella pagina della riga. Il testo delle note è HTML (ENML): lo legge
 * lo stesso lettore dell'incolla (`parseClipHtml`), con le immagini al loro posto e gli altri allegati in fondo.
 */
class EvernoteImport(private val db: AppDatabase, images: PageImageStore) {
    private val writer = ImportWriter(db, images)
    private val pageRepository = PageRepository(db)
    private val rowRepository = DatabaseRepository(db)
    private val json = Json { encodeDefaults = false }

    private class Resource(val mime: String?, val name: String?, val bytes: ByteArray)

    /** [notebook]: il nome del database, di solito quello del file. */
    suspend fun import(open: () -> InputStream, notebook: String, rootTitle: String): ImportResult {
        // Il DOCTYPE punta al sito di Evernote: tolto, niente si scarica (e nessuna entità esterna si legge).
        val text = open().use { it.readBytes().toString(Charsets.UTF_8) }.replace(Regex("<!DOCTYPE[^>]*>", RegexOption.IGNORE_CASE), "")
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
        }
        val document = factory.newDocumentBuilder().parse(text.byteInputStream(Charsets.UTF_8))
        val notes = document.getElementsByTagName("note")

        val rootId = writer.rootPage(rootTitle, "📥")
        val database = PageEntity(title = notebook, icon = "🐘", isDatabase = true, databaseLayout = DatabaseLayout.TABLE)
        db.pageDao().insert(database)
        writer.write(rootId, listOf(ImportItem.Link(database.id, database = true)))
        val created = DatabaseColumnEntity(pageId = database.id, name = "Created", type = ColumnType.DATE, orderIndex = 0)
        val tags = DatabaseColumnEntity(pageId = database.id, name = "Tags", type = ColumnType.MULTI_SELECT, orderIndex = 1)
        rowRepository.addColumn(created)
        rowRepository.addColumn(tags)

        val allTags = LinkedHashSet<String>()
        var count = 0
        for (n in 0 until notes.length) {
            val note = notes.item(n) as? Element ?: continue
            val row = DatabaseRowEntity(pageId = database.id, title = childText(note, "title").orEmpty(), orderIndex = n)
            rowRepository.addRow(row)
            count++
            childText(note, "created")?.let { enexInstant(it) }?.let { rowRepository.setCellValue(row.id, created.id, encodeDateRange(it, hasTime = true)) }
            val noteTags = children(note, "tag").mapNotNull { it.textContent?.trim()?.takeIf { t -> t.isNotEmpty() } }
            if (noteTags.isNotEmpty()) {
                allTags += noteTags
                rowRepository.setCellValue(row.id, tags.id, noteTags.joinToString(MULTI_VALUE_SEPARATOR))
            }
            val items = noteItems(note)
            if (items.isNotEmpty()) pageRepository.ensureRowPage(row.id)?.let { writer.write(it, items) }
        }
        if (allTags.isNotEmpty()) {
            val options = allTags.mapIndexed { i, label -> SelectOption(label, TAG_COLORS[(i + 1) % TAG_COLORS.size].hex) }
            rowRepository.updateColumn(tags.copy(optionsJson = json.encodeToString(options)))
        }
        return ImportResult(rootId, pages = 1, rows = count)
    }

    /** I blocchi di una nota: il testo con le immagini al loro posto, poi gli altri allegati. */
    private fun noteItems(note: Element): List<ImportItem> {
        val resources = children(note, "resource").mapNotNull { resource ->
            val data = children(resource, "data").firstOrNull()?.textContent ?: return@mapNotNull null
            val bytes = runCatching { Base64.getMimeDecoder().decode(data.trim()) }.getOrNull() ?: return@mapNotNull null
            val name = children(resource, "resource-attributes").firstOrNull()?.let { childText(it, "file-name") }
            md5(bytes) to Resource(childText(resource, "mime"), name, bytes)
        }.toMap()
        val used = HashSet<String>()
        // Solo quello che sta dentro <en-note>: l'intestazione XML non è testo.
        var content = childText(note, "content").orEmpty().let { enml ->
            val open = Regex("<en-note[^>]*>", RegexOption.IGNORE_CASE).find(enml)
            if (open == null) enml else enml.substring(open.range.last + 1).substringBeforeLast("</en-note>")
        }
        // Le caselle di Evernote, segnate per riconoscerle riga per riga.
        content = content.replace(Regex("<en-todo[^>]*checked=\"true\"[^>]*/?>(</en-todo>)?", RegexOption.IGNORE_CASE), CHECKED)
            .replace(Regex("<en-todo[^>]*/?>(</en-todo>)?", RegexOption.IGNORE_CASE), UNCHECKED)
        // Un'immagine al suo posto, scritta dentro l'HTML; gli altri allegati in fondo.
        content = Regex("<en-media([^>]*)/?>(</en-media>)?", RegexOption.IGNORE_CASE).replace(content) { m ->
            val hash = Regex("hash=\"([0-9a-fA-F]+)\"").find(m.groupValues[1])?.groupValues?.get(1)?.lowercase()
            val resource = hash?.let { resources[it] }
            if (resource != null && resource.mime?.startsWith("image/") == true) {
                used += hash
                "<div><img src=\"data:${resource.mime};base64,${Base64.getEncoder().encodeToString(resource.bytes)}\"></div>"
            } else {
                ""
            }
        }
        val lines = runCatching { parseClipHtml(content) }.getOrDefault(emptyList())
        val items = linesToItems(lines).toMutableList()
        resources.filterKeys { it !in used }.values.forEach { resource ->
            items += ImportItem.Attachment(resource.name ?: "file", resource.mime, resource.bytes)
        }
        return items
    }

    private fun md5(bytes: ByteArray): String = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun children(element: Element, tag: String): List<Element> {
        val nodes = element.childNodes
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.filter { it.tagName == tag }
    }

    private fun childText(element: Element, tag: String): String? = children(element, tag).firstOrNull()?.textContent

    /** "20240105T101010Z", in UTC. */
    private fun enexInstant(text: String): Long? = runCatching {
        LocalDateTime.parse(text.trim(), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")).toInstant(ZoneOffset.UTC).toEpochMilli()
    }.getOrNull()

    companion object {
        private const val CHECKED = "☑⁠"
        private const val UNCHECKED = "☐⁠"

        /** Le righe lette dall'HTML (vedi `ClipHtml.kt`) come blocchi da importare. */
        fun linesToItems(lines: List<ClipLine>): List<ImportItem> {
            val sizeOf = noteSizes(lines)
            return lines.mapNotNull { line ->
                when {
                    line.image != null -> ImportItem.Image(line.image)
                    line.table != null -> ImportItem.Table(line.table)
                    else -> {
                        val spans = line.runs.map { run ->
                            RichTextSpan(
                                text = run.text, bold = run.bold, italic = run.italic, underline = run.underline,
                                strikethrough = run.strikethrough, color = run.color, background = run.background,
                                size = sizeOf(run.sizePt), link = run.link?.trim()
                            )
                        }
                        val text = line.text
                        val box = when {
                            text.startsWith(CHECKED) -> true
                            text.startsWith(UNCHECKED) -> false
                            else -> null
                        }
                        if (box != null) {
                            ImportItem.Text(BlockType.CHECKBOX, dropPrefix(spans, CHECKED.length), line.indent, checked = box)
                        } else {
                            ImportItem.Text(line.type, spans, line.indent)
                        }
                    }
                }
            }
        }

        /** I pezzi di testo senza i primi [count] caratteri (il segno della casella) e lo spazio che lo segue. */
        private fun dropPrefix(spans: List<RichTextSpan>, count: Int): List<RichTextSpan> {
            var left = count
            val out = ArrayList<RichTextSpan>()
            for (span in spans) {
                if (left >= span.text.length) {
                    left -= span.text.length
                    continue
                }
                out += span.copy(text = span.text.substring(left))
                left = 0
            }
            if (out.isNotEmpty()) out[0] = out[0].copy(text = out[0].text.trimStart())
            return out
        }
    }
}
