package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockAttrs
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.RichTextSpan
import com.gabriele.notionlocal.data.export.ExportFormat
import com.gabriele.notionlocal.data.export.ExportOptions
import com.gabriele.notionlocal.data.export.defaultPdfBackend
import com.gabriele.notionlocal.data.export.exportToFile
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.platform.DesktopContext
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * **Le colonne nel PDF** (dal 08/12/2026): affiancate come sul PC, ognuna larga quanto la sua parte; una colonna
 * lunga continua sul foglio dopo e quello che viene dopo comincia sotto di lei. Nel PDF coi disegni del telefono
 * restano una sotto l'altra. Le foto dei fogli restano in `build/desktop-screenshots/pdf_columns_*.png`.
 */
class DesktopPdfColumnsTest {
    private val dir = Files.createTempDirectory("pageflow-pdf-columns").toFile()
    private val context = DesktopContext(dir)
    private var order = 0

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun block(type: BlockType, text: String = "", id: String? = null, parent: String? = null, attrs: BlockAttrs? = null) = BlockEntity(
        id = id ?: java.util.UUID.randomUUID().toString(),
        pageId = "prova",
        parentBlockId = parent,
        type = type,
        textJson = Json.encodeToString<List<RichTextSpan>>(if (text.isEmpty()) emptyList() else listOf(RichTextSpan(text))),
        orderIndex = order++,
        attrsJson = attrs?.let { Json.encodeToString(it) } ?: "{}"
    )

    /** Dove sta ogni parola: il foglio (da 1) e il punto in alto a sinistra. */
    private data class Word(val page: Int, val x: Float, val y: Float)

    private fun wordsOf(file: File): Map<String, Word> = Loader.loadPDF(file).use { document ->
        val words = HashMap<String, Word>()
        object : PDFTextStripper() {
            override fun writeString(text: String, positions: MutableList<TextPosition>) {
                positions.firstOrNull()?.let { words.putIfAbsent(text.trim(), Word(currentPageNo, it.xDirAdj, it.yDirAdj)) }
                super.writeString(text, positions)
            }
        }.apply { sortByPosition = true }.getText(document)
        words
    }

    private fun shoot(file: File, name: String) = Loader.loadPDF(file).use { document ->
        val renderer = PDFRenderer(document)
        for (index in 0 until document.numberOfPages) {
            File("build/desktop-screenshots/${name}_${index + 1}.png").apply { parentFile.mkdirs() }
                .let { ImageIO.write(renderer.renderImageWithDPI(index, 90f), "png", it) }
        }
    }

    @Test
    fun columnsSideBySideAndOneUnderTheOtherWithPhoneDrawings() = runBlocking<Unit> {
        assumeTrue("servono i caratteri di Windows", defaultPdfBackend() != null)
        AppSettings.init(context)
        val factory = ViewModelFactory(context)
        val repo = factory.pageRepository
        repo.createPage(PageEntity(id = "prova", title = "Colonne"))
        val blocks = listOf(
            block(BlockType.PARAGRAPH, "PrimaDelleColonne"),
            block(BlockType.COLUMN_LIST, id = "lista"),
            block(BlockType.COLUMN, id = "sinistra", parent = "lista", attrs = BlockAttrs(width = 0.6f)),
            block(BlockType.COLUMN, id = "destra", parent = "lista", attrs = BlockAttrs(width = 0.4f))
        ) + (1..60).map { block(BlockType.PARAGRAPH, "Sinistra%02d".format(it), parent = "sinistra") } + listOf(
            block(BlockType.PARAGRAPH, "Destra01", parent = "destra"),
            block(BlockType.CALLOUT, "RiquadroDestro", parent = "destra"),
            block(BlockType.PARAGRAPH, "Destra02", parent = "destra"),
            block(BlockType.PARAGRAPH, "DopoLeColonne")
        )
        blocks.forEach { repo.saveBlock(it) }

        val pdf = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF), "Untitled")!!
        shoot(pdf.file, "pdf_columns")
        val words = wordsOf(pdf.file)
        val before = words.getValue("PrimaDelleColonne")
        val left = words.getValue("Sinistra01")
        val right = words.getValue("Destra01")
        val callout = words.getValue("RiquadroDestro")
        val last = words.getValue("Sinistra60")
        val after = words.getValue("DopoLeColonne")
        // Affiancate, dalla stessa riga: la sinistra al margine, la destra dopo il 60% del foglio e lo spazio fra le due.
        assertEquals(1, left.page)
        assertEquals(1, right.page)
        assertTrue("stessa riga: $left $right", abs(left.y - right.y) < 2f)
        assertTrue("sinistra al margine: $left", abs(left.x - before.x) < 2f)
        val expected = before.x + (595f - 2 * before.x) * 0.6f + 18f
        assertTrue("destra a $expected: $right", abs(right.x - expected) < 4f)
        assertTrue("il riquadro nella colonna di destra: $callout", callout.page == 1 && callout.x > right.x)
        assertEquals(1, words.getValue("Destra02").page)
        // La colonna lunga continua sul foglio dopo, e il resto comincia sotto di lei.
        assertTrue("la sinistra continua: $last", last.page >= 2)
        assertTrue("dopo le colonne sotto la più lunga: $after $last", after.page == last.page && after.y > last.y)
        assertTrue("dopo le colonne di nuovo al margine: $after", abs(after.x - before.x) < 2f)

        // Coi disegni, impaginato come sul telefono (largo 411): una colonna sotto l'altra, come lì.
        val phone = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF, drawings = true), "Untitled")!!
        shoot(phone.file, "pdf_columns_phone")
        val stacked = wordsOf(phone.file)
        val phoneLeft = stacked.getValue("Sinistra01")
        val phoneRight = stacked.getValue("Destra01")
        val phoneLast = stacked.getValue("Sinistra60")
        assertTrue("una sotto l'altra: $phoneLeft $phoneRight", abs(phoneLeft.x - phoneRight.x) < 2f)
        assertTrue("la destra dopo tutta la sinistra: $phoneLast $phoneRight", phoneRight.page > phoneLast.page || (phoneRight.page == phoneLast.page && phoneRight.y > phoneLast.y))
    }
}
