package com.gabriele.notionlocal.data.entity

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * **Più filtri in una vista** (dal 07/12/2026, chiesto dall'utente): uno per proprietà, e si vedono
 * le righe che li passano tutti. Il primo resta in `PageEntity.filterColumnId` e `filterValue`, dove
 * stava quando ce n'era uno solo (così le viste di prima restano com'erano); gli altri in
 * `PageEntity.moreFiltersJson`, {"idColonna": "valore"} nell'ordine in cui sono stati messi. Il
 * valore si legge come quello di sempre (vedi `filterValue`).
 */
private val filtersJson = Json { ignoreUnknownKeys = true }

/** Tutti i filtri della vista, proprietà → valore, nell'ordine in cui sono stati messi. */
fun PageEntity.filterRules(): Map<String, String> {
    val rules = LinkedHashMap<String, String>()
    filterColumnId?.let { rules[it] = filterValue.orEmpty() }
    moreFiltersJson?.let { raw -> runCatching { filtersJson.decodeFromString<Map<String, String>>(raw) }.getOrNull() }
        ?.forEach { (column, value) -> rules.putIfAbsent(column, value) }
    return rules
}

/** La vista con questi filtri al posto dei suoi; un filtro senza valore non si tiene. */
fun PageEntity.withFilterRules(rules: Map<String, String>): PageEntity {
    val kept = rules.filterValues { it.isNotBlank() }.entries.toList()
    val more = kept.drop(1).associate { it.key to it.value }
    return copy(
        filterColumnId = kept.firstOrNull()?.key,
        filterValue = kept.firstOrNull()?.value,
        moreFiltersJson = more.takeIf { it.isNotEmpty() }?.let { filtersJson.encodeToString<Map<String, String>>(it) }
    )
}

/** [PageEntity.moreFiltersJson] con le proprietà rinominate da [column] (una copia del database ne ha di nuove). */
fun remapMoreFilters(raw: String?, column: (String) -> String): String? =
    raw?.let { runCatching { filtersJson.decodeFromString<Map<String, String>>(it) }.getOrNull() }
        ?.mapKeys { (key, _) -> column(key) }
        ?.let { filtersJson.encodeToString<Map<String, String>>(it) }
