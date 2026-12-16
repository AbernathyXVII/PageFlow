package com.gabriele.notionlocal.ui.i18n

/** Le scritte del Task Center (dal 16/12/2026). */
object TaskStrings {

    private fun t(en: String, it: String, de: String, fr: String, es: String, zh: String, ko: String, ja: String) =
        Strings.t(en, it, de, fr, es, zh, ko, ja)

    val tasks get() = t("Tasks", "Attività", "Aufgaben", "Tâches", "Tareas", "任务", "할 일", "タスク")
    val toDo get() = t("To do", "Da fare", "Offen", "À faire", "Pendientes", "待办", "할 일", "未完了")
    val done get() = t("Done", "Fatte", "Erledigt", "Terminées", "Hechas", "已完成", "완료", "完了")
    val nothingToDo get() = t(
        "Nothing to do: every checkbox is ticked.",
        "Niente da fare: tutte le caselle sono spuntate.",
        "Nichts zu tun: alle Kästchen sind abgehakt.",
        "Rien à faire : toutes les cases sont cochées.",
        "Nada pendiente: todas las casillas están marcadas.",
        "没有待办：所有复选框都已勾选。",
        "할 일이 없어요: 모든 체크박스가 체크되었어요.",
        "やることはありません。すべてのチェックボックスにチェックが入っています。"
    )
    val nothingDone get() = t(
        "No ticked checkboxes yet.",
        "Ancora nessuna casella spuntata.",
        "Noch keine abgehakten Kästchen.",
        "Aucune case cochée pour l'instant.",
        "Todavía no hay casillas marcadas.",
        "还没有勾选的复选框。",
        "아직 체크된 체크박스가 없어요.",
        "チェックの入ったチェックボックスはまだありません。"
    )
}
