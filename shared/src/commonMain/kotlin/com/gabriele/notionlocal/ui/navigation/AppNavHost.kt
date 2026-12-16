package com.gabriele.notionlocal.ui.navigation

import com.gabriele.notionlocal.ui.screen.LocalPeekDropBridge
import com.gabriele.notionlocal.ui.screen.PeekDropBridge
import com.gabriele.notionlocal.ui.screen.LibraryScreen
import com.gabriele.notionlocal.ui.screen.SearchJump
import com.gabriele.notionlocal.ui.screen.TasksScreen
import com.gabriele.notionlocal.ui.screen.RecentsSidebarSection
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.gabriele.notionlocal.data.settings.OpenMode
import com.gabriele.notionlocal.ui.screen.SidebarPageActions
import com.gabriele.notionlocal.platform.isPc
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.gabriele.notionlocal.ui.theme.SidebarPinCircle
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import com.gabriele.notionlocal.platform.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.gabriele.notionlocal.ui.screen.hoverScrollBar
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import com.gabriele.notionlocal.ui.screen.LocalSidebarPinned
import com.gabriele.notionlocal.ui.theme.NotionGray400
import com.gabriele.notionlocal.ui.theme.NotionGray900
import kotlin.math.roundToInt
import androidx.compose.material3.DrawerValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.platform.LocalPlatformContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import com.gabriele.notionlocal.data.entity.PageEntity
import com.gabriele.notionlocal.data.notify.NotificationTarget
import com.gabriele.notionlocal.data.settings.AnimationLevel
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.share.QuickNotes
import com.gabriele.notionlocal.ui.i18n.ShareStrings
import com.gabriele.notionlocal.ui.i18n.Strings
import com.gabriele.notionlocal.data.settings.StartupMode
import com.gabriele.notionlocal.data.settings.TrashPolicy
import com.gabriele.notionlocal.ui.screen.BackupScreen
import com.gabriele.notionlocal.ui.screen.DatabaseViewScreen
import com.gabriele.notionlocal.ui.screen.LockGate
import com.gabriele.notionlocal.ui.screen.NotebookSectionScreen
import com.gabriele.notionlocal.ui.screen.NotebookScreen
import com.gabriele.notionlocal.ui.screen.NotebookColumnsScreen
import com.gabriele.notionlocal.ui.screen.PatchNoteScreen
import com.gabriele.notionlocal.ui.screen.PatchNotesScreen
import com.gabriele.notionlocal.ui.screen.NotebooksSidebarSection
import com.gabriele.notionlocal.ui.i18n.NotebookStrings
import com.gabriele.notionlocal.viewmodel.NotebooksViewModel
import androidx.compose.runtime.produceState
import com.gabriele.notionlocal.ui.screen.FavoritesScreen
import com.gabriele.notionlocal.ui.screen.NoInsets
import com.gabriele.notionlocal.ui.screen.PageEditorScreen
import com.gabriele.notionlocal.ui.screen.ConnectionsScreen
import com.gabriele.notionlocal.ui.screen.SettingsScreen
import com.gabriele.notionlocal.ui.screen.SyncPairingDialog
import com.gabriele.notionlocal.ui.screen.syncSummary
import com.gabriele.notionlocal.data.sync.WifiSync
import com.gabriele.notionlocal.data.sync.syncSide
import com.gabriele.notionlocal.data.sync.syncWaitsForPhone
import com.gabriele.notionlocal.platform.showMessage
import com.gabriele.notionlocal.ui.screen.SearchScreen
import com.gabriele.notionlocal.ui.screen.SidebarActions
import com.gabriele.notionlocal.ui.screen.SidebarContent
import com.gabriele.notionlocal.ui.screen.WorkspaceSwitcher
import com.gabriele.notionlocal.ui.screen.StartupScreen
import com.gabriele.notionlocal.ui.screen.TemplatesScreen
import com.gabriele.notionlocal.ui.screen.TrashScreen
import com.gabriele.notionlocal.ui.screen.UpdatesScreen
import com.gabriele.notionlocal.ui.theme.SidebarBackground
import com.gabriele.notionlocal.viewmodel.SidebarViewModel
import com.gabriele.notionlocal.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshotFlow
import androidx.savedstate.read
import androidx.compose.runtime.DisposableEffect

/**
 * Grafo di navigazione dell'app. Non esiste più una schermata Home
 * separata: la rotta HOME apre semplicemente PageEditorScreen puntata
 * sulla pagina radice fissa (PageEntity.ROOT_PAGE_ID) — creata al volo
 * al primo avvio.
 *
 * **La barra laterale sta sopra a tutto**, non dentro una schermata: si
 * apre dal pulsante con le tre lineette di ogni pagina e scorre da
 * sinistra sopra quella aperta. Toccando una pagina nella barra ci si va
 * dritti, **senza passare dalle pagine che la contengono**: sotto resta
 * solo il menu principale, così "indietro" riporta lì e non a una fila di
 * pagine mai aperte davvero.
 */
@Composable
fun AppNavHost(
    factory: ViewModelFactory,
    /** Una nota al volo chiesta a questa finestra (vedi `QuickNotes`); di suo quella dei test. */
    quickNoteRequest: MutableState<Boolean> = QuickNotes.requested,
    /** Le schede di questa finestra del PC; null = quelle salvate (la finestra principale). */
    windowTabs: PcTabs? = null
) {
    if (!isPc) {
        AppTab(factory, quickNoteRequest, rememberNavController())
        return
    }
    // **Le schede del PC** (dal 12/11/2026, vedi `PcTabs`): la barra in cima,
    // e sotto la scheda attiva con la sua cronologia. Le altre tengono la loro
    // finché non le si riapre (`SaveableStateProvider`).
    val tabs = remember { windowTabs ?: PcTabs.load() }
    // Ctrl+T e Ctrl+W, come nei browser (dal 12/11/2026, vedi `AppShortcuts`), di questa finestra.
    val shortcuts = LocalShortcuts.current
    DisposableEffect(tabs, shortcuts) {
        shortcuts.newTab = { tabs.open(Routes.HOME) }
        shortcuts.closeTab = { tabs.close(tabs.activeId) }
        onDispose {
            shortcuts.newTab = null
            shortcuts.closeTab = null
        }
    }
    val holder = rememberSaveableStateHolder()
    Column(modifier = Modifier.fillMaxSize()) {
        // Con una scheda sola la barra non c'è (chiesto dall'utente il 12/11/2026): se ne apre
        // un'altra con Ctrl+T o con "Open as…" → New tab, e allora compare.
        if (tabs.tabs.size > 1) PcTabBar(tabs, factory.pageRepository)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val tab = tabs.active
            key(tab.id) {
                holder.SaveableStateProvider(tab.id) {
                    AppTab(
                        factory = factory,
                        quickNoteRequest = quickNoteRequest,
                        navController = rememberNavController(),
                        runStartup = tab.id == tabs.launchId,
                        startRoute = tab.route,
                        onRoute = { route -> tabs.updateRoute(tab.id, route) },
                        onOpenNewTab = { route -> tabs.open(route) }
                    )
                }
            }
        }
    }
}

