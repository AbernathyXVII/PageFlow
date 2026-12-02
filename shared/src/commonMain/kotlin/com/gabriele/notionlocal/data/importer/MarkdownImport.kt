package com.gabriele.notionlocal.data.importer

import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.PageFont
import com.gabriele.notionlocal.data.entity.RichTextSpan

/**
 * **Il Markdown dell'export di Notion** (dal 01/12/2026): una pagina diventa il suo titolo (la prima riga
 * "# …") e i suoi blocchi. Una riga è un blocco: i titoli diventano testo in grassetto più grande (in PageFlow
 * non ci sono blocchi titolo), i rientri di quattro spazi il rientro del blocco, `<aside>` un riquadro.
 */
object MarkdownImport {

    /** La pagina letta: il titolo (se c'è la riga "# …") e i blocchi. */
    data class Page(val title: String?, val items: List<ImportItem>)

    private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
    private val TODO = Regex("^[-*+]\\s+\\[([ xX])]\\s?(.*)$")
    private val BULLET = Regex("^[-*+]\\s+(.*)$")
    private val NUMBERED = Regex("^\\d+[.)]\\s+(.*)$")
    private val IMAGE_LINE = Regex("^!\\[([^]]*)]\\((.+)\\)$")
    private val LINK_LINE = Regex("^\\[([^]]*)]\\((.+)\\)$")
    private val DIVIDER = Regex("^(-{3,}|\\*{3,}|_{3,})$")
    private val TABLE_SEPARATOR = Regex("^\\|?(\\s*:?-{2,}:?\\s*\\|)+\\s*(:?-{2,}:?\\s*)?\\|?$")

    /** La grandezza dei titoli di Notion, in punti di PageFlow (il testo normale è 16). */
    private val HEADING_SIZES = listOf(28, 22, 18, 16, 16, 16)

