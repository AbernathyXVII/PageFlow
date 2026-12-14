package com.gabriele.notionlocal.data.export

import com.gabriele.notionlocal.platform.PlatformContext
import java.io.File

/**
 * Il PDF del PC (vedi `DesktopPdfBackend`); null senza i caratteri di Windows.
 * Coi disegni, larga quanto la pagina su cui si è disegnato (dal 08/12/2026,
 * `drawingWidthOf`); per i tratti di prima, che non lo sanno, un telefono
 * largo [PHONE_WIDTH_DP]. Senza, larga quanto la pagina sullo schermo
 * ([pageWidthDp], dal 14/12/2026: vedi `PdfLayout.screen`); se non si sa, un
 * documento A4.
 */
actual fun pdfWriter(context: PlatformContext, fileOf: (String) -> File?, untitled: String, drawings: Boolean, pageWidthDp: Float?): PdfWriter? {
    val backend = defaultPdfBackend() ?: return null
    return PdfWriter { pages, out ->
        val layout = when {
            drawings -> drawingWidthOf(pages)?.let { PdfLayout.screen(it) } ?: PdfLayout.phone(PHONE_WIDTH_DP)
            pageWidthDp != null -> PdfLayout.screen(pageWidthDp)
            else -> PdfLayout.DOCUMENT
        }
        PdfExport(fileOf, untitled, layout, backend = backend).write(pages, out)
    }
}

/** La larghezza più comune di un telefono Android, in dp. */
private const val PHONE_WIDTH_DP = 411f