/**
 * **Una scheda**: la barra laterale e le pagine, con la sua cronologia. Sul
 * telefono ce n'è una sola. [runStartup]: solo la prima scheda della finestra
 * fa le cose dell'avvio (cestino, pagina d'avvio); le altre si aprono su
 * [startRoute]. [onRoute] dice dove è arrivata, [onOpenNewTab] apre una pagina
 * in una scheda nuova (null = non ci sono schede).
 */
@Composable
private fun AppTab(
    factory: ViewModelFactory,
    quickNoteRequest: MutableState<Boolean>,
    navController: NavHostController,
    runStartup: Boolean = true,
    startRoute: String? = null,
    onRoute: ((String) -> Unit)? = null,
    onOpenNewTab: ((String) -> Unit)? = null
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val sidebar: SidebarViewModel = viewModel(factory = factory)
    val treeRoot by sidebar.root.collectAsStateWithLifecycle()
    val treeChildren by sidebar.children.collectAsStateWithLifecycle()
    val treeExpanded by sidebar.expanded.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val animations = AppSettings.animations
    val notebooks: NotebooksViewModel = viewModel(factory = factory)

    // La pagina aperta adesso, per evidenziarla nell'albero.
    // Il menu principale è la pagina principale del Workspace aperto (dal 24/11/2026, vedi `PageRepository.homeId`).
    val homeId = AppSettings.homePageId
    val currentPageId = when (backStackEntry?.destination?.route) {
        Routes.HOME -> homeId
        Routes.PAGE_EDITOR, Routes.DATABASE_VIEW -> backStackEntry?.arguments?.read { getStringOrNull("pageId") }
        else -> null
    }
    // La sezione di un quaderno aperta adesso, o quella della pagina aperta:
    // la barra laterale la evidenzia fra i quaderni.
    val currentSectionId by produceState<String?>(null, backStackEntry) {
        value = when (backStackEntry?.destination?.route) {
            Routes.NOTEBOOK_SECTION -> backStackEntry?.arguments?.read { getStringOrNull("sectionId") }
            Routes.PAGE_EDITOR -> currentPageId?.let { factory.pageRepository.getPage(it)?.notebookSectionId }
            else -> null
        }
    }
    val currentNotebookId = backStackEntry?.takeIf { it.destination.route == Routes.NOTEBOOK }
        ?.arguments?.read { getStringOrNull("notebookId") }

    // Sul PC la barra si può fissare accanto alla pagina (vedi `AppSettings.sidebarPinned`).
    val pinned = canPinSidebar && AppSettings.sidebarPinned

    // Fissata, la barra è sempre in vista: l'albero si rilegge quando cambiano pagine e righe
    // (aperta e chiusa, lo rilegge `openSidebar`), poco dopo l'ultima modifica.
    if (pinned) {
        val context = LocalPlatformContext.current
        LaunchedEffect(Unit) {
            AppDatabase.getInstance(context).invalidationTracker.createFlow("pages", "database_rows", "database_cells").collectLatest {
                delay(PINNED_REFRESH_DELAY_MS)
                sidebar.refresh()
            }
        }
    }

    fun openSidebar() {
        // Letta adesso, non quando è nata la pagina (bug trovato dall'utente il 23/11/2026: sganciata la barra
        // fissata, il pulsante delle pagine aperte prima teneva "fissata" e non la riapriva più).
        if (canPinSidebar && AppSettings.sidebarPinned) return
        sidebar.refresh()
        scope.launch {
            if (animations == AnimationLevel.OFF) drawerState.snapTo(DrawerValue.Open) else drawerState.open()
        }
    }

    fun closeSidebar() {
        scope.launch {
            if (animations == AnimationLevel.OFF) drawerState.snapTo(DrawerValue.Closed) else drawerState.close()
        }
    }

    /** Dritti a una pagina, con sotto solo il menu principale. */
    fun jumpTo(route: String) {
        navController.navigate(route) {
            popUpTo(Routes.HOME)
            launchSingleTop = true
        }
    }

    fun goHome() {
        navController.popBackStack(Routes.HOME, inclusive = false)
    }

    // --- Come si apre una pagina toccata (sul PC, dal 12/11/2026, vedi `PageOpener`) ---
    //
    // Un collegamento o una riga di un database: nel modo di Settings (di
    // partenza Center peek) o in quello scelto da "Open as…". Il peek è di
    // questa finestra: si chiude cambiando pagina.
    var peek by remember { mutableStateOf<PagePeek?>(null) }
    // Quanto è largo il Side peek, in percento: lo usa anche la pagina sotto, che scorre di lato.
    val sidePeekPercent = remember { mutableFloatStateOf(AppSettings.sidePeekPercent.toFloat()) }
    fun openWith(pageId: String, isDatabase: Boolean, mode: OpenMode) {
        when (mode) {
            OpenMode.SIDE_PEEK, OpenMode.CENTER_PEEK -> {
                peek = PagePeek(pageId, isDatabase, mode)
                // Aperta di lato o al centro è aperta lo stesso: va fra le recenti.
                AppSettings.recordVisit(pageId)
            }
            OpenMode.NEW_TAB -> {
                peek = null
                onOpenNewTab?.invoke(Routes.forPage(pageId, isDatabase)) ?: navController.navigate(Routes.forPage(pageId, isDatabase))
            }
            OpenMode.FULL_PAGE -> {
                peek = null
                navController.navigate(Routes.forPage(pageId, isDatabase))
            }
        }
    }
    val pageOpener: PageOpener? = if (isPc) {
        remember(navController) { PageOpener { id, isDatabase, mode -> openWith(id, isDatabase, mode ?: AppSettings.openPagesAs) } }
    } else {
        null
    }
    val peekActions = PeekActions(
        close = { peek = null },
        back = { peek = peek?.back() },
        changeMode = { mode ->
            peek?.let { open ->
                // Da un peek all'altro la cronologia resta; a pagina intera o in una scheda si apre e basta.
                if (mode == OpenMode.SIDE_PEEK || mode == OpenMode.CENTER_PEEK) peek = open.copy(mode = mode) else openWith(open.pageId, open.isDatabase, mode)
            }
        },
        replace = { id, isDatabase -> peek = peek?.replacedBy(id, isDatabase) },
        openSearch = {
            peek = null
            navController.navigate(Routes.SEARCH)
        },
        openUpdates = { id ->
            peek = null
            navController.navigate(Routes.updates(id))
        },
        openOutside = { id, isDatabase, mode -> openWith(id, isDatabase, mode) }
    )
    // Cambiata la pagina sotto, il peek se ne va.
    LaunchedEffect(backStackEntry?.id) { peek = null }

    // --- All'avvio: pulizia del cestino e pagina da cui partire ---
    //
    // Una volta sola per avvio vero: il flag sopravvive a una rotazione o a
    // un cambio di tema di sistema, che ricreano tutto questo da capo — e
    // senza, ogni volta si ricomincerebbe dalla pagina d'avvio.
    var startupHandled by rememberSaveable { mutableStateOf(false) }
    // Letta subito, prima che il registro dell'ultima pagina la sovrascriva
    // col menu principale da cui si parte.
    val lastRouteAtLaunch = remember { AppSettings.lastVisitedRoute }
    // Aperta toccando una notifica: si va lì, non alla pagina d'avvio.
    val launchedFromNotification = remember { NotificationTarget.pending.value != null }
    // Aperta per una nota al volo: si va lì, non alla pagina d'avvio.
    val launchedForQuickNote = remember { quickNoteRequest.value }
    LaunchedEffect(Unit) {
        if (startupHandled) return@LaunchedEffect
        startupHandled = true
        // Un Workspace che non c'è più (cancellato dall'altro dispositivo): si torna a quello di sempre.
        factory.pageRepository.validHomeId()
        // Le pagine ci sono solo dal primo disegno della finestra: una finestra appena staccata arrivava
        // prima e si chiudeva con "Navigation graph has not been set" (trovato dall'utente il 24/11/2026).
        navController.currentBackStackEntryFlow.first()
        val repository = factory.pageRepository
        // Una scheda che non è la prima: la sua pagina, se c'è ancora, e niente avvio.
        if (!runStartup) {
            val route = startRoute?.takeIf { it != Routes.HOME } ?: return@LaunchedEffect
            val pageId = Routes.pageIdOf(route)
            val alive = pageId == null || repository.getPage(pageId)?.takeIf { it.trashedAt == null } != null
            // Dal thread dello schermo: dopo il database non ci si torna per forza (vedi la nota al volo).
            if (alive) withContext(Dispatchers.Main.immediate) { navController.navigate(route) }
            return@LaunchedEffect
        }
        repository.purgeTrash(
            emptyAll = AppSettings.trashPolicy == TrashPolicy.EMPTY_AUTOMATICALLY,
            retentionDays = AppSettings.TRASH_RETENTION_DAYS
        ).forEach { factory.imageStore.delete(it) }
        // Dopo la pulizia, così non se ne vanno subito: le pagine rimaste da
        // righe cancellate vanno nel cestino (vedi `tidyOrphanRowPages`).
        repository.tidyOrphanRowPages()

        if (launchedFromNotification || launchedForQuickNote) return@LaunchedEffect
        val targetId = when (AppSettings.startupMode) {
            StartupMode.HOME -> null
            StartupMode.LAST_VISITED -> lastRouteAtLaunch?.let { Routes.pageIdOf(it) }
            StartupMode.SPECIFIC_PAGE -> AppSettings.startupPageId
        }
        // Solo se la pagina c'è ancora e non sta nel cestino: altrimenti si
        // resta sul menu principale, che è meglio di una pagina vuota.
        val target = targetId
            ?.takeIf { it != PageEntity.ROOT_PAGE_ID && it != AppSettings.homePageId }
            ?.let { repository.getPage(it) }
            ?.takeIf { it.trashedAt == null }
        if (target != null) navController.navigate(Routes.forPage(target.id, target.isDatabase))
    }

    // --- Toccata una notifica: la sua pagina ---
    //
    // Quella della riga di database per una data, quella con la riga
    // "/notification" per un promemoria. Una riga di un database semplice,
    // che non ha una pagina, apre il database con la sua scheda (dal
    // 30/09/2026, vedi `NotificationTarget.rowToShow`); una pagina sparita o
    // nel cestino non apre niente.
    val openRequest by NotificationTarget.pending
    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        NotificationTarget.pending.value = null
        val repository = factory.pageRepository
        suspend fun routeOf(pageId: String): String? = when (pageId) {
            AppSettings.homePageId -> Routes.HOME
            else -> repository.getPage(pageId)?.takeIf { it.trashedAt == null }?.let { Routes.forPage(it.id, it.isDatabase) }
        }
        val rowPage = request.rowId?.let { rowId -> repository.ensureRowPage(rowId)?.let(Routes::pageEditor) }
        if (rowPage == null && request.rowId != null) NotificationTarget.rowToShow.value = request.rowId
        val route = rowPage
            ?: request.databaseId?.let { routeOf(it) }
            ?: request.pageId?.let { routeOf(it) }
            ?: return@LaunchedEffect
        closeSidebar()
        if (route == Routes.HOME) goHome() else jumpTo(route)
    }

    // --- Una nota al volo (dal 02/11/2026, vedi `QuickNotes`) ---
    //
    // Dal tasto delle impostazioni rapide, dal widget o dalla scorciatoia
    // dell'icona: una pagina nuova nella pagina di "Save to" (Inbox se non se
    // ne è scelta una), e dentro, col cursore sulla prima riga. Lasciata,
    // vuota se ne va e senza titolo prende la prima riga.
    // Ascoltata e non usata come chiave: rimettendola a "falso" un effetto con
    // la richiesta per chiave ripartiva da capo, e si fermava dopo aver creato
    // la nota ma prima di entrarci (provato sul telefono il 02/11/2026).
    LaunchedEffect(quickNoteRequest) {
        snapshotFlow { quickNoteRequest.value }.collect { requested ->
            if (!requested) return@collect
            quickNoteRequest.value = false
            val repository = factory.pageRepository
            val chosen = AppSettings.sharePageId
            // Il database su IO; lo stato e la navigazione dal thread dello schermo,
            // dove dopo il database non si torna per forza (vedi `ShareSheet`).
            withContext(Dispatchers.Main.immediate) {
                val (destination, note) = withContext(Dispatchers.IO) {
                    val destination = repository.inboxPageId(chosen, ShareStrings.inbox)
                    destination to repository.createQuickNote(destination)
                }
                AppSettings.sharePageId = destination
                QuickNotes.created(note.first, note.second)
                closeSidebar()
                jumpTo(Routes.pageEditor(note.first))
            }
        }
    }
    LaunchedEffect(navController) {
        navController.currentBackStack.collect { stack ->
            val open = stack.mapNotNullTo(HashSet()) { it.arguments?.read { getStringOrNull("pageId") } }
            for (pageId in QuickNotes.leftBehind(open)) {
                // Dopo un attimo: le ultime lettere scritte devono arrivare.
                scope.launch {
                    delay(QUICK_NOTE_SETTLE_MS)
                    runCatching { factory.pageRepository.finishQuickNote(pageId) }
                        .getOrNull()?.forEach { factory.imageStore.delete(it) }
                }
            }
        }
    }

    // Toccata la notifica di un timer che corre (dal 30/09/2026, vedi
    // `TimerNotifications`): la barra laterale, dove sta il suo widget.
    val openWidgets by NotificationTarget.openWidgets
    LaunchedEffect(openWidgets) {
        if (!openWidgets) return@LaunchedEffect
        NotificationTarget.openWidgets.value = false
        openSidebar()
    }

    // Toccato il promemoria dei backup (dal 28/10/2026): la pagina Backup.
    val openBackup by NotificationTarget.openBackup
    LaunchedEffect(openBackup) {
        if (!openBackup) return@LaunchedEffect
        NotificationTarget.openBackup.value = false
        navController.navigate(Routes.BACKUP) { launchSingleTop = true }
    }

    // L'ultima pagina aperta, per la finestra di avvio "Last visited page".
    LaunchedEffect(navController) {
        navController.currentBackStackEntryFlow.collect { entry ->
            val id = entry.arguments?.read { getStringOrNull("pageId") }
            when (entry.destination.route) {
                Routes.HOME -> AppSettings.lastVisitedRoute = Routes.HOME
                Routes.PAGE_EDITOR -> id?.let { AppSettings.lastVisitedRoute = Routes.pageEditor(it) }
                Routes.DATABASE_VIEW -> id?.let { AppSettings.lastVisitedRoute = Routes.databaseView(it) }
            }
            // Le pagine aperte, per "Recents" (dal 13/11/2026): anche quella principale, che è il menu principale.
            when (entry.destination.route) {
                Routes.HOME -> AppSettings.recordVisit(AppSettings.homePageId)
                Routes.PAGE_EDITOR, Routes.DATABASE_VIEW -> id?.let { AppSettings.recordVisit(it) }
            }
            // La scheda (sul PC) ricorda dove è arrivata: pagine e schermate senza argomenti.
            val route = when (val template = entry.destination.route) {
                Routes.PAGE_EDITOR -> id?.let(Routes::pageEditor)
                Routes.DATABASE_VIEW -> id?.let(Routes::databaseView)
                null -> null
                else -> template.takeIf { '{' !in it }
            }
            if (route != null) onRoute?.invoke(route)
        }
    }

    // **La barra riaperta da Android.** Se l'app viene chiusa con la barra
    // aperta, riaprendola la barra torna aperta da sola, senza passare da
    // `openSidebar`: l'albero delle pagine non veniva letto, e sotto
    // "Pages" non c'era niente. Visto sul telefono il 25/09/2026, provando
    // le notifiche ad app chiusa.
    LaunchedEffect(Unit) {
        if (drawerState.isOpen) sidebar.refresh()
    }

    // **"Indietro" con la barra aperta la chiude, e basta** (dal 24/11/2026, trovato dall'utente sul
    // telefono: toccando il bordo destro, cioè col gesto "indietro", dietro la barra si apriva la pagina di
    // prima). Vince l'ultimo gestore registrato: registrato all'avvio, questo perdeva contro quello della
    // navigazione fra le pagine. Nasce quando la barra comincia ad aprirsi, così è sempre l'ultimo.
    if (drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) {
        BackHandler { closeSidebar() }
    }

    // Il codice della sincronizzazione Wi‑Fi, sopra qualunque schermata (vedi `SyncPrompts`).
    SyncPairingDialog()

    // Sul telefono, con un PC abbinato: il tasto "Sincronizza col telefono" del PC fa partire la
    // sincronizzazione anche da qui (vedi `WifiSync.listenForPc`), e com'è andata compare in basso.
    val syncContext = LocalPlatformContext.current
    LaunchedEffect(Unit) {
        if (syncWaitsForPhone) return@LaunchedEffect
        WifiSync.onPcRequestDone = { status ->
            if (status is WifiSync.Status.Done) scope.launch(Dispatchers.Main) { showMessage(syncContext, syncSummary(status.result), long = true) }
        }
        // Partita da sola aprendo PageFlow (dal 01/12/2026): la scritta solo se è arrivato qualcosa dal PC.
        WifiSync.onAutoDone = { status ->
            val result = (status as? WifiSync.Status.Done)?.result
            if (result != null && (result.received > 0 || result.trashedHere > 0 || result.conflicts > 0 || result.filesReceived > 0)) {
                scope.launch(Dispatchers.Main) { showMessage(syncContext, syncSummary(result), long = true) }
            }
        }
        withContext(Dispatchers.IO) {
            val side = syncSide(syncContext)
            if (side.store.load().peers.isNotEmpty()) WifiSync.listenForPc(side)
        }
    }

    // Ctrl+F sul PC (vedi `AppShortcuts`): la ricerca, come dalla barra laterale.
    val shortcuts = LocalShortcuts.current
    DisposableEffect(navController, shortcuts) {
        shortcuts.openSearch = { closeSidebar(); navController.navigate(Routes.SEARCH) { launchSingleTop = true } }
        // Ctrl+N: una pagina nuova in fondo a quella aperta (o al menu principale), e dentro col
        // cursore, come la nota al volo: lasciata vuota se ne va, senza titolo prende la prima riga.
        shortcuts.newPage = {
            val open = navController.currentBackStackEntry?.takeIf { it.destination.route == Routes.PAGE_EDITOR }
                ?.arguments?.read { getStringOrNull("pageId") }
            scope.launch(Dispatchers.Main.immediate) {
                val note = withContext(Dispatchers.IO) { factory.pageRepository.createQuickNote(open ?: AppSettings.homePageId) }
                QuickNotes.created(note.first, note.second)
                closeSidebar()
                navController.navigate(Routes.pageEditor(note.first))
            }
        }
        onDispose {
            shortcuts.openSearch = null
            shortcuts.newPage = null
        }
    }

    // **Un altro Workspace** (dal 24/11/2026): il suo menu principale e il suo albero; il peek si chiude.
    fun switchWorkspace(id: String) {
        AppSettings.currentWorkspaceId = id.takeIf { it != PageEntity.ROOT_PAGE_ID }
        // Il menu principale di sotto resta lo stesso nella cronologia: la visita la si segna qui.
        AppSettings.recordVisit(id)
        peek = null
        closeSidebar()
        goHome()
        sidebar.refresh()
    }

    val actions = SidebarActions(
        onMainMenu = { closeSidebar(); goHome() },
        onFavorites = { closeSidebar(); navController.navigate(Routes.FAVORITES) { launchSingleTop = true } },
        onOpenNode = { node ->
            closeSidebar()
            val pageId = node.pageId
            val rowId = node.rowId
            when {
                pageId == AppSettings.homePageId -> goHome()
                pageId != null -> jumpTo(Routes.forPage(pageId, node.isDatabase))
                rowId != null -> sidebar.openRow(rowId) { id -> jumpTo(Routes.pageEditor(id)) }
            }
        },
        onToggleNode = { sidebar.toggle(it) },
        onSearch = { closeSidebar(); navController.navigate(Routes.SEARCH) { launchSingleTop = true } },
        onTasks = { closeSidebar(); navController.navigate(Routes.TASKS) { launchSingleTop = true } },
        onTemplates = { closeSidebar(); navController.navigate(Routes.TEMPLATES) { launchSingleTop = true } },
        onTrash = { closeSidebar(); navController.navigate(Routes.TRASH) { launchSingleTop = true } },
        onSettings = { closeSidebar(); navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
        onBackup = { closeSidebar(); navController.navigate(Routes.BACKUP) { launchSingleTop = true } },
        onConnections = { closeSidebar(); navController.navigate(Routes.CONNECTIONS) { launchSingleTop = true } },
        // Sul PC "⋯" e "+" accanto alle pagine dell'albero (vedi `SidebarPageActions`).
        pageActions = if (isPc) SidebarPageActions(
            addInside = { parentId ->
                scope.launch(Dispatchers.Main.immediate) {
                    val note = withContext(Dispatchers.IO) { factory.pageRepository.createQuickNote(parentId) }
                    QuickNotes.created(note.first, note.second)
                    closeSidebar()
                    navController.navigate(Routes.pageEditor(note.first))
                }
            },
            isFavorite = { id -> withContext(Dispatchers.IO) { factory.pageRepository.getPage(id)?.isFavorite == true } },
            setFavorite = { id, favorite -> scope.launch(Dispatchers.IO) { factory.pageRepository.setFavorite(id, favorite) } },
            rename = { id, title -> scope.launch(Dispatchers.IO) { factory.pageRepository.renamePage(id, title) } },
            moveToTrash = { id ->
                scope.launch {
                    withContext(Dispatchers.IO) { factory.pageRepository.moveToTrash(id) }
                    // Era aperta: si torna al menu principale, come buttandola dal suo menu.
                    if (id == currentPageId) goHome()
                }
            }
        ) else null
    )

    // Il pulsante in cima alla barra, sul PC: fissarla accanto alla pagina, o richiuderla.
    val pinButton: @Composable () -> Unit = {
        if (canPinSidebar) {
            SidebarPinButton(pinned = pinned) {
                if (pinned) {
                    AppSettings.sidebarPinned = false
                } else {
                    // Prima si chiude il cassetto, poi la barra va accanto alla pagina: al contrario il
                    // cassetto restava "aperto" col velo invisibile, e il primo clic finiva lì.
                    scope.launch {
                        drawerState.snapTo(DrawerValue.Closed)
                        AppSettings.sidebarPinned = true
                    }
                }
            }
        }
    }

    val sidebarBody: @Composable (widgetsActive: Boolean) -> Unit = { widgetsActive ->
                SidebarContent(
                    root = treeRoot,
                    children = treeChildren,
                    expanded = treeExpanded,
                    currentPageId = currentPageId,
                    actions = actions,
                    widgetsActive = widgetsActive,
                    header = pinButton,
                    workspace = { WorkspaceSwitcher(factory.pageRepository, onSwitch = ::switchWorkspace) },
                    recents = {
                        RecentsSidebarSection(
                            // Solo quelle del Workspace aperto (dal 24/11/2026).
                            observePages = { ids -> factory.pageRepository.inCurrentWorkspace(factory.pageRepository.observePages(ids)) },
                            currentPageId = currentPageId,
                            onOpen = { page ->
                                closeSidebar()
                                if (page.id == AppSettings.homePageId) goHome() else jumpTo(Routes.forPage(page.id, page.isDatabase))
                            },
                            onViewAll = { closeSidebar(); navController.navigate(Routes.LIBRARY) { launchSingleTop = true } }
                        )
                    },
                    notebooks = {
                        NotebooksSidebarSection(
                            viewModel = notebooks,
                            store = factory.imageStore,
                            currentSectionId = currentSectionId,
                            currentNotebookId = currentNotebookId,
                            onOpenSection = { sectionId ->
                                closeSidebar()
                                jumpTo(Routes.notebookSection(sectionId))
                            },
                            onOpenNotebook = { notebookId ->
                                closeSidebar()
                                jumpTo(Routes.notebook(notebookId))
                            }
                        )
                    }
                )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // Il trascinamento serve solo a chiuderla: aperta col dito dal bordo
        // sinistro litigherebbe col gesto "indietro" del telefono, che parte
        // proprio da lì.
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            // Fissata, la barra sta accanto alla pagina e il cassetto resta vuoto, ma largo uguale:
            // largo zero, "chiuso" e "aperto" sarebbero lo stesso punto e potrebbe credersi aperto.
            if (pinned) {
                Box(modifier = Modifier.width(SIDEBAR_WIDTH))
            } else {
                ModalDrawerSheet(
                    drawerContainerColor = SidebarBackground,
                    windowInsets = NoInsets,
                    modifier = Modifier.width(SIDEBAR_WIDTH)
                ) {
                    // Aperta o mentre si apre: da chiusa la barra resta
                    // disegnata dietro alla pagina, e gli orologi non
                    // devono ridisegnarsi ogni secondo per nessuno.
                    sidebarBody(drawerState.isOpen || drawerState.targetValue == DrawerValue.Open)
                }
            }
        }
    ) {
        // I blocchi trascinati dal Side peek nella pagina sotto (vedi `PeekDropBridge`).
        val peekDrop = remember { PeekDropBridge() }
        CompositionLocalProvider(LocalSidebarPinned provides pinned, LocalPageOpener provides pageOpener, LocalPeekDropBridge provides peekDrop) {
            Box(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Fissata: la barra accanto alla pagina, col bordo che la allarga e la stringe.
                if (pinned) {
                    var width by remember { mutableFloatStateOf(AppSettings.sidebarWidth.toFloat()) }
                    Box(modifier = Modifier.width(width.dp).fillMaxHeight()) { sidebarBody(true) }
                    SidebarResizeHandle(
                        onDrag = { delta ->
                            width = (width + delta).coerceIn(AppSettings.SIDEBAR_MIN_WIDTH.toFloat(), AppSettings.SIDEBAR_MAX_WIDTH.toFloat())
                        },
                        onDragStopped = { AppSettings.sidebarWidth = width.roundToInt() }
                    )
                }
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // **Col Side peek la pagina sotto scorre di lato** (dal 18/11/2026, chiesto
                    // dall'utente: "non riesco a vedere quello che la finestra nasconde"): resta larga
                    // com'era, ma si vede solo fino al pannello, e la si sposta per vedere quello che
                    // c'è dietro (la barra che compare col mouse, il touchpad). Chiuso il pannello, lo
                    // spazio in più non c'è più e la pagina torna dov'era.
                    val full = maxWidth
                    val sideOpen = peek?.mode == OpenMode.SIDE_PEEK
                    val covered = if (sideOpen) full * (sidePeekPercent.floatValue / 100f) else 0.dp
                    val pageScroll = rememberScrollState()
                    Box(
                        modifier = Modifier
                            .width(full - covered)
                            .fillMaxHeight()
                            .hoverScrollBar(pageScroll)
                            .horizontalScroll(pageScroll, enabled = sideOpen)
                    ) {
                        Box(modifier = Modifier.width(full).fillMaxHeight()) {
                            // Compose dà un file trascinato al primo bersaglio che contiene il punto, e questa pagina viene prima del peek.
                            CompositionLocalProvider(LocalUnderPeek provides (peek != null)) {
                            AppRoutes(
                                navController = navController,
                                factory = factory,
                                animations = animations,
                                onOpenSidebar = ::openSidebar,
                                onOpenRowPage = { rowId, then ->
                                    scope.launch { factory.pageRepository.ensureRowPage(rowId)?.let(then) }
                                },
                                // Un risultato della ricerca di un altro Workspace: si entra in quello (dal 24/11/2026).
                                onEnterWorkspace = { id ->
                                    if (id != AppSettings.homePageId) {
                                        AppSettings.currentWorkspaceId = id.takeIf { it != PageEntity.ROOT_PAGE_ID }
                                        sidebar.refresh()
                                    }
                                }
                            )
                            }
                        }
                    }
                    // Side peek: sopra la pagina, a destra; la barra laterale resta libera.
                    peek?.takeIf { it.mode == OpenMode.SIDE_PEEK }?.let { SidePeekLayer(it, factory, peekActions, sidePeekPercent) }
                }
            }
            // Center peek: sopra tutta la finestra, barra laterale compresa.
            peek?.takeIf { it.mode == OpenMode.CENTER_PEEK }?.let { CenterPeekLayer(it, factory, peekActions) }
            // **Mentre la barra si apre la pagina sotto non si tocca** (dal 24/11/2026, trovato dall'utente sul
            // telefono: con la barra appena aperta un tocco a destra apriva la pagina dietro). Il velo del cassetto
            // risponde solo a barra del tutto aperta; in quel terzo di secondo il tocco la chiude da qui.
            if (!pinned && (drawerState.isOpen || drawerState.targetValue == DrawerValue.Open)) {
                Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { closeSidebar() } })
            }
            }
        }
    }
}

