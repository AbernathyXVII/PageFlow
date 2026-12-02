package com.gabriele.notionlocal.data.entity

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * **I filtri per data relativi** (dal 01/12/2026, per il diario chiesto dall'utente, come su Notion): giorni che
 * si spostano con oggi. Nel valore del filtro sono "rel:TODAY" e simili; la settimana va dal lunedì alla
 * domenica, come nel resto dell'app.
 */
enum class RelativeDate { TODAY, THIS_WEEK, THIS_MONTH, LAST_7_DAYS, NEXT_7_DAYS }

const val RELATIVE_DATE_PREFIX = "rel:"

val RelativeDate.value: String get() = RELATIVE_DATE_PREFIX + name

fun relativeDateOf(value: String?): RelativeDate? =
    if (value?.startsWith(RELATIVE_DATE_PREFIX) == true) RelativeDate.entries.firstOrNull { it.name == value.removePrefix(RELATIVE_DATE_PREFIX) } else null

/** Il primo e l'ultimo giorno, compresi, visti da [today]. */
fun RelativeDate.days(today: LocalDate): Pair<LocalDate, LocalDate> = when (this) {
    RelativeDate.TODAY -> today to today
    RelativeDate.THIS_WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusDays(6) }
    RelativeDate.THIS_MONTH -> today.withDayOfMonth(1) to today.with(TemporalAdjusters.lastDayOfMonth())
    RelativeDate.LAST_7_DAYS -> today.minusDays(6) to today
    RelativeDate.NEXT_7_DAYS -> today to today.plusDays(6)
}
