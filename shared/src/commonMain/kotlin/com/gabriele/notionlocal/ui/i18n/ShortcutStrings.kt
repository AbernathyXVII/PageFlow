package com.gabriele.notionlocal.ui.i18n

/** Le scritte di "Custom shortcuts" nelle impostazioni (dal 26/11/2026). */
object ShortcutStrings {

    private fun t(en: String, it: String, de: String, fr: String, es: String, zh: String, ko: String, ja: String) =
        Strings.t(en, it, de, fr, es, zh, ko, ja)

    val customShortcuts get() = t("Custom shortcuts", "Scorciatoie personalizzate", "Eigene Tastenkürzel", "Raccourcis personnalisés", "Atajos personalizados", "自定义快捷键", "사용자 지정 단축키", "カスタムショートカット")
    val noneYet get() = t("None yet", "Nessuna, per ora", "Noch keine", "Aucun pour l'instant", "Ninguno por ahora", "暂无", "아직 없음", "まだありません")
    fun count(n: Int) = if (n == 1) {
        t("1 shortcut", "1 scorciatoia", "1 Tastenkürzel", "1 raccourci", "1 atajo", "1 个快捷键", "단축키 1개", "ショートカット 1 件")
    } else {
        t("$n shortcuts", "$n scorciatoie", "$n Tastenkürzel", "$n raccourcis", "$n atajos", "$n 个快捷键", "단축키 ${n}개", "ショートカット $n 件")
    }
    val intro get() = t(
        "Give your own keys to these commands. They work everywhere in the app, before the usual ones.",
        "Dai i tuoi tasti a questi comandi. Valgono in tutta l'app, prima di quelli di sempre.",
        "Gib diesen Befehlen eigene Tasten. Sie gelten in der ganzen App, vor den üblichen.",
        "Donnez vos propres touches à ces commandes. Elles valent dans toute l'app, avant les habituelles.",
        "Da tus propias teclas a estos comandos. Valen en toda la app, antes que las de siempre.",
        "为这些命令设置你自己的按键。它们在整个应用中生效，优先于默认快捷键。",
        "이 명령에 원하는 키를 지정하세요. 앱 전체에서 기본 단축키보다 먼저 적용됩니다.",
        "これらのコマンドに自分のキーを割り当てます。アプリ全体で、いつものキーより優先されます。"
    )
    val usual get() = t("Usual, can't be changed", "Di sempre, non si cambiano", "Üblich, nicht änderbar", "Habituels, non modifiables", "Habituales, no se cambian", "默认，不可更改", "기본, 변경 불가", "いつもの、変更不可")
    val general get() = t("General", "Generali", "Allgemein", "Général", "General", "常规", "일반", "一般")
    val addShortcut get() = t("Add shortcut", "Aggiungi scorciatoia", "Tastenkürzel hinzufügen", "Ajouter un raccourci", "Añadir atajo", "添加快捷键", "단축키 추가", "ショートカットを追加")
    val pressKeys get() = t(
        "Press the new shortcut keys",
        "Premi i tasti della nuova scorciatoia",
        "Drücke die Tasten des neuen Kürzels",
        "Appuyez sur les touches du nouveau raccourci",
        "Pulsa las teclas del nuevo atajo",
        "按下新快捷键",
        "새 단축키를 누르세요",
        "新しいショートカットキーを押してください"
    )
    val rule get() = t(
        "Ctrl or Alt together with a key, or F1–F12.",
        "Ctrl o Alt insieme a un tasto, oppure da F1 a F12.",
        "Strg oder Alt zusammen mit einer Taste, oder F1–F12.",
        "Ctrl ou Alt avec une touche, ou F1–F12.",
        "Ctrl o Alt junto con una tecla, o F1–F12.",
        "Ctrl 或 Alt 加一个键，或 F1–F12。",
        "Ctrl 또는 Alt와 다른 키, 또는 F1–F12.",
        "Ctrl か Alt と別のキー、または F1～F12。"
    )
    fun assignedTo(name: String) = t(
        "Currently assigned to: $name",
        "Ora è di: $name",
        "Zurzeit belegt mit: $name",
        "Actuellement attribué à : $name",
        "Ahora asignado a: $name",
        "当前分配给：$name",
        "현재 할당: $name",
        "現在の割り当て: $name"
    )
    fun builtIn(name: String) = t(
        "Instead of the usual: $name",
        "Al posto di quella di sempre: $name",
        "Statt des üblichen: $name",
        "À la place de l'habituel : $name",
        "En lugar del habitual: $name",
        "替换默认的：$name",
        "기본 단축키 대신: $name",
        "いつものキーの代わり: $name"
    )
    val assign get() = t("Assign", "Assegna", "Zuweisen", "Attribuer", "Asignar", "指定", "할당", "割り当て")
}
