package com.gabriele.notionlocal.ui.i18n

/** Le scritte dei post-it (dal 15/12/2026). */
object PostItStrings {

    private fun t(en: String, it: String, de: String, fr: String, es: String, zh: String, ko: String, ja: String) =
        Strings.t(en, it, de, fr, es, zh, ko, ja)

    val add get() = t("Add post-it", "Aggiungi post-it", "Haftnotiz hinzufügen", "Ajouter un post-it", "Añadir pósit", "添加便利贴", "포스트잇 추가", "付箋を追加")
    val postIt get() = t("Post-it", "Post-it", "Haftnotiz", "Post-it", "Pósit", "便利贴", "포스트잇", "付箋")
    val hint get() = t("Write here…", "Scrivi qui…", "Hier schreiben…", "Écrivez ici…", "Escribe aquí…", "在此输入…", "여기에 쓰기…", "ここに入力…")
    val close get() = t("Close post-it", "Chiudi post-it", "Haftnotiz schließen", "Fermer le post-it", "Cerrar pósit", "收起便利贴", "포스트잇 닫기", "付箋を閉じる")
    val delete get() = t("Delete post-it", "Elimina post-it", "Haftnotiz löschen", "Supprimer le post-it", "Eliminar pósit", "删除便利贴", "포스트잇 삭제", "付箋を削除")
    val deleteQuestion get() = t("Delete this post-it?", "Eliminare questo post-it?", "Diese Haftnotiz löschen?", "Supprimer ce post-it ?", "¿Eliminar este pósit?", "删除这张便利贴？", "이 포스트잇을 삭제할까요?", "この付箋を削除しますか？")
}
