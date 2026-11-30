package com.gabriele.notionlocal.ui.i18n

/** Le scritte dei commenti delle pagine (dal 30/11/2026). */
object CommentStrings {

    private fun t(en: String, it: String, de: String, fr: String, es: String, zh: String, ko: String, ja: String) =
        Strings.t(en, it, de, fr, es, zh, ko, ja)

    val addComment get() = t("Add a comment", "Aggiungi un commento", "Kommentar hinzufügen", "Ajouter un commentaire", "Añadir un comentario", "添加评论", "댓글 추가", "コメントを追加")
    val hint get() = t("Add a comment…", "Aggiungi un commento…", "Kommentar hinzufügen…", "Ajouter un commentaire…", "Añade un comentario…", "添加评论…", "댓글 추가…", "コメントを追加…")
    val send get() = t("Send", "Invia", "Senden", "Envoyer", "Enviar", "发送", "보내기", "送信")
    val edit get() = t("Edit comment", "Modifica commento", "Kommentar bearbeiten", "Modifier le commentaire", "Editar comentario", "编辑评论", "댓글 편집", "コメントを編集")
    val delete get() = t("Delete comment", "Elimina commento", "Kommentar löschen", "Supprimer le commentaire", "Eliminar comentario", "删除评论", "댓글 삭제", "コメントを削除")
    val deleteQuestion get() = t("Delete this comment?", "Eliminare questo commento?", "Diesen Kommentar löschen?", "Supprimer ce commentaire ?", "¿Eliminar este comentario?", "删除这条评论？", "이 댓글을 삭제할까요?", "このコメントを削除しますか？")
    val edited get() = t("edited", "modificato", "bearbeitet", "modifié", "editado", "已编辑", "편집됨", "編集済み")
    val save get() = t("Save", "Salva", "Speichern", "Enregistrer", "Guardar", "保存", "저장", "保存")
    val options get() = t("Comment options", "Opzioni del commento", "Kommentaroptionen", "Options du commentaire", "Opciones del comentario", "评论选项", "댓글 옵션", "コメントのオプション")
}
