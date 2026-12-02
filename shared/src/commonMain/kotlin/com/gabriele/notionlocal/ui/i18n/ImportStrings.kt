package com.gabriele.notionlocal.ui.i18n

/** Le scritte dell'importazione da Notion e da Evernote (dal 01/12/2026). */
object ImportStrings {

    private fun t(en: String, it: String, de: String, fr: String, es: String, zh: String, ko: String, ja: String) =
        Strings.t(en, it, de, fr, es, zh, ko, ja)

    val import get() = t("Import", "Importa", "Importieren", "Importer", "Importar", "导入", "가져오기", "インポート")
    val fromNotion get() = t("Import from Notion", "Importa da Notion", "Aus Notion importieren", "Importer depuis Notion", "Importar de Notion", "从 Notion 导入", "Notion에서 가져오기", "Notionからインポート")
    val fromNotionNote get() = t(
        "The .zip of Notion's export (Settings → Export all workspace content, “Markdown & CSV”): pages, subpages, databases and images",
        "Lo .zip dell'export di Notion (Settings → Export all workspace content, “Markdown & CSV”): pagine, sottopagine, database e immagini",
        "Die .zip-Datei des Notion-Exports (Settings → Export all workspace content, „Markdown & CSV“): Seiten, Unterseiten, Datenbanken und Bilder",
        "Le .zip de l'export de Notion (Settings → Export all workspace content, « Markdown & CSV ») : pages, sous-pages, bases et images",
        "El .zip de la exportación de Notion (Settings → Export all workspace content, «Markdown & CSV»): páginas, subpáginas, bases de datos e imágenes",
        "Notion 导出的 .zip（Settings → Export all workspace content，“Markdown & CSV”）：页面、子页面、数据库和图片",
        "Notion 내보내기 .zip (Settings → Export all workspace content, “Markdown & CSV”): 페이지, 하위 페이지, 데이터베이스, 이미지",
        "Notionのエクスポートの.zip（Settings → Export all workspace content、「Markdown & CSV」）：ページ、サブページ、データベース、画像"
    )
    val fromEvernote get() = t("Import from Evernote", "Importa da Evernote", "Aus Evernote importieren", "Importer depuis Evernote", "Importar de Evernote", "从 Evernote 导入", "Evernote에서 가져오기", "Evernoteからインポート")
    val fromEvernoteNote get() = t(
        "A notebook exported as .enex: it becomes a database, with each note as a page",
        "Un taccuino esportato come .enex: diventa un database, con ogni nota come pagina",
        "Ein als .enex exportiertes Notizbuch: Es wird eine Datenbank, jede Notiz eine Seite",
        "Un carnet exporté en .enex : il devient une base, chaque note une page",
        "Una libreta exportada como .enex: se convierte en una base de datos, con cada nota como página",
        "导出为 .enex 的笔记本：变成一个数据库，每条笔记是一页",
        ".enex로 내보낸 노트북: 데이터베이스가 되고 각 노트가 페이지가 됩니다",
        ".enexで書き出したノートブック：データベースになり、各ノートがページになります"
    )
    val importing get() = t("Importing…", "Importazione…", "Wird importiert…", "Importation…", "Importando…", "正在导入…", "가져오는 중…", "インポート中…")
    val notionRoot get() = t("Notion import", "Importato da Notion", "Notion-Import", "Import Notion", "Importado de Notion", "Notion 导入", "Notion 가져오기", "Notionのインポート")
    val evernoteRoot get() = t("Evernote import", "Importato da Evernote", "Evernote-Import", "Import Evernote", "Importado de Evernote", "Evernote 导入", "Evernote 가져오기", "Evernoteのインポート")
    fun done(pages: Int, rows: Int, root: String) = t(
        "Imported $pages pages and $rows rows: they are in “$root”, at the bottom of the sidebar",
        "Importate $pages pagine e $rows righe: sono in “$root”, in fondo alla barra laterale",
        "$pages Seiten und $rows Zeilen importiert: Sie sind in „$root“, unten in der Seitenleiste",
        "$pages pages et $rows lignes importées : elles sont dans « $root », en bas de la barre latérale",
        "Importadas $pages páginas y $rows filas: están en «$root», al final de la barra lateral",
        "已导入 $pages 个页面和 $rows 行：在侧边栏底部的“$root”中",
        "페이지 ${pages}개와 행 ${rows}개를 가져왔습니다: 사이드바 아래의 “$root”에 있습니다",
        "$pages ページと $rows 行をインポートしました：サイドバー下の「$root」にあります"
    )
    val failed get() = t(
        "The file could not be read: is it the right export?", "Il file non si legge: è l'export giusto?",
        "Die Datei konnte nicht gelesen werden: Ist es der richtige Export?", "Le fichier ne peut pas être lu : est-ce le bon export ?",
        "No se pudo leer el archivo: ¿es la exportación correcta?", "无法读取该文件：这是正确的导出文件吗？",
        "파일을 읽을 수 없습니다: 올바른 내보내기 파일인가요?", "ファイルを読み込めません：正しいエクスポートですか？"
    )
}
