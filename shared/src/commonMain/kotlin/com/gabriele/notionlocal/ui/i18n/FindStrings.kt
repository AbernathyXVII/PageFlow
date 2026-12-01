package com.gabriele.notionlocal.ui.i18n

/** Le scritte di "Find in page" e "Replace" (dal 01/12/2026). */
object FindStrings {

    private fun t(en: String, it: String, de: String, fr: String, es: String, zh: String, ko: String, ja: String) =
        Strings.t(en, it, de, fr, es, zh, ko, ja)

    val findInPage get() = t("Find in page", "Cerca nella pagina", "Auf der Seite suchen", "Rechercher dans la page", "Buscar en la página", "在页面中查找", "페이지에서 찾기", "ページ内を検索")
    val replace get() = t("Replace", "Sostituisci", "Ersetzen", "Remplacer", "Reemplazar", "替换", "바꾸기", "置換")
    val replaceAll get() = t("Replace all", "Sostituisci tutto", "Alle ersetzen", "Tout remplacer", "Reemplazar todo", "全部替换", "모두 바꾸기", "すべて置換")
    val replaceWith get() = t("Replace with", "Sostituisci con", "Ersetzen durch", "Remplacer par", "Reemplazar por", "替换为", "바꿀 내용", "置換後の文字列")
    val noResults get() = t("No results", "Nessun risultato", "Keine Treffer", "Aucun résultat", "Sin resultados", "无结果", "결과 없음", "見つかりません")
    val previous get() = t("Previous", "Precedente", "Vorheriger", "Précédent", "Anterior", "上一个", "이전", "前へ")
    val next get() = t("Next", "Successivo", "Nächster", "Suivant", "Siguiente", "下一个", "다음", "次へ")
    val close get() = t("Close", "Chiudi", "Schließen", "Fermer", "Cerrar", "关闭", "닫기", "閉じる")
    val showReplace get() = t("Show replace", "Mostra Sostituisci", "Ersetzen anzeigen", "Afficher Remplacer", "Mostrar Reemplazar", "显示替换", "바꾸기 표시", "置換を表示")
    fun replaced(count: Int) = t(
        "Replaced $count", "Sostituite $count", "$count ersetzt", "$count remplacé(s)", "$count reemplazado(s)", "已替换 $count 处", "${count}개 바꿈", "$count 件を置換しました"
    )
}