    /**
     * La pagina di [markdown]. [skipProperties]: le proprietà di una riga di un database, che Notion scrive
     * subito sotto il titolo ("Status: Done") e che il CSV ha già; si saltano.
     */
    fun parse(markdown: String, skipProperties: Set<String> = emptySet()): Page {
        val lines = markdown.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val items = ArrayList<ImportItem>()
        var title: String? = null
        var i = 0
        // Il titolo, e subito sotto le proprietà della riga.
        while (i < lines.size && lines[i].isBlank()) i++
        if (i < lines.size && lines[i].startsWith("# ")) {
            title = plainText(inline(lines[i].removePrefix("# ").trim()))
            i++
            if (skipProperties.isNotEmpty()) {
                while (i < lines.size && lines[i].isBlank()) i++
                while (i < lines.size && lines[i].substringBefore(':', "").trim().let { it.isNotEmpty() && it in skipProperties }) i++
            }
        }
        while (i < lines.size) {
            val raw = lines[i]
            val line = raw.trimEnd()
            val trimmed = line.trim()
            val indent = indentOf(raw)
            when {
                trimmed.isEmpty() -> i++
                trimmed.startsWith("```") -> {
                    val language = trimmed.removePrefix("```").trim().lowercase().takeIf { it.isNotEmpty() }
                    val code = ArrayList<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) code += lines[i++].trimEnd()
                    i++
                    items += ImportItem.Text(BlockType.CODE, listOf(RichTextSpan(code.joinToString("\n"))), indent, attrs = BlockAttrs(language = language))
                }
                trimmed.equals("<aside>", ignoreCase = true) -> {
                    val inside = ArrayList<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().equals("</aside>", ignoreCase = true)) {
                        lines[i].trim().takeIf { it.isNotEmpty() }?.let { inside += it }
                        i++
                    }
                    i++
                    val text = inside.joinToString("\n")
                    val icon = text.substringBefore(' ').takeIf { it.isNotEmpty() && it.length <= 8 && it.none(Char::isLetterOrDigit) && it.first().code > 0x2000 }
                    items += ImportItem.Text(
                        BlockType.CALLOUT,
                        inline(if (icon != null) text.removePrefix(icon).trimStart() else text),
                        indent,
                        attrs = BlockAttrs(icon = icon ?: "💡")
                    )
                }
                trimmed.startsWith(">") -> {
                    val quote = ArrayList<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) quote += lines[i++].trim().removePrefix(">").trim()
                    items += ImportItem.Text(BlockType.QUOTE, inline(quote.joinToString("\n")), indent)
                }
                trimmed.startsWith("|") && i + 1 < lines.size && TABLE_SEPARATOR.matches(lines[i + 1].trim()) -> {
                    val rows = ArrayList<List<String>>()
                    rows += cellsOf(trimmed)
                    i += 2
                    while (i < lines.size && lines[i].trim().startsWith("|")) rows += cellsOf(lines[i++].trim())
                    items += ImportItem.Table(rows)
                }
                DIVIDER.matches(trimmed) -> {
                    items += ImportItem.Divider
                    i++
                }
                else -> {
                    items += lineItem(trimmed, indent)
                    i++
                }
            }
        }
        return Page(title, items)
    }

    /** Una riga sola: un titolo, un elenco, una casella, un'immagine, il collegamento a una sottopagina o del testo. */
    private fun lineItem(line: String, indent: Int): ImportItem {
        HEADING.matchEntire(line)?.let { m ->
            val size = HEADING_SIZES[m.groupValues[1].length - 1]
            return ImportItem.Text(BlockType.PARAGRAPH, inline(m.groupValues[2]).map { it.copy(bold = true, size = size) }, indent)
        }
        TODO.matchEntire(line)?.let { m ->
            return ImportItem.Text(BlockType.CHECKBOX, inline(m.groupValues[2]), indent, checked = m.groupValues[1].isNotBlank())
        }
        BULLET.matchEntire(line)?.let { return ImportItem.Text(BlockType.BULLET_LIST_ITEM, inline(it.groupValues[1]), indent) }
        NUMBERED.matchEntire(line)?.let { return ImportItem.Text(BlockType.NUMBERED_LIST_ITEM, inline(it.groupValues[1]), indent) }
        IMAGE_LINE.matchEntire(line)?.let { m ->
            val target = m.groupValues[2].trim()
            // Un'immagine sul web: si scrive il suo indirizzo, come link.
            return if (isWeb(target)) {
                ImportItem.Text(BlockType.PARAGRAPH, listOf(RichTextSpan(m.groupValues[1].ifBlank { target }, link = target)), indent)
            } else {
                ImportItem.Image(target)
            }
        }
        LINK_LINE.matchEntire(line)?.let { m ->
            val target = m.groupValues[2].trim()
            if (!isWeb(target) && (target.contains(".md", ignoreCase = true) || target.contains(".csv", ignoreCase = true))) {
                return ImportItem.SubPage(target)
            }
        }
        return ImportItem.Text(BlockType.PARAGRAPH, inline(line), indent)
    }

    /** Quattro spazi (o un tab) per livello, come scrive Notion; due bastano per uno. */
    private fun indentOf(line: String): Int {
        var spaces = 0
        for (c in line) {
            when (c) {
                ' ' -> spaces++
                '\t' -> spaces += 4
                else -> break
            }
        }
        return (spaces + 2) / 4
    }

    private fun cellsOf(row: String): List<String> =
        row.trim().removePrefix("|").removeSuffix("|").split(Regex("(?<!\\\\)\\|")).map { plainText(inline(it.trim())) }

    fun isWeb(target: String): Boolean = target.startsWith("http://", true) || target.startsWith("https://", true) || target.startsWith("mailto:", true)

    fun plainText(spans: List<RichTextSpan>): String = spans.joinToString("") { it.text }

    private val ESCAPED = Regex("\\\\([\\\\`*_{}\\[\\]()#+\\-.!|~<>])")

    /** I pezzi del testo con grassetto, corsivo, barrato, codice e link (solo verso il web: gli altri sono pagine). */
    fun inline(text: String): List<RichTextSpan> {
        val out = ArrayList<RichTextSpan>()
        inlineInto(text, RichTextSpan(""), out)
        return out
    }

    private data class Mark(val open: String, val close: String, val apply: (RichTextSpan) -> RichTextSpan)

    private val MARKS = listOf(
        Mark("***", "***") { it.copy(bold = true, italic = true) },
        Mark("**", "**") { it.copy(bold = true) },
        Mark("__", "__") { it.copy(bold = true) },
        Mark("~~", "~~") { it.copy(strikethrough = true) },
        Mark("*", "*") { it.copy(italic = true) },
        Mark("_", "_") { it.copy(italic = true) }
    )

    private fun inlineInto(text: String, style: RichTextSpan, out: MutableList<RichTextSpan>) {
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) out += style.copy(text = plain.toString())
            plain.clear()
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length && ESCAPED.matches(text.substring(i, i + 2))) {
                plain.append(text[i + 1])
                i += 2
                continue
            }
            if (c == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    flush()
                    out += style.copy(text = text.substring(i + 1, end), font = PageFont.CONSOLAS.name)
                    i = end + 1
                    continue
                }
            }
            if (c == '[') {
                val close = text.indexOf("](", i + 1)
                val end = if (close > i) text.indexOf(')', close + 2) else -1
                if (close > i && end > close) {
                    flush()
                    val target = text.substring(close + 2, end).trim()
                    inlineInto(text.substring(i + 1, close), if (isWeb(target)) style.copy(link = target) else style, out)
                    i = end + 1
                    continue
                }
            }
            val mark = MARKS.firstOrNull { text.startsWith(it.open, i) }
            // Un "_" in mezzo a una parola (snake_case) non è corsivo.
            if (mark != null && !(mark.open.startsWith("_") && i > 0 && text[i - 1].isLetterOrDigit())) {
                val end = text.indexOf(mark.close, i + mark.open.length)
                if (end > i + mark.open.length) {
                    flush()
                    inlineInto(text.substring(i + mark.open.length, end), mark.apply(style), out)
                    i = end + mark.close.length
                    continue
                }
            }
            plain.append(c)
            i++
        }
        flush()
    }

    /** Le righe di un CSV, coi campi fra virgolette (anche su più righe) e le virgolette doppie. */
    fun csv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        val s = text.removePrefix("﻿")
        while (i < s.length) {
            val c = s[i]
            when {
                quoted && c == '"' && i + 1 < s.length && s[i + 1] == '"' -> { field.append('"'); i++ }
                c == '"' && (quoted || field.isEmpty()) -> quoted = !quoted
                !quoted && c == ',' -> { row += field.toString(); field.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < s.length && s[i + 1] == '\n') i++
                    row += field.toString()
                    field.clear()
                    if (row.any { it.isNotEmpty() }) rows += row
                    row = ArrayList()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row += field.toString()
            if (row.any { it.isNotEmpty() }) rows += row
        }
        return rows
    }
}
