package com.gabriele.notionlocal.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.widgets.MAX_SPORT_COMPETITIONS
import com.gabriele.notionlocal.data.widgets.MatchDetails
import com.gabriele.notionlocal.data.widgets.parseMatchSummary
import com.gabriele.notionlocal.data.widgets.SPORT_CATALOG
import com.gabriele.notionlocal.data.widgets.Sport
import com.gabriele.notionlocal.data.widgets.SportReport
import com.gabriele.notionlocal.data.widgets.SportsWidget
import com.gabriele.notionlocal.data.widgets.SportsUpdates
import com.gabriele.notionlocal.data.widgets.SPORT_REPORT_VERSION
import com.gabriele.notionlocal.ui.screen.SportsView
import androidx.compose.ui.test.swipe
import com.gabriele.notionlocal.data.widgets.WidgetKind
import com.gabriele.notionlocal.data.widgets.WidgetStore
import com.gabriele.notionlocal.data.widgets.buildRounds
import com.gabriele.notionlocal.data.widgets.currentRound
import com.gabriele.notionlocal.data.widgets.parseScoreboard
import com.gabriele.notionlocal.data.widgets.parseStandings
import com.gabriele.notionlocal.ui.screen.TeamLogos
import com.gabriele.notionlocal.ui.screen.WidgetsSection
import com.gabriele.notionlocal.ui.theme.NotionLocalTheme
import com.gabriele.notionlocal.ui.theme.SidebarBackground
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * **Il widget dello sport** (17/10/2026): le competizioni (niente doppioni,
 * al massimo dieci), la giornata della Serie A disegnata con le partite
 * vere, e le frecce per passare all'NBA — senza rete (niente stemmi).
 * L'immagine va in `app/build/widget-screenshots/`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h2400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SportsWidgetTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var widgetId: String

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppSettings.init(context)
        WidgetStore.init(context)
        TeamLogos.enabled = false
        WidgetStore.add(WidgetKind.SPORTS)
        widgetId = WidgetStore.state.widgets.filterIsInstance<SportsWidget>().last().id
    }

    @After
    fun tearDown() {
        WidgetStore.remove(widgetId)
        TeamLogos.enabled = true
    }

    private fun sports() = WidgetStore.state.widgets.filterIsInstance<SportsWidget>().single { it.id == widgetId }

    private fun resource(name: String) = javaClass.classLoader!!.getResourceAsStream("sports/$name")!!.bufferedReader().readText()

    @Test
    fun competitionsAddMoveRemove() {
        val serieA = SPORT_CATALOG.first { it.league == "ita.1" }
        val nba = SPORT_CATALOG.first { it.league == "nba" }
        WidgetStore.addSportCompetition(widgetId, serieA.toCompetition())
        WidgetStore.addSportCompetition(widgetId, nba.toCompetition())
        // La stessa competizione due volte no.
        WidgetStore.addSportCompetition(widgetId, serieA.toCompetition())
        assertEquals(listOf("Serie A", "NBA"), sports().competitions.map { it.name })
        WidgetStore.moveSportCompetition(widgetId, sports().competitions.last().id, -1)
        assertEquals(listOf("NBA", "Serie A"), sports().competitions.map { it.name })
        WidgetStore.removeSportCompetition(widgetId, sports().competitions.first().id)
        assertEquals(listOf("Serie A"), sports().competitions.map { it.name })
        SPORT_CATALOG.forEach { WidgetStore.addSportCompetition(widgetId, it.toCompetition()) }
        assertEquals(MAX_SPORT_COMPETITIONS, sports().competitions.size)
    }

    /**
     * **I giorni** (08/12/2026, chiesto dall'utente): il widget parte da oggi, con le competizioni che giocano e le
     * loro partite; il nome di una competizione la apre sulla giornata di quel giorno, con l'anno sotto il nome, le
     * frecce per le altre e quella che torna ai giorni.
     */
    @Test
    fun theDaysAndThenSerieAWithItsArrows() {
        WidgetStore.addSportCompetition(widgetId, SPORT_CATALOG.first { it.league == "ita.1" }.toCompetition())
        WidgetStore.addSportCompetition(widgetId, SPORT_CATALOG.first { it.league == "nba" }.toCompetition())
        val (serieA, nba) = sports().competitions
        val now = System.currentTimeMillis()
        val serieABoard = parseScoreboard(resource("seriea_scoreboard.json"), Sport.SOCCER)!!
        val serieARounds = buildRounds(serieABoard, Sport.SOCCER)
        WidgetStore.setSportReport(
            widgetId,
            serieA.id,
            SportReport(
                fetchedAt = now,
                matches = serieABoard.matches,
                standings = parseStandings(resource("soccer_ita_1_standings.json"), Sport.SOCCER),
                standingsFetchedAt = now,
                rounds = serieARounds,
                roundsFetchedAt = now,
                round = currentRound(serieARounds, LocalDate.of(2026, 10, 17)),
                season = serieABoard.season,
                version = SPORT_REPORT_VERSION
            )
        )
        val nbaBoard = parseScoreboard(resource("basketball_nba_scoreboard.json"), Sport.BASKETBALL)!!
        val nbaRounds = buildRounds(nbaBoard, Sport.BASKETBALL)
        WidgetStore.setSportReport(
            widgetId,
            nba.id,
            SportReport(
                fetchedAt = now,
                matches = nbaBoard.matches,
                rounds = nbaRounds,
                roundsFetchedAt = now,
                round = currentRound(nbaRounds, LocalDate.of(2026, 10, 16)),
                version = SPORT_REPORT_VERSION
            )
        )
        WidgetStore.state.widgets.filter { it.id != widgetId }.forEach { WidgetStore.remove(it.id) }
        // Sabato 17 ottobre 2026, a mezzogiorno: il giorno delle partite salvate della Serie A.
        val saturday = LocalDate.of(2026, 10, 17).atTime(12, 0).atZone(AppSettings.zoneId).toInstant().toEpochMilli()

        compose.setContent {
            NotionLocalTheme {
                // Ferma: niente rete nel test.
                Column(modifier = Modifier.width(300.dp).background(SidebarBackground)) {
                    SportsView(sports(), active = false, now = saturday, managing = false, onManagingChange = {})
                }
            }
        }
        compose.waitForIdle()
        fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        // Oggi, la Serie A con la bandiera e le sue partite.
        assertTrue(shows("Today · Sat 17 Oct"))
        assertTrue(shows("Serie A"))
        assertTrue(shows("🇮🇹"))
        assertTrue(shows("Venezia"))
        assertTrue(shows("Genoa"))
        saveScreenshot("sports_days.png")
        // Il giorno prima: le partite dell'NBA della sera (giorno americano), e niente Serie A.
        compose.onNodeWithText("Today · Sat 17 Oct").performTouchInput { swipe(Offset(left + 20f, centerY), Offset(right - 20f, centerY), 300) }
        compose.waitForIdle()
        assertTrue(shows("Fri 16 Oct"))
        assertTrue(shows("Magic"))
        assertTrue(compose.onAllNodesWithText("Venezia").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Fri 16 Oct").performTouchInput { swipe(Offset(right - 20f, centerY), Offset(left + 20f, centerY), 300) }
        compose.waitForIdle()

        // Il nome apre la Serie A sulla giornata di sabato.
        compose.onNodeWithText("Serie A").performClick()
        compose.waitForIdle()
        assertTrue(shows("Matchday 7 · Fri 16 – Mon 19 Oct"))
        assertTrue(shows("Venezia"))
        // La prima: la freccia a sinistra è grigia. L'anno sotto il nome.
        compose.onNodeWithContentDescription("Previous competition").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Next competition").assertIsEnabled()
        val name = compose.onNodeWithText("Serie A", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val year = compose.onNodeWithText("2026-2027", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("l'anno sotto il nome: $name, $year", year.top >= name.bottom - 1f)
        saveScreenshot("sports.png")
        // Un tocco sul nome: le stagioni fra cui scegliere.
        compose.onNodeWithText("Serie A").performClick()
        compose.waitForIdle()
        assertTrue(shows("Season"))
        assertTrue(shows("current"))
        assertTrue(shows("2025-2026"))
        assertTrue(shows("2017-2018"))
        // Si torna alla stagione in corso (e la finestra si chiude).
        compose.onNodeWithText("current").performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("2017-2018").fetchSemanticsNodes().isEmpty())

        // A destra c'è l'NBA, l'ultima: sabato non gioca, quindi la sua giornata di adesso. Ora è grigia la freccia a destra.
        compose.onNodeWithContentDescription("Next competition").performClick()
        compose.waitForIdle()
        assertTrue(shows("NBA"))
        assertTrue(shows("Fri 16 Oct"))
        assertTrue(shows("Magic"))
        compose.onNodeWithContentDescription("Previous competition").assertIsEnabled()
        compose.onNodeWithContentDescription("Next competition").assertIsNotEnabled()

        // La freccia indietro torna ai giorni.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        assertTrue(shows("Today · Sat 17 Oct"))
    }

    @Test
    fun logoAddresses() {
        val juventus = "https://a.espncdn.com/i/teamlogos/soccer/500/111.png"
        // Lo stemma per i fondi scuri, piccolo; le bandiere restano come sono.
        assertEquals("https://a.espncdn.com/i/teamlogos/soccer/500-dark/111.png", TeamLogos.darkUrl(juventus))
        assertEquals("https://a.espncdn.com/combiner/i?img=/i/teamlogos/soccer/500/111.png&w=64&h=64", TeamLogos.smallUrl(juventus))
        val italy = "https://a.espncdn.com/i/teamlogos/countries/500/ita.png"
        assertEquals(italy, TeamLogos.darkUrl(italy))
        assertEquals("https://example.com/a.png", TeamLogos.smallUrl("https://example.com/a.png"))
    }

    @Test
    fun aMatchLikeSofascore() {
        WidgetStore.addSportCompetition(widgetId, SPORT_CATALOG.first { it.league == "ita.1" }.toCompetition())
        val serieA = sports().competitions.single()
        val now = System.currentTimeMillis()
        val board = parseScoreboard(resource("seriea_scoreboard.json"), Sport.SOCCER)!!
        val rounds = buildRounds(board, Sport.SOCCER)
        WidgetStore.setSportReport(
            widgetId,
            serieA.id,
            SportReport(fetchedAt = now, matches = board.matches, rounds = rounds, roundsFetchedAt = now, round = currentRound(rounds, LocalDate.of(2026, 10, 17)))
        )
        WidgetStore.state.widgets.filter { it.id != widgetId }.forEach { WidgetStore.remove(it.id) }
        // Senza rete: la cronaca di Frosinone-Sassuolo, data alla prima partita della giornata.
        MatchDetails.preload(board.matches.first().id, parseMatchSummary(resource("summary_frosinone_sassuolo.json"), Sport.SOCCER)!!)
        // La Serie A aperta: i giorni partono da oggi, e le partite salvate sono di ottobre.
        SportsUpdates.open(sports(), serieA, null)

        compose.setContent {
            NotionLocalTheme {
                Column(modifier = Modifier.width(300.dp).background(SidebarBackground)) { WidgetsSection(active = false) }
            }
        }
        compose.waitForIdle()
        // Un tocco sulla partita la apre.
        compose.onNodeWithText("Venezia").performClick()
        compose.waitForIdle()
        fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        assertTrue(shows("Events"))
        assertTrue(shows("FT 4 - 2"))
        assertTrue(shows("HT 3 - 2"))
        assertTrue(shows("Additional time 4"))
        assertTrue(shows("Assist: D. Bakola"))
        assertTrue(shows("Goal cancelled"))
        assertTrue(shows("Foul"))
        // Le statistiche.
        compose.onNodeWithText("Statistics").performClick()
        compose.waitForIdle()
        assertTrue(shows("Ball possession"))
        assertTrue(shows("42%"))
        assertTrue(shows("246 (74%)"))
    }

    @Test
    fun standingsWithTheZonesLikeSofascore() {
        WidgetStore.addSportCompetition(widgetId, SPORT_CATALOG.first { it.league == "ita.1" }.toCompetition())
        val serieA = sports().competitions.single()
        val now = System.currentTimeMillis()
        val board = parseScoreboard(resource("seriea_scoreboard.json"), Sport.SOCCER)!!
        val rounds = buildRounds(board, Sport.SOCCER)
        // Le zone che ESPN dava alla Serie A il 26/10/2026: 1-4, 5-6, 7 e 18-20.
        val table = parseStandings(resource("soccer_ita_1_standings.json"), Sport.SOCCER).single()
        val zones = table.rows.mapIndexed { i, row ->
            when (i + 1) {
                in 1..4 -> row.copy(zone = "Champions League", zoneColor = "#81D6AC")
                5, 6 -> row.copy(zone = "Europa League", zoneColor = "#B2BFD0")
                7 -> row.copy(zone = "Conference League qualifying", zoneColor = "#B2BFD0")
                in 18..20 -> row.copy(zone = "Relegated", zoneColor = "#FF7F84")
                else -> row
            }
        }
        WidgetStore.setSportReport(
            widgetId,
            serieA.id,
            SportReport(
                fetchedAt = now,
                matches = board.matches,
                standings = listOf(table.copy(rows = zones)),
                standingsFetchedAt = now,
                rounds = rounds,
                roundsFetchedAt = now,
                round = currentRound(rounds, LocalDate.of(2026, 10, 17))
            )
        )
        WidgetStore.state.widgets.filter { it.id != widgetId }.forEach { WidgetStore.remove(it.id) }
        SportsUpdates.open(sports(), serieA, null)

        compose.setContent {
            NotionLocalTheme {
                Column(modifier = Modifier.width(300.dp).background(SidebarBackground)) { WidgetsSection(active = false) }
            }
        }
        compose.waitForIdle()
        // Un tocco sulla giornata, e la classifica.
        // In cima alla giornata, sul titolo: al centro ci sono le partite.
        compose.onNodeWithText("Matchday 7 · Fri 16 – Mon 19 Oct").performTouchInput { click(Offset(centerX, 10f)) }
        compose.waitForIdle()
        compose.onNodeWithText("Standings").performClick()
        compose.waitForIdle()
        // Gol fatti e subiti prima della differenza reti (08/12/2026, chiesto dall'utente).
        assertTrue(compose.onAllNodesWithText("GF").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("GA").fetchSemanticsNodes().isNotEmpty())
        fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size
        // Il nome di ogni zona una volta sola, sopra la sua prima squadra.
        assertEquals(1, count("Champions League"))
        assertEquals(1, count("Europa League"))
        assertEquals(1, count("Conference League Qualification"))
        // La classifica è l'unica lista della finestra: in fondo, la retrocessione.
        // La finestra dal basso è un popup fino a material3 1.3, un dialog dalla 1.4.
        compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(isPopup() or isDialog())).performScrollToNode(hasText("Relegation"))
        compose.waitForIdle()
        assertEquals(1, count("Relegation"))
        assertEquals(0, count("Relegated"))
    }

    private fun saveScreenshot(name: String) = saveScreenshot(name, 900)

    private fun saveScreenshot(name: String, height: Int) {
        val root = compose.activity.window.decorView.rootView as android.view.ViewGroup
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        val dir = File("build/widget-screenshots").apply { mkdirs() }
        val crop = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, minOf(bitmap.height, height))
        File(dir, name).outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
