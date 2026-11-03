package com.gabriele.notionlocal.data.entity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * **"Relation" e "Rollup"** (21/10/2026): i conti, senza database. L'esempio
 * è quello dell'utente: i gruppi, le loro canzoni e le classifiche.
 */
class RelationsTest {

    private val zone = ZoneId.of("Europe/Rome")
    private fun day(text: String) = LocalDate.parse(text).atStartOfDay(zone).toInstant().toEpochMilli()

    // I gruppi.
    private val opal = DatabaseRowEntity(id = "opal", pageId = "groups", title = "Opal")
    private val amber = DatabaseRowEntity(id = "amber", pageId = "groups", title = "amber")
    private val groups = DatabaseSnapshot(columns = emptyList(), rows = listOf(opal, amber), cells = emptyMap())

    // Le canzoni: il gruppo (una Relation), l'uscita, le settimane in classifica, se è la title track.
    private val songGroup = DatabaseColumnEntity(
        id = "song-group", pageId = "songs", name = "Group", type = ColumnType.RELATION,
        optionsJson = encodeRelationConfig(RelationConfig(database = "groups"))
    )
    private val release = DatabaseColumnEntity(id = "release", pageId = "songs", name = "Release", type = ColumnType.DATE)
    private val weeks = DatabaseColumnEntity(id = "weeks", pageId = "songs", name = "Weeks", type = ColumnType.NUMBER)
    private val titleTrack = DatabaseColumnEntity(id = "title", pageId = "songs", name = "Title track", type = ColumnType.CHECKBOX)
    private val echo = DatabaseRowEntity(id = "echo", pageId = "songs", title = "Echo")
    private val starlight = DatabaseRowEntity(id = "starlight", pageId = "songs", title = "Starlight")
    private val avalanche = DatabaseRowEntity(id = "avalanche", pageId = "songs", title = "Avalanche")
    private val songs = DatabaseSnapshot(
        columns = listOf(songGroup, release, weeks, titleTrack),
        rows = listOf(echo, starlight, avalanche),
        cells = mapOf(
            ("echo" to "song-group") to "opal",
            ("starlight" to "song-group") to "amber",
            ("avalanche" to "song-group") to "amber",
            ("echo" to "release") to day("2023-04-10").toString(),
            ("starlight" to "release") to day("2024-05-13").toString(),
            ("avalanche" to "release") to day("2024-05-27").toString(),
            ("echo" to "weeks") to "12",
            ("starlight" to "weeks") to "20",
            ("avalanche" to "weeks") to "7",
            ("starlight" to "title") to "true",
            ("avalanche" to "title") to "true"
        )
    )
    private val databases = mapOf("groups" to groups, "songs" to songs)

    private fun rollup(property: String, calc: RollupCalc, linked: String) =
        computeRollup(RollupConfig("win-song", property, calc), linked, songs, { databases[it] }, PlainRollupFormatter, zone)

    @Test
    fun showOriginalReadsTheNamesAndTheRelationOfTheLinkedRows() {
        assertEquals("Echo, Starlight", rollup(SORT_BY_NAME, RollupCalc.SHOW_ORIGINAL, "echo|starlight").text)
        // Il gruppo di una canzone è anche lui una Relation: si leggono i nomi a due passi.
        assertEquals("Opal, amber, amber", rollup("song-group", RollupCalc.SHOW_ORIGINAL, "echo|starlight|avalanche").text)
        assertEquals("Opal, amber", rollup("song-group", RollupCalc.SHOW_UNIQUE, "echo|starlight|avalanche").text)
    }

    @Test
    fun countsAndPercentages() {
        val all = "echo|starlight|avalanche"
        assertEquals(RollupValue("3", 3.0), rollup(SORT_BY_NAME, RollupCalc.COUNT_ALL, all))
        assertEquals("2", rollup("song-group", RollupCalc.COUNT_UNIQUE, all).text)
        // Echo non è una title track: una casella vuota.
        assertEquals("1", rollup("title", RollupCalc.UNCHECKED, all).text)
        assertEquals("2", rollup("title", RollupCalc.CHECKED, all).text)
        assertEquals("66.7%", rollup("title", RollupCalc.PERCENT_CHECKED, all).text)
        assertEquals("0", rollup("weeks", RollupCalc.COUNT_EMPTY, all).text)
        assertEquals("100%", rollup("weeks", RollupCalc.PERCENT_NOT_EMPTY, all).text)
        // Nessuna riga collegata: si conta zero, le percentuali non hanno niente da dire.
        assertEquals("0", rollup(SORT_BY_NAME, RollupCalc.COUNT_ALL, "").text)
        assertTrue(rollup("title", RollupCalc.PERCENT_CHECKED, "").isEmpty)
    }

