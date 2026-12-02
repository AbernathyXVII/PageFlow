package com.gabriele.notionlocal.data.importer

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.MULTI_VALUE_SEPARATOR
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.SelectOption
import com.gabriele.notionlocal.data.entity.StatusGroup
import com.gabriele.notionlocal.data.entity.TAG_COLORS
import com.gabriele.notionlocal.data.entity.encodeDateRange
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.settings.AppSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * **L'export di Notion** ("Markdown & CSV", dal 01/12/2026): lo zip (anche con gli zip delle parti dentro), con
 * una pagina per file `.md` e un database per file `.csv`, e accanto a ognuno la cartella col suo nome che
 * tiene le sottopagine, le immagini e le pagine delle righe. Tutto finisce in una pagina nuova ([rootTitle]) in
 * fondo al menu principale. I nomi dei file finiscono con l'id di Notion, che si toglie.
 */
class NotionImport(private val db: AppDatabase, images: PageImageStore) {
    private val writer = ImportWriter(db, images)
    private val pageRepository = PageRepository(db)
    private val rowRepository = DatabaseRepository(db)
    private val json = Json { encodeDefaults = false }

    /** Ogni file già importato (senza il "_all" dei CSV) → la sua pagina, e se è un database. */
    private val imported = HashMap<String, ImportItem.Link>()
    private var pages = 0
    private var rows = 0

    suspend fun import(open: () -> InputStream, rootTitle: String): ImportResult {
        val dir = Files.createTempDirectory("pageflow-notion").toFile()
        try {
            open().use { unzip(it, dir) }
            unzipNested(dir, depth = 0)
            val rootId = writer.rootPage(rootTitle, "📥")
            importFolder(topFolder(dir), rootId)
            return ImportResult(rootId, pages, rows)
        } finally {
            dir.deleteRecursively()
        }
    }

    // --- Lo zip ---

    private fun unzip(input: InputStream, into: File) {
        val base = into.canonicalPath + File.separator
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val target = File(into, entry.name)
                // Un nome con "../" uscirebbe dalla cartella: si salta.
                if (!target.canonicalPath.startsWith(base)) continue
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }

    /** Gli export grandi sono zip di zip ("Part-1.zip"): si aprono dove sono. */
    private fun unzipNested(dir: File, depth: Int) {
        if (depth > 2) return
        dir.walkTopDown().filter { it.isFile && it.extension.equals("zip", true) }.toList().forEach { zip ->
            zip.inputStream().use { unzip(it, zip.parentFile) }
            zip.delete()
        }
        if (dir.walkTopDown().any { it.isFile && it.extension.equals("zip", true) }) unzipNested(dir, depth + 1)
    }

    /** Dove cominciano le pagine: si scende nelle cartelle che contengono solo un'altra cartella. */
    private fun topFolder(dir: File): File {
        var folder = dir
        while (true) {
            val children = folder.listFiles().orEmpty()
            if (children.size == 1 && children[0].isDirectory) folder = children[0] else return folder
        }
    }

    // --- Pagine e database ---

