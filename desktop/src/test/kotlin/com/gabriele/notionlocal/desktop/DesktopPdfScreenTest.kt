package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseLayout
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.InkStrokeEntity
import com.gabriele.notionlocal.data.entity.InkTool
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.RichTextSpan
import com.gabriele.notionlocal.data.export.ExportFormat
import com.gabriele.notionlocal.data.export.ExportOptions
import com.gabriele.notionlocal.data.export.PdfLayout
import com.gabriele.notionlocal.data.export.defaultPdfBackend
import com.gabriele.notionlocal.data.export.exportToFile
import com.gabriele.notionlocal.data.repository.DatabaseRepository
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
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * **Il PDF come la pagina sul PC** (14/12/2026, chiesto dall'utente: senza disegni i database affiancati venivano
 * stretti e col testo grande, con «Na-me», «Num-ber», «Checkb-ox» spezzati; coi disegni tutto minuscolo): la pagina
 * di prova dell'utente, quattro database in due gruppi di colonne. Le foto in `build/desktop-screenshots/pdf_screen_*.png`.
 */
class DesktopPdfScreenTest {
    private val dir = Files.createTempDirectory("pageflow-pdf-screen").toFile()
    private val context = DesktopContext(dir)
    private var order = 0

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        dir.deleteRecursively()
    }

    private fun block(type: BlockType, id: String, parent: String? = null, linked: String? = null) =
        BlockEntity(id = id, pageId = "prova", parentBlockId = parent, type = type, linkedPageId = linked, orderIndex = order++)

    /** Le parole del PDF (come le scrive, una cella o una riga alla volta) con la grandezza del loro testo. */
    private fun wordsOf(file: File): Map<String, Float> = Loader.loadPDF(file).use { document ->
        val words = HashMap<String, Float>()
        object : PDFTextStripper() {
            override fun writeString(text: String, positions: MutableList<TextPosition>) {
                positions.firstOrNull()?.let { words.putIfAbsent(text.trim(), it.fontSizeInPt) }
                super.writeString(text, positions)
            }
        }.apply { sortByPosition = true }.getText(document)
        words
    }

    private fun sheetOf(file: File): Pair<Float, Float> = Loader.loadPDF(file).use { document ->
        document.getPage(0).mediaBox.let { it.width to it.height }
    }

    private fun shoot(file: File, name: String): BufferedImage = Loader.loadPDF(file).use { document ->
        PDFRenderer(document).renderImageWithDPI(0, 90f).also { image ->
            ImageIO.write(image, "png", File("build/desktop-screenshots/pdf_screen_$name.png").apply { parentFile.mkdirs() })
        }
    }

    /** I punti della foto di questo colore, quasi esatto. */
    private fun spotsOf(image: BufferedImage, rgb: Int) = buildList {
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val c = image.getRGB(x, y)
            if ((16 downTo 0 step 8).all { abs(((c shr it) and 0xFF) - ((rgb shr it) and 0xFF)) <= 6 }) add(x to y)
        }
    }

    @Test
    fun theTestPageOfTheUser() = runBlocking<Unit> {
        assumeTrue("servono i caratteri di Windows", defaultPdfBackend() != null)
        AppSettings.init(context)
        val factory = ViewModelFactory(context)
        val repo = factory.pageRepository
        val rows = DatabaseRepository(AppDatabase.getInstance(context))
        repo.createPage(PageEntity(id = "prova", title = "Untitled"))
        // Due gruppi di colonne, due database per gruppo, come nella pagina di prova.
        for (group in 1..2) {
            repo.saveBlock(block(BlockType.COLUMN_LIST, "lista$group"))
            for (side in 1..2) {
                val n = (group - 1) * 2 + side
                repo.saveBlock(block(BlockType.COLUMN, "colonna$n", parent = "lista$group"))
                repo.createPage(PageEntity(id = "db$n", title = "Untitled", isDatabase = true, parentId = "prova", databaseLayout = DatabaseLayout.TABLE))
                repo.saveBlock(block(BlockType.DATABASE_LINK, "b$n", parent = "colonna$n", linked = "db$n"))
                rows.addColumn(DatabaseColumnEntity(id = "num$n", pageId = "db$n", name = "Number", type = ColumnType.NUMBER, orderIndex = 0))
                if (n == 1) {
                    rows.addColumn(DatabaseColumnEntity(id = "data", pageId = "db1", name = "Date", type = ColumnType.TEXT, orderIndex = 1))
                    rows.addColumn(DatabaseColumnEntity(id = "colore", pageId = "db1", name = "Color cell", type = ColumnType.COLOR, orderIndex = 2))
                    rows.addColumn(DatabaseColumnEntity(id = "spunta", pageId = "db1", name = "Checkbox", type = ColumnType.CHECKBOX, orderIndex = 3))
                }
                for (r in 0..2) {
                    val id = "r$n-$r"
                    rows.addRow(DatabaseRowEntity(id = id, pageId = "db$n", title = "abcdefghijkl"[(n - 1) * 3 + r].toString(), orderIndex = r))
                    rows.setCellValue(id, "num$n", "${(n - 1) * 3 + r + 1}")
                    if (n == 1) rows.setCellValue(id, "data", "1${r + 1}.12.2026")
                    // Un colore scuro con la scritta, uno chiaro senza (dal 15/12/2026).
                    if (n == 1 && r < 2) rows.setCellValue(id, "colore", listOf("#1F3A93|Blu", "#FFEB3B")[r])
                }
            }
        }

        // Senza la larghezza (come sul telefono): A4, e le intestazioni intere anche nella colonna stretta.
        val document = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF), "Untitled")!!
        val page = shoot(document.file, "document")
        assertWhole(document.file)
        // Le "Color cell" col loro colore, e sul blu scuro la scritta bianca.
        val blue = spotsOf(page, 0x1F3A93)
        assertTrue("la cella blu: ${blue.size}", blue.size > 200)
        assertTrue("la cella gialla", spotsOf(page, 0xFFEB3B).size > 200)
        val (xs, ys) = blue.map { it.first } to blue.map { it.second }
        val white = (ys.min()..ys.max()).sumOf { y -> (xs.min()..xs.max()).count { x -> (page.getRGB(x, y) and 0xFF) > 200 } }
        assertTrue("la scritta bianca sul blu: $white", white > 5)
        assertEquals(595f to 842f, sheetOf(document.file))

        // La pagina centrata del PC (larga 677): A4 verticale, come lo schermo.
        val centered = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF, pageWidthDp = 677f), "Untitled")!!
        shoot(centered.file, "centered")
        assertEquals(595f to 842f, sheetOf(centered.file))
        assertWhole(centered.file)

        // "Full width" a tutto schermo (larga 1600): un foglio più grande invece del testo minuscolo.
        val wide = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF, pageWidthDp = 1600f), "Untitled")!!
        shoot(wide.file, "wide")
        assertEquals(PdfLayout.screen(1600f).let { it.pageWidth.toFloat() to it.pageHeight.toFloat() }, sheetOf(wide.file))
        assertWhole(wide.file)
        val size = wordsOf(wide.file).entries.first { "Checkbox" in it.key }.value
        assertTrue("le celle almeno a 8 punti: $size", size >= 8f)

        // Col disegno fatto sulla pagina larga 1700 (prima un A5 col testo a 4 punti): lo stesso foglio grande.
        AppDatabase.getInstance(context).inkDao().insertAll(listOf(InkStrokeEntity(
            pageId = "prova", anchor = "lista1", tool = InkTool.PEN, color = 0xFFE53935, width = 3f,
            points = "40,20,50;600,60,50;1200,20,50", lineBlockId = "lista1", lineOffset = 0f, pageWidth = 1700f
        )))
        val drawn = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF, drawings = true, pageWidthDp = 1700f), "Untitled")!!
        shoot(drawn.file, "drawn")
        assertEquals(1191f to 842f, sheetOf(drawn.file))
        assertWhole(drawn.file)
        val drawnSize = wordsOf(drawn.file).entries.first { "Checkbox" in it.key }.value
        assertTrue("le celle almeno a 8 punti col disegno: $drawnSize", drawnSize >= 8f)
    }

    /** Le intestazioni intere: «Color cell» può andare a capo fra le due parole, non dentro una parola. */
    private fun assertWhole(file: File) {
        val words = wordsOf(file).keys.flatMap { it.split(' ') }.toSet()
        for (word in listOf("Name", "Number", "Date", "Color", "cell", "Checkbox")) {
            assertTrue("«$word» intero: $words", word in words)
        }
    }

    /**
     * **Un database con tante colonne** (14/12/2026, scelto dall'utente): non più una scheda per riga, ma la tabella
     * a strisce, ognuna con Name davanti e il testo grande come quello delle altre tabelle. Sulla pagina larga ci
     * sta tutta e resta una tabella sola.
     */
    @Test
    fun aWideDatabaseGoesInBands() = runBlocking<Unit> {
        assumeTrue("servono i caratteri di Windows", defaultPdfBackend() != null)
        AppSettings.init(context)
        val factory = ViewModelFactory(context)
        val repo = factory.pageRepository
        val rows = DatabaseRepository(AppDatabase.getInstance(context))
        repo.createPage(PageEntity(id = "prova", title = "Largo"))
        repo.createPage(PageEntity(id = "db", title = "Progetti", isDatabase = true, parentId = "prova", databaseLayout = DatabaseLayout.TABLE))
        repo.saveBlock(block(BlockType.DATABASE_LINK, "b", linked = "db"))
        val names = listOf("Priority", "Status", "Category", "Deadline", "Assignee", "Progress", "Location", "Comments", "Estimate", "Reference", "Department")
        names.forEachIndexed { i, name ->
            rows.addColumn(DatabaseColumnEntity(id = "c$i", pageId = "db", name = name, type = ColumnType.TEXT, orderIndex = i))
        }
        for (r in 0..2) {
            rows.addRow(DatabaseRowEntity(id = "r$r", pageId = "db", title = "Riga$r", orderIndex = r))
            names.indices.forEach { i -> rows.setCellValue("r$r", "c$i", "Lunghissimo$i") }
        }

        fun textOf(file: File) = Loader.loadPDF(file).use { PDFTextStripper().apply { sortByPosition = true }.getText(it) }
        fun count(text: String, word: String) = Regex("\\b$word\\b").findAll(text).count()

        // A4: tre strisce o giù di lì, ognuna con Name e le righe; nessuna intestazione spezzata, testo a 10 punti.
        val document = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF), "Untitled")!!
        shoot(document.file, "bands")
        val text = textOf(document.file)
        val bands = count(text, "Name")
        assertTrue("più strisce: $text", bands >= 2)
        assertEquals("Riga0 in ogni striscia", bands, count(text, "Riga0"))
        for (name in names) assertEquals("«$name» una volta e intero", 1, count(text, name))
        assertEquals(10f, wordsOf(document.file).entries.first { "Priority" in it.key }.value, 0.1f)

        // La pagina larga a tutto schermo: una tabella sola.
        val wide = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF, pageWidthDp = 1700f), "Untitled")!!
        shoot(wide.file, "bands_wide")
        assertEquals(1, count(textOf(wide.file), "Name"))
    }

    /**
     * **La pagina centrata non è più grande di un documento** (15/12/2026, chiesto dall'utente: col testo a 14 punti
     * era «un po' troppo grandino»): testo a 11 punti e margini più larghi; un disegno fatto all'inizio del testo
     * resta all'inizio del testo.
     */
    @Test
    fun theCenteredPageIsNoBiggerThanADocument() = runBlocking<Unit> {
        assumeTrue("servono i caratteri di Windows", defaultPdfBackend() != null)
        AppSettings.init(context)
        val factory = ViewModelFactory(context)
        val repo = factory.pageRepository
        repo.createPage(PageEntity(id = "prova", title = "Centrata"))
        repo.saveBlock(BlockEntity(
            id = "riga", pageId = "prova", type = BlockType.PARAGRAPH, orderIndex = 0,
            textJson = Json.encodeToString<List<RichTextSpan>>(listOf(RichTextSpan("Testo")))
        ))
        // Una linea dritta in giù all'inizio del testo: 20 dp dal bordo della pagina, come nell'editor.
        AppDatabase.getInstance(context).inkDao().insertAll(listOf(InkStrokeEntity(
            pageId = "prova", anchor = "riga", tool = InkTool.PEN, color = 0xFFE53935, width = 3f,
            points = "20,0,50;20,60,50", lineBlockId = "riga", lineOffset = 0f, pageWidth = 677f
        )))
        for (drawings in listOf(false, true)) {
            val pdf = exportToFile(context, factory, "prova", ExportOptions(ExportFormat.PDF, drawings = drawings, pageWidthDp = 677f), "Untitled")!!
            val image = shoot(pdf.file, if (drawings) "centered_drawn" else "centered_text")
            assertEquals(595f to 842f, sheetOf(pdf.file))
            assertEquals("il testo a 11 punti", 11f, wordsOf(pdf.file).getValue("Testo"), 0.1f)
            val textX = Loader.loadPDF(pdf.file).use { document ->
                var x = 0f
                object : PDFTextStripper() {
                    override fun writeString(text: String, positions: MutableList<TextPosition>) {
                        if (text.trim() == "Testo") x = positions.first().xDirAdj
                    }
                }.getText(document)
                x
            }
            assertTrue("margine più largo di quello del telefono: $textX", textX > 60f)
            if (drawings) {
                val red = buildList {
                    for (y in 0 until image.height) for (x in 0 until image.width) {
                        val c = image.getRGB(x, y)
                        if ((c shr 16 and 0xFF) > 150 && (c shr 8 and 0xFF) < 110 && (c and 0xFF) < 110) add(x)
                    }
                }
                assertTrue("la linea c'è", red.size > 20)
                val lineX = red.average().toFloat() * 72f / 90f
                assertTrue("la linea all'inizio del testo: $lineX, il testo a $textX", abs(lineX - textX) < 3f)
            }
        }
    }

    /** Il foglio: quello dove il testo viene più vicino agli 11 punti, mai sotto 8,5 finché ce n'è uno più grande. */
    @Test
    fun theSheetFollowsTheWidth() {
        fun sheet(width: Float) = PdfLayout.screen(width).let { it.pageWidth to it.pageHeight }
        assertEquals(420 to 595, sheet(411f))
        assertEquals(595 to 842, sheet(677f))
        assertEquals(595 to 842, sheet(1000f))
        assertEquals(842 to 595, sheet(1100f))
        assertEquals(842 to 595, sheet(1300f))
        assertEquals(1191 to 842, sheet(1600f))
        assertEquals(1191 to 842, sheet(1700f))
        assertEquals(1191 to 842, sheet(4000f))
        // Il testo dell'editor (16 dp) in proporzione, mai sotto 8,5 punti dove c'è un foglio più grande, e mai sopra
        // gli 11 di un documento (dal 15/12/2026): allora quello che avanza va nei margini.
        for (width in listOf(677f, 1100f, 1300f, 1700f, 2200f)) {
            assertTrue("$width: ${PdfLayout.screen(width).bodySize}", PdfLayout.screen(width).bodySize in 8.5f..11.01f)
        }
        assertEquals(11f, PdfLayout.screen(677f).bodySize, 0.01f)
        assertTrue("margini più larghi", PdfLayout.screen(677f).inset > 50f)
        assertEquals(0f, PdfLayout.screen(1900f).inset, 0.01f)
    }
}