    @Test
    fun numbers() {
        val all = "echo|starlight|avalanche"
        assertEquals(RollupValue("39", 39.0), rollup("weeks", RollupCalc.SUM, all))
        assertEquals("13", rollup("weeks", RollupCalc.AVERAGE, all).text)
        assertEquals("12", rollup("weeks", RollupCalc.MEDIAN, all).text)
        assertEquals("7", rollup("weeks", RollupCalc.MIN, all).text)
        assertEquals("20", rollup("weeks", RollupCalc.MAX, all).text)
        assertEquals("13", rollup("weeks", RollupCalc.RANGE, all).text)
        assertEquals("16", rollup("weeks", RollupCalc.MEDIAN, "echo|starlight").text)
    }

    @Test
    fun dates() {
        val all = "echo|starlight|avalanche"
        assertEquals("2023-04-10", rollup("release", RollupCalc.EARLIEST_DATE, all).text)
        assertEquals(day("2024-05-27"), rollup("release", RollupCalc.LATEST_DATE, all).date)
        assertEquals("14", rollup("release", RollupCalc.DATE_RANGE, "starlight|avalanche").text)
    }

    @Test
    fun rowsThatAreGoneAreSkipped() {
        assertEquals("Echo", rollup(SORT_BY_NAME, RollupCalc.SHOW_ORIGINAL, "echo|deleted").text)
        assertEquals(listOf("Starlight"), relationTitles("deleted|starlight", songs))
    }

    @Test
    fun theRollupsOfAWholeDatabaseAndTheDatabasesTwoStepsAway() {
        val winSong = DatabaseColumnEntity(
            id = "win-song", pageId = "wins", name = "Song", type = ColumnType.RELATION,
            optionsJson = encodeRelationConfig(RelationConfig(database = "songs"))
        )
        val artist = DatabaseColumnEntity(
            id = "artist", pageId = "wins", name = "Artist", type = ColumnType.ROLLUP,
            optionsJson = encodeRollupConfig(RollupConfig(relation = "win-song", property = "song-group"))
        )
        val win1 = DatabaseRowEntity(id = "w1", pageId = "wins", title = "Chart C")
        val win2 = DatabaseRowEntity(id = "w2", pageId = "wins", title = "Chart A")
        val cells = mapOf(("w1" to "win-song") to "starlight")
        // Per leggere il gruppo serve anche il database dei gruppi.
        assertEquals(setOf("groups"), secondHopDatabases(listOf(winSong, artist), mapOf("songs" to songs)))
        assertEquals(emptySet<String>(), secondHopDatabases(listOf(winSong, artist), databases))
        val rollups = computeRollups(listOf(winSong, artist), listOf(win1, win2), cells, databases, PlainRollupFormatter)
        // Solo le celle con qualcosa da mostrare.
        assertEquals(mapOf(("w1" to "artist") to RollupValue("amber")), rollups)
    }

    @Test
    fun theTwinCellsFollowTheChanges() {
        val twin = mapOf("opal" to "old-song", "amber" to "starlight|echo|avalanche")
        // Echo passa da amber a Opal: Opal la guadagna, amber la perde.
        val changes = reverseChanges("echo", before = listOf("amber"), after = listOf("opal")) { twin[it] }
        assertEquals(mapOf("opal" to "old-song|echo", "amber" to "starlight|avalanche"), changes)
        // Una riga di là che non l'aveva già: niente da togliere.
        assertEquals(emptyMap<String, String>(), reverseChanges("old-song", listOf("amber"), emptyList()) { twin[it] })
        // Starlight resta di amber: niente da scrivere.
        assertEquals(emptyMap<String, String>(), reverseChanges("starlight", listOf("amber"), listOf("amber")) { twin[it] })
        val removed = reverseChanges("starlight", listOf("amber"), emptyList()) { twin[it] }
        assertEquals(mapOf("amber" to "echo|avalanche"), removed)
    }