    /** Le pagine e i database di una cartella non ancora importati, coi loro collegamenti in fondo a [pageId]. */
    private suspend fun importFolder(folder: File, pageId: String) {
        val links = folder.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name.lowercase() }.mapNotNull { importFile(it) }
            .distinctBy { it.pageId }.filter { it.pageId !in linkedFrom }
        writer.write(pageId, links)
        links.forEach { linkedFrom += it.pageId }
    }

    /** Le pagine che hanno già il loro collegamento in una pagina: una sola volta. */
    private val linkedFrom = HashSet<String>()

    /** Le pagine delle righe dei database: sono già il contenuto della loro riga. */
    private val rowFiles = HashSet<String>()

    /** Una pagina (`.md`) o un database (`.csv`), importati una volta sola; null per gli altri file. */
    private suspend fun importFile(file: File): ImportItem.Link? = when (file.extension.lowercase()) {
        "md" -> if (file.canonicalPath in rowFiles) null else importPage(file)
        "csv" -> importDatabase(file)
        else -> null
    }

    private fun keyOf(file: File): String = File(file.parentFile, file.name.replace(Regex("_all\\.csv$", RegexOption.IGNORE_CASE), ".csv")).canonicalPath

    /** Il nome senza l'id di Notion ("Ricette 1a2b…" → "Ricette"). */
    private fun nameOf(file: File): String =
        file.nameWithoutExtension.removeSuffix("_all").replace(Regex("\\s+[0-9a-f]{32}$", RegexOption.IGNORE_CASE), "").trim()

    /** La cartella accanto a un file, col suo stesso nome: le sottopagine e le immagini. */
    private fun folderOf(file: File): File = File(file.parentFile, file.nameWithoutExtension.removeSuffix("_all"))

    private suspend fun importPage(file: File): ImportItem.Link {
        imported[keyOf(file)]?.let { return it }
        val markdown = MarkdownImport.parse(file.readText())
        val page = PageEntity(title = markdown.title ?: nameOf(file))
        db.pageDao().insert(page)
        pages++
        val link = ImportItem.Link(page.id, database = false)
        imported[keyOf(file)] = link
        writeContent(page.id, file, markdown.items)
        return link
    }

    /** I blocchi di una pagina, con le sottopagine e le immagini trovate accanto; poi quelle non nominate nel testo. */
    private suspend fun writeContent(pageId: String, file: File, items: List<ImportItem>) {
        val resolved = items.mapNotNull { item ->
            when (item) {
                is ImportItem.SubPage -> targetOf(file, item.target)?.let { importFile(it) }?.takeIf { it.pageId !in linkedFrom }
                    ?.also { linkedFrom += it.pageId }
                is ImportItem.Image -> targetOf(file, item.source)?.let { ImportItem.Image(it.toURI().toString()) }
                else -> item
            }
        }
        writer.write(pageId, resolved)
        folderOf(file).takeIf { it.isDirectory }?.let { importFolder(it, pageId) }
    }

    /** Il file a cui porta un collegamento del Markdown, se c'è nell'export. */
    private fun targetOf(from: File, target: String): File? {
        val path = runCatching { URLDecoder.decode(target.replace("+", "%2B"), "UTF-8") }.getOrDefault(target).substringBefore('#')
        return File(from.parentFile, path).takeIf { it.isFile }
            ?: File(from.parentFile, path.replace(Regex("\\.csv$", RegexOption.IGNORE_CASE), "_all.csv")).takeIf { it.isFile }
    }

    private suspend fun importDatabase(file: File): ImportItem.Link {
        imported[keyOf(file)]?.let { return it }
        // Con le due versioni, quella "_all" ha anche le righe che una vista filtrata nascondeva.
        val source = File(file.parentFile, file.nameWithoutExtension.removeSuffix("_all") + "_all.csv").takeIf { it.isFile } ?: file
        val table = MarkdownImport.csv(source.readText())
        val header = table.firstOrNull().orEmpty()
        val name = header.firstOrNull()?.takeIf { it.isNotBlank() && it != "Name" }
        val database = PageEntity(title = nameOf(file), icon = "🗃️", isDatabase = true, databaseLayout = DatabaseLayout.TABLE, nameColumnTitle = name)
        db.pageDao().insert(database)
        pages++
        val link = ImportItem.Link(database.id, database = true)
        imported[keyOf(file)] = link

        val records = table.drop(1)
        val columns = header.drop(1).mapIndexed { index, columnName ->
            val values = records.map { cleanValue(it.getOrNull(index + 1).orEmpty()) }
            val (type, options) = inferColumn(columnName, values)
            DatabaseColumnEntity(pageId = database.id, name = columnName, type = type, optionsJson = options, orderIndex = index)
        }
        columns.forEach { rowRepository.addColumn(it) }

        // Le pagine delle righe, per nome: due righe con lo stesso nome prendono un file ciascuna.
        val pagesOfRows = folderOf(file).listFiles().orEmpty().filter { it.isFile && it.extension.equals("md", true) }
            .groupBy { nameOf(it) }.mapValues { it.value.toMutableList() }.toMutableMap()
        val properties = header.drop(1).map { it.trim() }.toSet()
        records.forEachIndexed { index, record ->
            val title = cleanValue(record.firstOrNull().orEmpty())
            val row = DatabaseRowEntity(pageId = database.id, title = title, orderIndex = index)
            rowRepository.addRow(row)
            rows++
            columns.forEachIndexed { c, column ->
                cellValue(column, cleanValue(record.getOrNull(c + 1).orEmpty()))?.let { rowRepository.setCellValue(row.id, column.id, it) }
            }
            val pageFile = pagesOfRows[title]?.removeFirstOrNull() ?: return@forEachIndexed
            rowFiles += pageFile.canonicalPath
            val markdown = MarkdownImport.parse(pageFile.readText(), skipProperties = properties)
            val hasChildren = folderOf(pageFile).isDirectory
            if (markdown.items.isEmpty() && !hasChildren) return@forEachIndexed
            val rowPage = pageRepository.ensureRowPage(row.id) ?: return@forEachIndexed
            writeContent(rowPage, pageFile, markdown.items)
        }
        return link
    }

    // --- I valori del CSV ---

    /** I collegamenti di Notion nelle celle ("Pane (Spesa/Pane 1a2b….md)") diventano il solo nome. */
    private fun cleanValue(value: String): String =
        value.replace(Regex("\\s*\\((?:[^()]*/)?[^()]*\\.(?:md|csv)\\)"), "").trim()

    private val dateFormats = listOf(
        "MMMM d, yyyy h:mm a", "MMMM d, yyyy HH:mm", "MMMM d, yyyy", "MMM d, yyyy h:mm a", "MMM d, yyyy",
        "yyyy/MM/dd HH:mm", "yyyy/MM/dd", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd",
        "d MMMM yyyy HH:mm", "d MMMM yyyy", "dd/MM/yyyy HH:mm", "dd/MM/yyyy"
    ).map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }

    /** Un istante del CSV (inizio del giorno senza l'ora) e se aveva l'ora; null se non è una data. */
    private fun instantOf(text: String): Pair<Long, Boolean>? {
        val clean = text.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "").trim()
        if (clean.isEmpty()) return null
        for (format in dateFormats) {
            runCatching { LocalDateTime.parse(clean, format) }.getOrNull()?.let {
                return it.atZone(AppSettings.zoneId).toInstant().toEpochMilli() to true
            }
            runCatching { LocalDate.parse(clean, format) }.getOrNull()?.let {
                return it.atStartOfDay(AppSettings.zoneId).toInstant().toEpochMilli() to false
            }
        }
        return null
    }

    /** Una data di Notion, anche un intervallo ("… → …"), nel valore di una cella Date. */
    fun dateValue(text: String): String? {
        val parts = text.split("→").map { it.trim() }
        val start = instantOf(parts[0]) ?: return null
        val end = parts.getOrNull(1)?.let { instantOf(it) ?: return null }
        return encodeDateRange(start.first, end?.first, hasTime = start.second || end?.second == true)
    }

    private val NUMBER = Regex("^-?\\d+(\\.\\d+)?$")
    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    /**
     * Il tipo di una colonna dai suoi valori: casella (Yes/No), numero, data, link, email, etichette (pochi
     * valori che si ripetono; "Status" con i tre gruppi) o testo.
     */
    private fun inferColumn(name: String, values: List<String>): Pair<ColumnType, String> {
        val filled = values.filter { it.isNotBlank() }
        if (filled.isEmpty()) return ColumnType.TEXT to "[]"
        if (filled.all { it == "Yes" || it == "No" }) return ColumnType.CHECKBOX to "[]"
        if (filled.all { NUMBER.matches(it) }) return ColumnType.NUMBER to "[]"
        if (filled.all { dateValue(it) != null }) return ColumnType.DATE to "[]"
        if (filled.all { MarkdownImport.isWeb(it) && ' ' !in it }) return ColumnType.URL to "[]"
        if (filled.all { EMAIL.matches(it) }) return ColumnType.EMAIL to "[]"
        val multi = filled.any { ", " in it }
        val pieces = filled.flatMap { if (multi) it.split(", ") else listOf(it) }.map { it.trim() }.filter { it.isNotEmpty() }
        val distinct = pieces.distinct()
        val tags = distinct.size <= maxOf(5, filled.size / 2) && distinct.all { it.length <= 60 } && pieces.sumOf { it.length } <= pieces.size * 25
        if (!tags) return ColumnType.TEXT to "[]"
        val status = !multi && name.trim().equals("Status", ignoreCase = true)
        val options = distinct.mapIndexed { i, label ->
            SelectOption(label, TAG_COLORS[(i + 1) % TAG_COLORS.size].hex, group = if (status) statusGroupOf(label)?.name else null)
        }
        val type = when {
            status -> ColumnType.STATUS
            multi -> ColumnType.MULTI_SELECT
            else -> ColumnType.SELECT
        }
        return type to json.encodeToString(options)
    }

    /** Il gruppo di un'etichetta di una Status di Notion, dal suo nome; null = To-do. */
    private fun statusGroupOf(label: String): StatusGroup? = when (label.trim().lowercase()) {
        "done", "complete", "completed", "finished", "archived", "fatto", "completato", "completata", "finito" -> StatusGroup.COMPLETE
        "in progress", "doing", "started", "in corso", "in lavorazione" -> StatusGroup.IN_PROGRESS
        else -> null
    }

    /** Il valore della cella per il tipo della colonna; null = vuota. */
    private fun cellValue(column: DatabaseColumnEntity, value: String): String? {
        if (value.isBlank()) return null
        return when (column.type) {
            ColumnType.CHECKBOX -> "true".takeIf { value == "Yes" }
            ColumnType.DATE -> dateValue(value)
            ColumnType.MULTI_SELECT -> value.split(", ").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(MULTI_VALUE_SEPARATOR)
            else -> value
        }
    }
}
