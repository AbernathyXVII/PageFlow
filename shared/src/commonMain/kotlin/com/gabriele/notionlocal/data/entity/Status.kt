package com.gabriele.notionlocal.data.entity

/*
 * **La proprietà "Status"** (dal 01/12/2026, chiesta dall'utente come su Notion): una Select a un valore le cui
 * etichette stanno in tre gruppi fissi, To-do, In progress e Complete (`SelectOption.group`; null = To-do). La
 * cella ha l'etichetta, come la Select; in più si legge il suo gruppo: per raggruppare (`GroupRuleSpec.statusGroups`),
 * per filtrare, per i calcoli ("Complete") e per mostrarla come casella ("Show as checkbox").
 */

enum class StatusGroup { TODO, IN_PROGRESS, COMPLETE }

val SelectOption.statusGroup: StatusGroup
    get() = StatusGroup.entries.firstOrNull { it.name == group } ?: StatusGroup.TODO

/** Davanti a un gruppo nei valori del filtro e nelle chiavi dei gruppi: così non si confonde con un'etichetta. */
const val STATUS_GROUP_PREFIX = "status:"

val StatusGroup.key: String get() = STATUS_GROUP_PREFIX + name

fun statusGroupOfKey(key: String): StatusGroup? =
    if (key.startsWith(STATUS_GROUP_PREFIX)) StatusGroup.entries.firstOrNull { it.name == key.removePrefix(STATUS_GROUP_PREFIX) } else null

/** Le etichette del gruppo [group], nel loro ordine. */
fun List<SelectOption>.labelsIn(group: StatusGroup): List<String> = filter { it.statusGroup == group }.map { it.label }

/** Le etichette in fila per gruppo (prima To-do, poi In progress, poi Complete), ognuna nel suo ordine. */
fun List<SelectOption>.inStatusOrder(): List<SelectOption> = StatusGroup.entries.flatMap { g -> filter { it.statusGroup == g } }

/** "Show as checkbox" sta in `numberDisplay`, come `linkShow` delle proprietà Link. */
const val STATUS_AS_CHECKBOX = "CHECKBOX"

val DatabaseColumnEntity.statusAsCheckbox: Boolean
    get() = type == ColumnType.STATUS && numberDisplay == STATUS_AS_CHECKBOX

/** La casella spuntata vale la prima etichetta di Complete; tolta, la prima di To-do (nessuna: la cella si svuota). */
fun statusCheckboxValue(options: List<SelectOption>, checked: Boolean): String =
    options.labelsIn(if (checked) StatusGroup.COMPLETE else StatusGroup.TODO).firstOrNull().orEmpty()

/** Le etichette di una Status nuova, una per gruppo come su Notion. */
fun defaultStatusOptions(notStarted: String, inProgress: String, done: String): List<SelectOption> = listOf(
    SelectOption(notStarted, TAG_COLORS[1].hex),
    SelectOption(inProgress, TAG_COLORS[6].hex, group = StatusGroup.IN_PROGRESS.name),
    SelectOption(done, TAG_COLORS[5].hex, group = StatusGroup.COMPLETE.name)
)

/**
 * Le etichette che un valore del filtro fa passare: un gruppo ([StatusGroup.key]) vale tutte le sue, così
 * un'etichetta aggiunta dopo in Complete passa già da "Complete".
 */
fun statusFilterLabels(options: List<SelectOption>, wanted: Collection<String>): Set<String> =
    wanted.flatMap { w -> statusGroupOfKey(w)?.let { options.labelsIn(it) } ?: listOf(w) }.toSet()