private val SIDEBAR_WIDTH = 300.dp

private const val PINNED_REFRESH_DELAY_MS = 300L

/** In cima alla barra, sul PC: la puntina per fissarla accanto alla pagina; fissata, le due frecce per richiuderla. */
@Composable
private fun SidebarPinButton(pinned: Boolean, onClick: () -> Unit) {
    // **In un pallino, a destra di "Main menu"** (dal 11/11/2026, chiesto
    // dall'utente: "così non si confonde" con le icone delle voci), che si
    // vede solo col mouse sopra (chiesto dall'utente lo stesso giorno).
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    IconButton(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .padding(end = 10.dp)
            .size(36.dp)
            .clip(CircleShape)
            .background(if (hovered) SidebarPinCircle else Color.Transparent)
            .hoverable(interaction)
    ) {
        Icon(
            if (pinned) Icons.Filled.KeyboardDoubleArrowLeft else Icons.Filled.PushPin,
            contentDescription = if (pinned) Strings.closeSidebar else Strings.keepSidebarOpen,
            tint = NotionGray400,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Il bordo destro della barra fissata (e delle colonne dei quaderni): trascinato, la allarga o la stringe ([onDrag] in dp). */
@Composable
internal fun SidebarResizeHandle(onDrag: (Float) -> Unit, onDragStopped: () -> Unit) {
    val density = LocalDensity.current
    val drag by rememberUpdatedState(onDrag)
    Box(
        modifier = Modifier
            .width(6.dp)
            .fillMaxHeight()
            .horizontalResizeCursor()
            .draggable(
                state = rememberDraggableState { delta -> drag(with(density) { delta.toDp().value }) },
                orientation = Orientation.Horizontal,
                onDragStopped = { onDragStopped() }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(NotionGray900))
    }
}

@Composable
private fun AppRoutes(
    navController: NavHostController,
    factory: ViewModelFactory,
    animations: AnimationLevel,
    onOpenSidebar: () -> Unit,
    onOpenRowPage: (rowId: String, then: (String) -> Unit) -> Unit,
    onEnterWorkspace: (String) -> Unit = {}
) {
    // Le dissolvenze fra una schermata e l'altra seguono l'impostazione
    // delle animazioni: piene come di serie, brevi, o nessuna.
    val enter: EnterTransition = when (animations) {
        AnimationLevel.FULL -> fadeIn(tween(FULL_FADE_MS))
        AnimationLevel.REDUCED -> fadeIn(tween(REDUCED_FADE_MS))
        AnimationLevel.OFF -> EnterTransition.None
    }
    val exit: ExitTransition = when (animations) {
        AnimationLevel.FULL -> fadeOut(tween(FULL_FADE_MS))
        AnimationLevel.REDUCED -> fadeOut(tween(REDUCED_FADE_MS))
        AnimationLevel.OFF -> ExitTransition.None
    }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        enterTransition = { enter },
        exitTransition = { exit },
        popEnterTransition = { enter },
        popExitTransition = { exit }
    ) {

        // **Il cancello delle pagine bloccate con la password** (dal
        // 26/09/2026) sta davanti a ogni pagina e database a schermo
        // intero: da qualunque parte ci si arrivi — un collegamento, la
        // barra, la ricerca, i preferiti, una notifica — prima di vederla
        // si chiede impronta o password (vedi `LockGate`). La pagina
        // principale non si blocca, ma passandoci le altre si richiudono.
        composable(Routes.HOME) {
            // La pagina principale del Workspace aperto: cambiandolo, un'altra pagina col suo ViewModel.
            val home = AppSettings.homePageId
            key(home) {
            LockGate(home, factory.pageRepository, fullScreen = true) {
            PageEditorScreen(
                pageId = home,
                viewModel = viewModel(factory = factory, key = "home-$home"),
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                onOpenUpdates = { id -> navController.navigate(Routes.updates(id)) },
                onNavigateToPage = { pageId -> navController.navigate(Routes.pageEditor(pageId)) },
                onNavigateToDatabase = { pageId -> navController.navigate(Routes.databaseView(pageId)) },
                onOpenSidebar = onOpenSidebar
            )
            }
            }
        }

        composable(
            route = Routes.PAGE_EDITOR,
            arguments = listOf(navArgument("pageId") { type = NavType.StringType })
        ) { backStackEntry ->
            val pageId = backStackEntry.arguments?.read { getStringOrNull("pageId") } ?: return@composable
            LockGate(pageId, factory.pageRepository, fullScreen = true, onBack = { navController.popBackStack() }) {
            PageEditorScreen(
                pageId = pageId,
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                onOpenUpdates = { id -> navController.navigate(Routes.updates(id)) },
                onNavigateToPage = { linkedId -> navController.navigate(Routes.pageEditor(linkedId)) },
                onNavigateToDatabase = { linkedId -> navController.navigate(Routes.databaseView(linkedId)) },
                onOpenSidebar = onOpenSidebar,
                // La pagina dopo prende il posto di questa: "indietro" torna
                // al database, non a tutte le pagine scorse con le frecce.
                onOpenSiblingRow = { rowId ->
                    onOpenRowPage(rowId) { id ->
                        navController.popBackStack()
                        navController.navigate(Routes.pageEditor(id))
                    }
                }
            )
            }
        }

        composable(
            route = Routes.UPDATES,
            arguments = listOf(navArgument("pageId") { type = NavType.StringType })
        ) { backStackEntry ->
            val pageId = backStackEntry.arguments?.read { getStringOrNull("pageId") } ?: return@composable
            UpdatesScreen(
                pageId = pageId,
                factory = factory,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Routes.DATABASE_VIEW,
            arguments = listOf(navArgument("pageId") { type = NavType.StringType })
        ) { backStackEntry ->
            val pageId = backStackEntry.arguments?.read { getStringOrNull("pageId") } ?: return@composable
            LockGate(pageId, factory.pageRepository, fullScreen = true, isDatabase = true, onBack = { navController.popBackStack() }) {
            DatabaseViewScreen(
                pageId = pageId,
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenRowPage = { rowPageId -> navController.navigate(Routes.pageEditor(rowPageId)) },
                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                onOpenUpdates = { id -> navController.navigate(Routes.updates(id)) },
                onOpenPage = { id -> navController.navigate(Routes.pageEditor(id)) },
                onOpenDatabase = { id -> navController.navigate(Routes.databaseView(id)) },
                onOpenSidebar = onOpenSidebar
            )
            }
        }

        composable(Routes.SEARCH) {
            SearchScreen(
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenHit = { hit ->
                    // La pagina di un altro Workspace: si passa a quello, col suo albero e il suo menu principale.
                    onEnterWorkspace(hit.workspaceId)
                    // Via la ricerca prima di aprire la pagina, così
                    // "indietro" dalla pagina torna da dove si era partiti
                    // e non alla ricerca vuota.
                    val pageId = hit.pageId
                    val rowId = hit.rowId
                    if (pageId != null) {
                        // La pagina scorre fino al testo trovato (vedi `SearchJump`).
                        if (!hit.isDatabase) hit.blockId?.let { SearchJump.request(pageId, it) }
                        navController.popBackStack()
                        navController.navigate(Routes.forPage(pageId, hit.isDatabase))
                    } else if (rowId != null) {
                        onOpenRowPage(rowId) { id ->
                            navController.popBackStack()
                            navController.navigate(Routes.pageEditor(id))
                        }
                    }
                }
            )
        }

        composable(Routes.TASKS) {
            TasksScreen(
                repository = factory.pageRepository,
                onBack = { navController.popBackStack() },
                onOpenPage = { page, blockId ->
                    // Sulla casella, illuminata, come un risultato della ricerca (vedi `SearchJump`).
                    if (blockId != null && !page.isDatabase) SearchJump.request(page.id, blockId)
                    navController.navigate(Routes.forPage(page.id, page.isDatabase))
                }
            )
        }

        composable(Routes.LIBRARY) {
            LibraryScreen(
                repository = factory.pageRepository,
                onBack = { navController.popBackStack() },
                onOpenPage = { page -> navController.navigate(Routes.forPage(page.id, page.isDatabase)) }
            )
        }

        composable(Routes.FAVORITES) {
            FavoritesScreen(
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenPage = { page -> navController.navigate(Routes.forPage(page.id, page.isDatabase)) }
            )
        }

        composable(Routes.TEMPLATES) {
            TemplatesScreen(
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenTemplate = { id -> navController.navigate(Routes.pageEditor(id)) }
            )
        }

        composable(Routes.TRASH) {
            TrashScreen(
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenPage = { page -> navController.navigate(Routes.forPage(page.id, page.isDatabase)) }
            )
        }

        // **I quaderni come in OneNote, sul PC** (dal 07/12/2026, chiesto dall'utente): quaderni, sezioni, pagine e
        // la pagina aperta in colonne (vedi `NotebookColumnsScreen`). Scegliere un quaderno o una sezione cambia
        // la schermata, come dalla barra laterale; la pagina si apre a destra.
        @Composable
        fun NotebookColumns(notebookId: String?, sectionId: String?) {
            NotebookColumnsScreen(
                notebookId = notebookId,
                sectionId = sectionId,
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenSidebar = onOpenSidebar,
                onOpenNotebook = { id ->
                    navController.navigate(Routes.notebook(id)) {
                        popUpTo(Routes.HOME)
                        launchSingleTop = true
                    }
                },
                onOpenSection = { id ->
                    navController.navigate(Routes.notebookSection(id)) {
                        popUpTo(Routes.HOME)
                        launchSingleTop = true
                    }
                },
                page = { pageId ->
                    LockGate(pageId, factory.pageRepository, fullScreen = false) {
                        PageEditorScreen(
                            pageId = pageId,
                            factory = factory,
                            onBack = { navController.popBackStack() },
                            onOpenSearch = { navController.navigate(Routes.SEARCH) },
                            onOpenUpdates = { id -> navController.navigate(Routes.updates(id)) },
                            onNavigateToPage = { linkedId -> navController.navigate(Routes.pageEditor(linkedId)) },
                            onNavigateToDatabase = { linkedId -> navController.navigate(Routes.databaseView(linkedId)) },
                            onOpenSidebar = onOpenSidebar
                        )
                    }
                }
            )
        }

        // **Una sezione di un quaderno** (dal 26/09/2026): le sue pagine. Se
        // la sezione è protetta con la password, prima si chiede quella.
        composable(
            route = Routes.NOTEBOOK_SECTION,
            arguments = listOf(navArgument("sectionId") { type = NavType.StringType })
        ) { backStackEntry ->
            val sectionId = backStackEntry.arguments?.read { getStringOrNull("sectionId") } ?: return@composable
            // Sul PC le colonne di OneNote, col lucchetto della sezione dentro (dal 07/12/2026).
            if (isPc) {
                NotebookColumns(notebookId = null, sectionId = sectionId)
                return@composable
            }
            LockGate(
                sectionId,
                factory.pageRepository,
                fullScreen = true,
                lockedTitle = NotebookStrings.lockedSection,
                onBack = { navController.popBackStack() }
            ) {
            NotebookSectionScreen(
                sectionId = sectionId,
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenSidebar = onOpenSidebar,
                onOpenPage = { pageId -> navController.navigate(Routes.pageEditor(pageId)) },
                onOpenSection = { id ->
                    navController.navigate(Routes.notebookSection(id)) {
                        popUpTo(Routes.HOME)
                        launchSingleTop = true
                    }
                }
            )
            }
        }

        // **Un quaderno** (dal 26/09/2026): toccandone il nome nella barra,
        // tutte le sue sezioni e i gruppi in una pagina a sé.
        composable(
            route = Routes.NOTEBOOK,
            arguments = listOf(navArgument("notebookId") { type = NavType.StringType })
        ) { backStackEntry ->
            val notebookId = backStackEntry.arguments?.read { getStringOrNull("notebookId") } ?: return@composable
            if (isPc) {
                NotebookColumns(notebookId = notebookId, sectionId = null)
                return@composable
            }
            NotebookScreen(
                notebookId = notebookId,
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenSidebar = onOpenSidebar,
                onOpenSection = { id -> navController.navigate(Routes.notebookSection(id)) }
            )
        }

        composable(Routes.STARTUP) {
            StartupScreen(factory = factory, onBack = { navController.popBackStack() })
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                factory = factory,
                onBack = { navController.popBackStack() },
                onOpenPatchNotes = { navController.navigate(Routes.PATCH_NOTES) { launchSingleTop = true } },
                onOpenStartup = { navController.navigate(Routes.STARTUP) { launchSingleTop = true } }
            )
        }

        composable(Routes.BACKUP) {
            BackupScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.CONNECTIONS) {
            ConnectionsScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.PATCH_NOTES) {
            PatchNotesScreen(
                onBack = { navController.popBackStack() },
                onOpenVersion = { version -> navController.navigate(Routes.patchNote(version)) }
            )
        }

        composable(
            route = Routes.PATCH_NOTE,
            arguments = listOf(navArgument("version") { type = NavType.StringType })
        ) { entry ->
            PatchNoteScreen(
                version = entry.arguments?.read { getStringOrNull("version") }.orEmpty(),
                onBack = { navController.popBackStack() }
            )
        }
    }
}

// Piena è la dissolvenza di serie della navigazione, quella che l'app ha
// sempre avuto; ridotta è un sesto.
private const val FULL_FADE_MS = 700
private const val REDUCED_FADE_MS = 120

/** Lasciata una nota al volo, quanto aspettare prima di chiuderla: vedi `QuickNotes`. */
private const val QUICK_NOTE_SETTLE_MS = 1_500L
