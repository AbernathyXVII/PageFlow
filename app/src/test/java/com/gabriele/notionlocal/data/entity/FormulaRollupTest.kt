package com.gabriele.notionlocal.data.entity

import com.gabriele.notionlocal.data.formula.FormulaConfig
import com.gabriele.notionlocal.data.formula.FormulaValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * **Le formule nei Rollup e nei grafici** (dal 02/12/2026, chiesto dall'utente per il diario: la media del
 * Punteggio, una formula 1–5 dall'umore, di una settimana), e l'ordine delle viste.
 */
class FormulaRollupTest {

    private val zone = ZoneId.of("Europe/Rome")
    private val mood = DatabaseColumnEntity(id = "mood", pageId = "diary", name = "Umore", type = ColumnType.SELECT)
    private val score = DatabaseColumnEntity(
        id = "score", pageId = "diary", name = "Punteggio", type = ColumnType.FORMULA,
        optionsJson = FormulaConfig.encode(FormulaConfig("""ifs(contains(prop("Umore"), "Ottimo"), 5, contains(prop("Umore"), "Triste"), 2, "")"""))
    )
    private val days = (1..3).map { DatabaseRowEntity(id = "d$it", pageId = "diary", title = "Day $it") }
    private val diary = DatabaseSnapshot(
        columns = listOf(mood, score),
        rows = days,
        cells = mapOf(("d1" to "mood") to "😄 Ottimo", ("d2" to "mood") to "😔 Triste", ("d3" to "mood") to "")
    )

    private fun rollup(calc: RollupCalc, linked: String) =
        computeRollup(RollupConfig("days", "score", calc), linked, diary, { null }, PlainRollupFormatter, zone)

    @Test
    fun aFormulaOffersTheNumberCalculations() {
        assertTrue(RollupCalc.AVERAGE in rollupCalcsFor(ColumnType.FORMULA))
        assertTrue(RollupCalc.LATEST_DATE in rollupCalcsFor(ColumnType.FORMULA))
    }

    @Test
    fun theAverageOfAFormulaSkipsTheEmptyOnes() {
        // 5 e 2; il terzo giorno senza umore non conta.
        assertEquals(3.5, rollup(RollupCalc.AVERAGE, "d1|d2|d3").number!!, 0.0001)
        assertEquals(7.0, rollup(RollupCalc.SUM, "d1|d2|d3").number!!, 0.0001)
        assertEquals("5, 2", rollup(RollupCalc.SHOW_ORIGINAL, "d1|d2|d3").text)
        assertTrue(rollup(RollupCalc.AVERAGE, "d3").isEmpty)
    }

    @Test
    fun aChartCanShowTheNumbersOfAFormula() {
        val labels = ChartLabels(untitled = "Untitled", empty = "Empty", checked = "Checked", unchecked = "Unchecked", day = { it.toString() })
        val formulas = mapOf(("d1" to "score") to FormulaValue.Num(5.0), ("d2" to "score") to FormulaValue.Num(2.0), ("d3" to "score") to FormulaValue.Empty)
        val points = chartPoints(days, listOf(mood, score), emptyMap(), ChartSettings(valueColumnId = "score"), labels, zone, formulas = formulas)
        assertEquals(listOf("Day 1" to 5.0, "Day 2" to 2.0, "Day 3" to 0.0), points.map { it.label to it.value })
    }

    @Test
    fun viewsFollowTheChosenOrderAndTheNewOnesGoAtTheEnd() {
        val views = listOf("db", "today", "week", "new")
        assertEquals(views, views.inViewOrder(null) { it })
        assertEquals(listOf("today", "db", "week", "new"), views.inViewOrder(listOf("today", "db", "week", "gone")) { it })
    }
}
