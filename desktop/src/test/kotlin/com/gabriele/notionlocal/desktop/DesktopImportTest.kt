package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.MULTI_VALUE_SEPARATOR
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.RichTextSpan
import com.gabriele.notionlocal.data.entity.SelectOption
import com.gabriele.notionlocal.data.entity.StatusGroup
import com.gabriele.notionlocal.data.entity.parseDateRange
import com.gabriele.notionlocal.data.entity.statusGroup
import com.gabriele.notionlocal.data.importer.EvernoteImport
import com.gabriele.notionlocal.data.importer.NotionImport
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

/**
 * **Importare da Notion e da Evernote** (01/12/2026, chiesto dall'utente): l'export di Notion (zip dentro zip,
 * Markdown e CSV) diventa pagine, sottopagine, immagini e database coi tipi giusti; un taccuino `.enex` un database
 * con una pagina per nota.
 */
class DesktopImportTest {
    private val dir: File = Files.createTempDirectory("pageflow-import").toFile()
    private val context = DesktopContext(dir)
    private lateinit var db: AppDatabase

    @Before
    fun setUp() = runBlocking {
        AppSettings.init(context)
        db = AppDatabase.getInstance(context)
        db.pageDao().insert(PageEntity(id = PageEntity.ROOT_PAGE_ID, title = "My Space"))
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private val json = Json { ignoreUnknownKeys = true }
    private fun spans(block: BlockEntity) = json.decodeFromString<List<RichTextSpan>>(block.textJson)
    private fun text(block: BlockEntity) = spans(block).joinToString("") { it.text }
    private suspend fun blocks(pageId: String) = db.blockDao().getBlocksForPageOnce(pageId).sortedBy { it.orderIndex }

    private fun png(): ByteArray = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    private fun zip(files: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    @Test
    fun aNotionExportBecomesPagesAndDatabases() = runBlocking {
        val id1 = "0123456789abcdef0123456789abcdef"
        val id2 = "11111111111111111111111111111111"
        val id3 = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val id4 = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        val folder = "Recipes $id1"
        val enc = { s: String -> s.replace(" ", "%20") }
        val recipes = """
            # Recipes

            Some **bold** and *italic* text with [a link](https://example.com) and `code`.

            ## Breakfast

            - First
                - Nested
            - [x] Done thing
            1. One

            > A quote

            ```kotlin
            val x = 1
            ```

            <aside>
            💡 Remember this
            </aside>

            | A | B |
            | --- | --- |
            | 1 | 2 |

            ![photo](${enc(folder)}/photo.png)

            [Pancakes](${enc(folder)}/${enc("Pancakes $id2")}.md)

            [Shopping](${enc(folder)}/${enc("Shopping $id3")}.csv)

            ---
        """.trimIndent()
        val csv = "﻿Name,Status,Qty,Bought,Due,Tags,Link\n" +
            "Milk,Done,2,Yes,\"January 5, 2024\",Dairy,https://example.com\n" +
            "Bread,Not started,1,No,\"January 6, 2024 3:00 PM\",Bakery,\n" +
            "Eggs,In progress,12,No,,\"Dairy, Protein\",\n"
        val milk = "# Milk\n\nStatus: Done\nQty: 2\n\nBuy the organic one.\n"
        val inner = zip(
            mapOf(
                "Recipes $id1.md" to recipes.toByteArray(),
                "$folder/photo.png" to png(),
                "$folder/Pancakes $id2.md" to "# Pancakes\n\nFlour, eggs, milk.\n".toByteArray(),
                "$folder/Shopping $id3.csv" to csv.toByteArray(),
                "$folder/Shopping ${id3}_all.csv" to csv.toByteArray(),
                "$folder/Shopping $id3/Milk $id4.md" to milk.toByteArray()
            )
        )
        val outer = zip(mapOf("Export-1234-Part-1.zip" to inner))

        val result = NotionImport(db, PageImageStore(context)).import({ outer.inputStream() }, "Notion import")
        assertEquals(3, result.rows)
        // La pagina dell'importazione, in fondo al menu principale.
        assertTrue(blocks(PageEntity.ROOT_PAGE_ID).any { it.type == BlockType.PAGE_LINK && it.linkedPageId == result.pageId })
        val recipesLink = blocks(result.pageId).single()
        val page = db.pageDao().getById(recipesLink.linkedPageId!!)!!
        assertEquals("Recipes", page.title)

        val content = blocks(page.id)
        val types = content.map { it.type }
        assertEquals(
            listOf(
                BlockType.PARAGRAPH, BlockType.PARAGRAPH, BlockType.BULLET_LIST_ITEM, BlockType.BULLET_LIST_ITEM, BlockType.CHECKBOX,
                BlockType.NUMBERED_LIST_ITEM, BlockType.QUOTE, BlockType.CODE, BlockType.CALLOUT, BlockType.TABLE, BlockType.IMAGE,
                BlockType.PAGE_LINK, BlockType.DATABASE_LINK, BlockType.DIVIDER
            ),
            types
        )
        val first = spans(content[0])
        assertTrue("grassetto: $first", first.any { it.text == "bold" && it.bold })
        assertTrue("corsivo: $first", first.any { it.text == "italic" && it.italic })
        assertTrue("link: $first", first.any { it.text == "a link" && it.link == "https://example.com" })
        assertTrue("codice: $first", first.any { it.text == "code" && it.font == "CONSOLAS" })
        assertTrue("titolo: ${spans(content[1])}", spans(content[1]).all { it.bold && it.size == 22 } && text(content[1]) == "Breakfast")
        assertEquals(listOf(0, 1), listOf(content[2].indentLevel, content[3].indentLevel))
        assertTrue(content[4].isChecked)
        assertEquals("kotlin", BlockAttrs.parse(content[7].attrsJson).language)
        assertEquals("💡", BlockAttrs.parse(content[8].attrsJson).icon)
        assertEquals("Remember this", text(content[8]))
        assertEquals(listOf("A", "B", "1", "2"), db.tableCellDao().getCellsForBlockOnce(content[9].id).sortedBy { it.rowIndex * 10 + it.colIndex }.map { it.text })
        assertNotNull(BlockAttrs.parse(content[10].attrsJson).file)
        assertEquals("Pancakes", db.pageDao().getById(content[11].linkedPageId!!)!!.title)

        // Il database, una volta sola, coi tipi delle colonne indovinati.
        val shopping = db.pageDao().getById(content[12].linkedPageId!!)!!
        assertTrue(shopping.isDatabase)
        assertEquals("Shopping", shopping.title)
        val columns = db.databaseDao().getColumnsForPageOnce(shopping.id).associateBy { it.name }
        assertEquals(
            mapOf(
                "Status" to ColumnType.STATUS, "Qty" to ColumnType.NUMBER, "Bought" to ColumnType.CHECKBOX, "Due" to ColumnType.DATE,
                "Tags" to ColumnType.MULTI_SELECT, "Link" to ColumnType.URL
            ),
            columns.mapValues { it.value.type }
        )
        val status = json.decodeFromString<List<SelectOption>>(columns.getValue("Status").optionsJson).associate { it.label to it.statusGroup }
        assertEquals(StatusGroup.COMPLETE, status["Done"])
        assertEquals(StatusGroup.IN_PROGRESS, status["In progress"])
        val rows = db.databaseDao().getRowsForPageOnce(shopping.id).associateBy { it.title }
        assertEquals(setOf("Milk", "Bread", "Eggs"), rows.keys)
        suspend fun cell(row: String, column: String) = db.databaseDao().getCell(rows.getValue(row).id, columns.getValue(column).id)?.value
        assertEquals("true", cell("Milk", "Bought"))
        assertEquals("Dairy${MULTI_VALUE_SEPARATOR}Protein", cell("Eggs", "Tags"))
        assertTrue(parseDateRange(cell("Bread", "Due")!!)!!.hasTime)
        // La pagina della riga senza le proprietà che Notion ripete sotto il titolo.
        val milkPage = rows.getValue("Milk").linkedPageId!!
        assertEquals(listOf("Buy the organic one."), blocks(milkPage).map { text(it) })
        // Solo la pagina di Recipes nella pagina dell'importazione: il database e Pancakes stanno dentro di lei.
        assertEquals(1, blocks(result.pageId).size)
    }

    @Test
    fun anEvernoteNotebookBecomesADatabase() = runBlocking {
        val image = png()
        val pdf = "%PDF-1.4 fake".toByteArray()
        val hash = MessageDigest.getInstance("MD5").digest(image).joinToString("") { "%02x".format(it) }
        val enex = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE en-export SYSTEM "http://xml.evernote.com/pub/evernote-export4.dtd">
            <en-export>
              <note>
                <title>Hello note</title>
                <content><![CDATA[<?xml version="1.0" encoding="UTF-8" standalone="no"?>
            <!DOCTYPE en-note SYSTEM "http://xml.evernote.com/pub/enml2.dtd">
            <en-note><div>Hello <b>world</b></div><div><en-todo checked="true"/>Task</div><en-media hash="$hash" type="image/png"/></en-note>]]></content>
                <created>20240105T101010Z</created>
                <tag>work</tag>
                <tag>ideas</tag>
                <resource><data encoding="base64">${Base64.getEncoder().encodeToString(image)}</data><mime>image/png</mime></resource>
                <resource><data encoding="base64">${Base64.getEncoder().encodeToString(pdf)}</data><mime>application/pdf</mime>
                  <resource-attributes><file-name>doc.pdf</file-name></resource-attributes></resource>
              </note>
            </en-export>
        """.trimIndent()
        val result = EvernoteImport(db, PageImageStore(context)).import({ enex.byteInputStream() }, "Notebook", "Evernote import")
        assertEquals(1, result.rows)
        val database = db.pageDao().getById(blocks(result.pageId).single().linkedPageId!!)!!
        assertEquals("Notebook", database.title)
        val row = db.databaseDao().getRowsForPageOnce(database.id).single()
        assertEquals("Hello note", row.title)
        val columns = db.databaseDao().getColumnsForPageOnce(database.id).associateBy { it.name }
        assertEquals("work${MULTI_VALUE_SEPARATOR}ideas", db.databaseDao().getCell(row.id, columns.getValue("Tags").id)?.value)
        assertNotNull(parseDateRange(db.databaseDao().getCell(row.id, columns.getValue("Created").id)!!.value))
        val content = blocks(row.linkedPageId!!)
        assertEquals(listOf(BlockType.PARAGRAPH, BlockType.CHECKBOX, BlockType.IMAGE, BlockType.FILE), content.map { it.type })
        assertTrue(spans(content[0]).any { it.text == "world" && it.bold })
        assertEquals("Task", text(content[1]))
        assertTrue(content[1].isChecked)
        assertEquals("doc.pdf", BlockAttrs.parse(content[3].attrsJson).name)
    }
}
