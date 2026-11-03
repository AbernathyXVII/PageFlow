package com.gabriele.notionlocal.viewmodel

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.entity.BlockEntity
import com.gabriele.notionlocal.data.entity.BlockType
import com.gabriele.notionlocal.data.entity.ColumnType
import com.gabriele.notionlocal.data.entity.DatabaseColumnEntity
import com.gabriele.notionlocal.data.entity.DatabaseRowEntity
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.entity.RelationConfig
import com.gabriele.notionlocal.data.entity.RollupCalc
import com.gabriele.notionlocal.data.entity.RollupConfig
import com.gabriele.notionlocal.data.entity.SORT_BY_NAME
import com.gabriele.notionlocal.data.entity.encodeRelationConfig
import com.gabriele.notionlocal.data.entity.encodeRollupConfig
import com.gabriele.notionlocal.data.entity.relationConfig
import com.gabriele.notionlocal.data.entity.relationIds
import com.gabriele.notionlocal.data.repository.DatabaseRepository
import com.gabriele.notionlocal.data.repository.PageRepository
import com.gabriele.notionlocal.data.repository.PageRepository.DuplicateTarget
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * **"Relation" e "Rollup"** (21/10/2026) con il database vero: le due metà
 * di una Relation nei due sensi restano allineate, il Rollup segue le righe
 * collegate anche a due passi, e la copia di una riga o di un database si
 * porta dietro i collegamenti giusti. L'esempio è quello dell'utente:
 * gruppi, canzoni e classifiche.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RelationTest {

    private lateinit var db: AppDatabase
    private lateinit var pages: PageRepository
    private lateinit var repository: DatabaseRepository
    private lateinit var viewModel: DatabaseViewModel

    private val groups = PageEntity(title = "Groups", isDatabase = true)
    private val songs = PageEntity(title = "Songs", isDatabase = true)
    private val wins = PageEntity(title = "Charts", isDatabase = true)
    private val opal = DatabaseRowEntity(pageId = groups.id, title = "Opal", orderIndex = 0)
    private val amber = DatabaseRowEntity(pageId = groups.id, title = "amber", orderIndex = 1)
    private val echo = DatabaseRowEntity(pageId = songs.id, title = "Echo", orderIndex = 0)
    private val starlight = DatabaseRowEntity(pageId = songs.id, title = "Starlight", orderIndex = 1)
    private val chartC = DatabaseRowEntity(pageId = wins.id, title = "Chart C", orderIndex = 0)
    private val chartA = DatabaseRowEntity(pageId = wins.id, title = "Chart A", orderIndex = 1)

    private val songGroup = DatabaseColumnEntity(
        pageId = songs.id, name = "Group", type = ColumnType.RELATION,
        optionsJson = encodeRelationConfig(RelationConfig(database = groups.id))
    )

    @Before
    fun setUp() = runBlocking<Unit> {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        pages = PageRepository(db)
        repository = DatabaseRepository(db)
        listOf(groups, songs, wins).forEach { pages.createPage(it) }
        listOf(opal, amber, echo, starlight, chartC, chartA).forEach { db.databaseDao().insertRow(it) }
        viewModel = DatabaseViewModel(repository, pages)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        fail("Non è successo: $what")
    }

    private suspend fun column(id: String) = db.databaseDao().getColumnById(id)!!
    private suspend fun cell(rowId: String, columnId: String) = db.databaseDao().getCell(rowId, columnId)?.value.orEmpty()
    private suspend fun twinOf(column: DatabaseColumnEntity) = column(column.id).relationConfig()?.reverse?.let { db.databaseDao().getColumnById(it) }

    @Test
    fun aTwoWayRelationHasItsTwinAndBothHalvesStayInSync() = runBlocking<Unit> {
        repository.addRelationColumn(songGroup, twoWayName = "Songs")
        val twin = twinOf(songGroup)!!
        assertEquals(groups.id, twin.pageId)
        assertEquals("Songs", twin.name)
        assertEquals(RelationConfig(database = songs.id, reverse = songGroup.id), twin.relationConfig())

        repository.setRelation(echo.id, column(songGroup.id), opal.id)
        repository.setRelation(starlight.id, column(songGroup.id), amber.id)
        assertEquals(echo.id, cell(opal.id, twin.id))
        assertEquals(starlight.id, cell(amber.id, twin.id))

        // Echo passa ad amber: Opal la perde, amber la guadagna.
        repository.setRelation(echo.id, column(songGroup.id), amber.id)
        assertEquals("", cell(opal.id, twin.id))
        assertEquals(listOf(starlight.id, echo.id), relationIds(cell(amber.id, twin.id)))

        // E dall'altra parte vale lo stesso: Opal riprende Echo.
        repository.setRelation(opal.id, twin, echo.id)
        assertEquals(listOf(amber.id, opal.id), relationIds(cell(echo.id, songGroup.id)))
    }

    @Test
    fun twoWayCanBeTurnedOnRenamedAndOff() = runBlocking<Unit> {
        repository.addRelationColumn(songGroup, twoWayName = null)
        assertNull(twinOf(songGroup))
        repository.setRelation(echo.id, column(songGroup.id), opal.id)
        repository.setRelation(starlight.id, column(songGroup.id), amber.id)

        // Accesa: la gemella nasce già con le canzoni di ogni gruppo.
        repository.updateRelationColumn(column(songGroup.id), twoWayName = "Songs")
        val twin = twinOf(songGroup)!!
        assertEquals(echo.id, cell(opal.id, twin.id))
        assertEquals(starlight.id, cell(amber.id, twin.id))

        // Col nome nuovo, la stessa gemella rinominata.
        repository.updateRelationColumn(column(songGroup.id).copy(name = "Artist"), twoWayName = "Brani")
        assertEquals("Brani", twinOf(songGroup)!!.name)
        assertEquals(twin.id, twinOf(songGroup)!!.id)
        assertEquals("Artist", column(songGroup.id).name)

        // Spenta: la gemella se ne va, le celle di qua restano.
        repository.updateRelationColumn(column(songGroup.id), twoWayName = null)
        assertNull(twinOf(songGroup))
        assertNull(db.databaseDao().getColumnById(twin.id))
        assertEquals(opal.id, cell(echo.id, songGroup.id))
    }

    @Test
    fun deletingARelationTakesItsTwin() = runBlocking<Unit> {
        repository.addRelationColumn(songGroup, twoWayName = "Songs")
        val twin = twinOf(songGroup)!!
        repository.deleteColumnWithTwin(column(songGroup.id))
        assertNull(db.databaseDao().getColumnById(songGroup.id))
        assertNull(db.databaseDao().getColumnById(twin.id))
    }

    @Test
    fun aDuplicatedRowIsLinkedFromTheOtherSideToo() = runBlocking<Unit> {
        repository.addRelationColumn(songGroup, twoWayName = "Songs")
        repository.setRelation(echo.id, column(songGroup.id), opal.id)
        val rowPage = pages.ensureRowPage(echo.id)!!
        pages.duplicatePage(rowPage, DuplicateTarget.NextToOriginal, "copy") { it }!!
        val copy = db.databaseDao().getRowsForPageOnce(songs.id).single { it.title == "Echo (copy)" }
        assertEquals(opal.id, cell(copy.id, songGroup.id))
        assertEquals(listOf(echo.id, copy.id), relationIds(cell(opal.id, twinOf(songGroup)!!.id)))
    }

    @Test
    fun aCopiedDatabaseLinksItsOwnCopiedRows() = runBlocking<Unit> {
        // "Next single": le canzoni fra di loro, nei due sensi ("Previous single").
        val next = DatabaseColumnEntity(
            pageId = songs.id, name = "Next single", type = ColumnType.RELATION,
            optionsJson = encodeRelationConfig(RelationConfig(database = songs.id))
        )
        repository.addRelationColumn(next, twoWayName = "Previous single")
        repository.addRelationColumn(songGroup, twoWayName = "Songs")
        repository.setRelation(echo.id, column(next.id), starlight.id)
        repository.setRelation(echo.id, column(songGroup.id), opal.id)
        // Il database sta in una pagina: la copia gli nasce accanto.
        val home = PageEntity(title = "Home")
        pages.createPage(home)
        db.blockDao().insertAll(
            listOf(BlockEntity(pageId = home.id, type = BlockType.DATABASE_LINK, linkedPageId = songs.id, orderIndex = 0))
        )

        val copyId = pages.duplicatePage(songs.id, DuplicateTarget.NextToOriginal, "copy") { it }!!
        val columns = db.databaseDao().getColumnsForPageOnce(copyId)
        val rows = db.databaseDao().getRowsForPageOnce(copyId)
        val copiedNext = columns.single { it.name == "Next single" }
        val copiedPrevious = columns.single { it.name == "Previous single" }
        val copiedGroup = columns.single { it.name == "Group" }
        val copiedEcho = rows.single { it.title == "Echo" }
        val copiedStarlight = rows.single { it.title == "Starlight" }

        // Fra le righe della copia, con la gemella della copia.
        assertEquals(RelationConfig(database = copyId, reverse = copiedPrevious.id), copiedNext.relationConfig())
        assertEquals(copiedStarlight.id, cell(copiedEcho.id, copiedNext.id))
        assertEquals(copiedEcho.id, cell(copiedStarlight.id, copiedPrevious.id))
        // Verso i gruppi resta collegata, ma in un senso solo.
        assertEquals(RelationConfig(database = groups.id), copiedGroup.relationConfig())
        assertEquals(opal.id, cell(copiedEcho.id, copiedGroup.id))
        assertEquals(echo.id, cell(opal.id, twinOf(songGroup)!!.id))
    }

    /** Le vittorie: la canzone (una Relation) e l'artista (un Rollup del gruppo della canzone). */
    private suspend fun winsWithArtist(): Triple<DatabaseColumnEntity, DatabaseColumnEntity, DatabaseColumnEntity> {
        repository.addRelationColumn(songGroup, twoWayName = null)
        repository.setRelation(echo.id, column(songGroup.id), opal.id)
        repository.setRelation(starlight.id, column(songGroup.id), amber.id)
        val song = DatabaseColumnEntity(
            pageId = wins.id, name = "Song", type = ColumnType.RELATION, orderIndex = 0,
            optionsJson = encodeRelationConfig(RelationConfig(database = songs.id))
        )
        val artist = DatabaseColumnEntity(
            pageId = wins.id, name = "Artist", type = ColumnType.ROLLUP, orderIndex = 1,
            optionsJson = encodeRollupConfig(RollupConfig(relation = song.id, property = songGroup.id))
        )
        val count = DatabaseColumnEntity(
            pageId = wins.id, name = "Songs", type = ColumnType.ROLLUP, orderIndex = 2,
            optionsJson = encodeRollupConfig(RollupConfig(relation = song.id, property = SORT_BY_NAME, calc = RollupCalc.COUNT_ALL))
        )
        repository.addRelationColumn(song, twoWayName = null)
        repository.addColumn(artist)
        repository.addColumn(count)
        return Triple(song, artist, count)
    }

    @Test
    fun theRollupReadsTwoStepsAwayAndFollowsTheChanges() = runBlocking<Unit> {
        val (song, artist, _) = winsWithArtist()
        viewModel.load(wins.id)
        waitFor("le righe") { viewModel.tableState.value.rows.size == 2 }
        val row = viewModel.tableState.value.rows.single { it.id == chartC.id }
        viewModel.setCellValue(row, viewModel.tableState.value.columns.single { it.id == song.id }, starlight.id)
        waitFor("l'artista") { viewModel.tableState.value.cellValues[chartC.id to artist.id] == "amber" }
        // Starlight passa a Opal, in un altro database: il Rollup se ne accorge.
        repository.setRelation(starlight.id, column(songGroup.id), opal.id)
        waitFor("l'artista nuovo") { viewModel.tableState.value.cellValues[chartC.id to artist.id] == "Opal" }
        // Rinominato il gruppo, anche il nome.
        db.databaseDao().updateRow(opal.copy(title = "Opal (2)"))
        waitFor("il nome nuovo") { viewModel.tableState.value.cellValues[chartC.id to artist.id] == "Opal (2)" }
    }

    @Test
    fun rowsSortByTheLinkedNamesAndByTheRollupNumbers() = runBlocking<Unit> {
        val (song, _, count) = winsWithArtist()
        repository.setRelation(chartC.id, column(song.id), starlight.id)
        repository.setRelation(chartA.id, column(song.id), "${echo.id}|${starlight.id}")
        viewModel.load(wins.id)
        waitFor("i conti") { viewModel.tableState.value.cellValues[chartA.id to count.id] == "2" }
        // "Echo, Starlight" prima di "Starlight".
        viewModel.setSort(song.id, descending = false)
        waitFor("per canzone") { viewModel.tableState.value.rows.map { it.title } == listOf("Chart A", "Chart C") }
        // 1 prima di 2.
        viewModel.setSort(count.id, descending = false)
        waitFor("per numero") { viewModel.tableState.value.rows.map { it.title } == listOf("Chart C", "Chart A") }
    }

    @Test
    fun theSearchFindsTheLinkedNamesAndTheRollups() = runBlocking<Unit> {
        val (song, _, _) = winsWithArtist()
        repository.setRelation(chartC.id, column(song.id), starlight.id)
        repository.setRelation(chartA.id, column(song.id), echo.id)
        viewModel.load(wins.id)
        waitFor("le righe") { viewModel.tableState.value.rows.size == 2 }
        viewModel.setSearchQuery("starlight")
        waitFor("la canzone") { viewModel.tableState.value.rows.map { it.title } == listOf("Chart C") }
        // "Opal" è scritto solo nel Rollup dell'artista.
        viewModel.setSearchQuery("opal")
        waitFor("il gruppo") { viewModel.tableState.value.rows.map { it.title } == listOf("Chart A") }
    }

    @Test
    fun fromTheScreenATwoWayRelationIsBornAndChanged() = runBlocking<Unit> {
        viewModel.load(songs.id)
        waitFor("le righe") { viewModel.tableState.value.rows.size == 2 }
        viewModel.addColumn("Group", ColumnType.RELATION, encodeRelationConfig(RelationConfig(database = groups.id)), twoWayName = "Songs")
        waitFor("la colonna") { viewModel.tableState.value.columns.any { it.type == ColumnType.RELATION } }
        val group = viewModel.tableState.value.columns.single { it.type == ColumnType.RELATION }
        val twinId = group.relationConfig()!!.reverse!!
        assertEquals("Songs", db.databaseDao().getColumnById(twinId)!!.name)

        val row = viewModel.tableState.value.rows.single { it.id == echo.id }
        viewModel.setCellValue(row, group, opal.id)
        waitFor("la gemella") { runBlocking { cell(opal.id, twinId) } == echo.id }
        // I nomi delle righe collegate arrivano alla schermata.
        waitFor("i gruppi") { viewModel.related.value[groups.id]?.rows?.map { it.title } == listOf("Opal", "amber") }

        viewModel.updateRelationColumn(group.id, "Group", group.optionsJson, twoWayName = null)
        waitFor("senza gemella") { runBlocking { db.databaseDao().getColumnById(twinId) } == null }
        assertTrue(viewModel.tableState.value.columns.none { it.id == twinId })
    }
}