    @Test
    fun theConfigurationSurvivesAndBelongsToItsType() {
        val config = RelationConfig(database = "groups", reverse = "twin")
        val column = songGroup.copy(optionsJson = encodeRelationConfig(config))
        assertEquals(config, column.relationConfig())
        assertTrue(column.relationConfig()!!.twoWay)
        assertNull(column.copy(type = ColumnType.TEXT).relationConfig())
        assertNull(column.rollupConfig())
        // Un vecchio elenco di tag non è una configurazione.
        assertNull(songGroup.copy(optionsJson = "[]").relationConfig())
        assertEquals(listOf("a", "b"), relationIds("a|b|a||"))
        assertEquals("a|b", encodeRelationIds(listOf("a", "b", "a")))
    }

    @Test
    fun theCalculationsFollowThePropertyType() {
        assertTrue(RollupCalc.SUM in rollupCalcsFor(ColumnType.NUMBER))
        assertTrue(RollupCalc.SUM !in rollupCalcsFor(null))
        assertTrue(RollupCalc.LATEST_DATE in rollupCalcsFor(ColumnType.CREATED_TIME))
        assertTrue(RollupCalc.SHOW_UNIQUE !in rollupCalcsFor(ColumnType.CHECKBOX))
        assertEquals(RollupCalc.SHOW_ORIGINAL, RollupCalc.of("NOPE"))
    }

    @Test
    fun aCopiedDatabaseKeepsItsLinksInside() {
        val self = DatabaseColumnEntity(
            id = "next", pageId = "songs", name = "Next single", type = ColumnType.RELATION,
            optionsJson = encodeRelationConfig(RelationConfig(database = "songs", reverse = "prev"))
        )
        val other = songGroup.copy(optionsJson = encodeRelationConfig(RelationConfig(database = "groups", reverse = "group-songs")))
        val count = DatabaseColumnEntity(
            id = "count", pageId = "songs", name = "Count", type = ColumnType.ROLLUP,
            optionsJson = encodeRollupConfig(RollupConfig(relation = "next", property = "weeks", calc = RollupCalc.SUM))
        )
        val ids = mapOf("next" to "next2", "prev" to "prev2", "song-group" to "group2", "weeks" to "weeks2", "count" to "count2")
        // Dentro la copia: anche la gemella è della copia.
        assertEquals(RelationConfig("copy", "prev2"), self.copy(optionsJson = copiedLinkOptions(self, "songs", "copy", ids)).relationConfig())
        // Verso un altro database: in un senso solo, la gemella di là è dell'originale.
        assertEquals(RelationConfig("groups"), other.copy(optionsJson = copiedLinkOptions(other, "songs", "copy", ids)).relationConfig())
        assertEquals(
            RollupConfig("next2", "weeks2", RollupCalc.SUM),
            count.copy(optionsJson = copiedLinkOptions(count, "songs", "copy", ids)).rollupConfig()
        )
        assertEquals("[]", copiedLinkOptions(weeks.copy(optionsJson = "[]"), "songs", "copy", ids))
    }

    @Test
    fun aChartCanHaveABarForEachLinkedRow() {
        val winSong = DatabaseColumnEntity(
            id = "win-song", pageId = "wins", name = "Song", type = ColumnType.RELATION,
            optionsJson = encodeRelationConfig(RelationConfig(database = "songs"))
        )
        val wins = (1..4).map { DatabaseRowEntity(id = "w$it", pageId = "wins", title = "Win $it") }
        val cells = mapOf(
            ("w1" to "win-song") to "starlight",
            ("w2" to "win-song") to "starlight",
            ("w3" to "win-song") to "echo"
        )
        val labels = ChartLabels(untitled = "Untitled", empty = "Empty", checked = "Checked", unchecked = "Unchecked", day = { it.toString() })
        val points = chartPoints(wins, listOf(winSong), cells, ChartSettings(groupColumnId = "win-song"), labels, zone, databases)
        assertEquals(setOf("Starlight" to 2.0, "Echo" to 1.0, "Empty" to 1.0), points.map { it.label to it.value }.toSet())
    }

    @Test
    fun theColumnCalculationCountsEachLinkedRow() {
        val values = listOf("a|b", "c", "")
        assertEquals(CalculationResult.Count(3), calculate(Calculation.COUNT_VALUES, ColumnType.RELATION, values))
        assertEquals(CalculationResult.Count(3), calculate(Calculation.COUNT_UNIQUE, ColumnType.RELATION, values + "a"))
        assertEquals(CalculationResult.Count(1), calculate(Calculation.COUNT_EMPTY, ColumnType.RELATION, values))
    }
}
