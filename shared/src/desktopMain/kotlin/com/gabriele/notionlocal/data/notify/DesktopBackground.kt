package com.gabriele.notionlocal.data.notify

import androidx.compose.runtime.mutableStateOf
import com.gabriele.notionlocal.data.settings.openSettingsStore
import com.gabriele.notionlocal.platform.PlatformContext
import com.gabriele.notionlocal.ui.i18n.NotifyStrings
import kotlinx.coroutines.channels.Channel
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * **PageFlow resta accesa vicino all'orologio** (dal 10/12/2026, chiesto dall'utente nel collaudo: «Su PC continua a
 * farmi arrivare le notifiche solo se l'app è aperta»). Chiusa l'ultima finestra, il programma resta nell'area di
 * notifica di Windows senza finestre: promemoria, automazioni e sincronizzazione vanno avanti. Dall'icona
 * ([DesktopNotifications]) un clic o «Open PageFlow» riapre la finestra, «Quit PageFlow» la chiude davvero.
 * Parte con Windows, senza finestra («Start with Windows» nelle impostazioni, acceso di suo). E ce n'è una sola:
 * riaperta dal menu Start, quella già accesa mostra la sua finestra.
 */
object DesktopBackground {
    /** La porta, solo su questo PC, su cui la PageFlow accesa ascolta quelle aperte dopo (47390 e 47391 sono della sincronizzazione). */
    const val PORT = 47393
    private const val ASK_OPEN = "open"
    private const val ANSWER = "PageFlow"

    /** Con questo la fa partire Windows all'accesso: solo l'icona, senza finestra. */
    const val START_HIDDEN = "--tray"

    private const val PREFS = "background"
    private const val KEY_START_WITH_WINDOWS = "startWithWindows"
    private const val KEY_NOTICE_SHOWN = "closedNoticeShown"
    private const val RUN_KEY = """HKCU\Software\Microsoft\Windows\CurrentVersion\Run"""

    /** Cosa chiedono l'icona e le PageFlow aperte dopo. */
    enum class Request { OPEN, QUIT }

    /** Le legge `Main.kt`, anche quelle arrivate prima che l'interfaccia ci fosse. */
    val requests = Channel<Request>(Channel.UNLIMITED)

    /** La finestra: davanti se c'è, altrimenti di nuovo aperta. */
    fun open() {
        requests.trySend(Request.OPEN)
    }

    /** «Quit PageFlow»: chiuse le finestre, il programma finisce. */
    fun quit() {
        requests.trySend(Request.QUIT)
    }

    private var server: ServerSocket? = null
    private lateinit var context: PlatformContext
    private val startWithWindowsState = mutableStateOf(true)

    /** «Start with Windows»: acceso di suo, mette (o toglie) PageFlow fra i programmi che Windows apre all'accesso. */
    var startWithWindows: Boolean
        get() = startWithWindowsState.value
        set(value) {
            startWithWindowsState.value = value
            openSettingsStore(context, PREFS).edit().putBoolean(KEY_START_WITH_WINDOWS, value).apply()
            applyStartWithWindows()
        }

    fun init(context: PlatformContext) {
        this.context = context
        startWithWindowsState.value = openSettingsStore(context, PREFS).getBoolean(KEY_START_WITH_WINDOWS, true)
        // A ogni avvio: reinstallata altrove, Windows la ritrova lo stesso.
        applyStartWithWindows()
    }

    /** Il programma installato (PageFlow.exe); null se aperta da Gradle (le prove). */
    fun installedExe(): String? =
        ProcessHandle.current().info().command().orElse(null)?.takeIf { File(it).name.equals("PageFlow.exe", ignoreCase = true) }

    /**
     * Il comando di Windows che mette [exe] fra i programmi che partono all'accesso, senza finestra ([on]), o lo
     * toglie. Le virgolette intorno al percorso, che può avere spazi, vanno scritte \" perché arrivino a `reg`.
     */
    fun runKeyCommand(exe: String, on: Boolean): List<String> {
        val reg = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\reg.exe").path
        return if (on) {
            listOf(reg, "add", RUN_KEY, "/v", "PageFlow", "/t", "REG_SZ", "/d", "\\\"$exe\\\" $START_HIDDEN", "/f")
        } else {
            listOf(reg, "delete", RUN_KEY, "/v", "PageFlow", "/f")
        }
    }

    private fun applyStartWithWindows() {
        val command = installedExe()?.let { runKeyCommand(it, startWithWindows) } ?: return
        thread(isDaemon = true, name = "PageFlow-startup") {
            runCatching {
                ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
                    .waitFor(10, TimeUnit.SECONDS)
            }
        }
    }

    /**
     * Vero se questa è l'unica PageFlow accesa: allora ascolta su [port] quelle aperte dopo. Se ce n'è già una (anche
     * solo vicino all'orologio), le si chiede la finestra e si risponde falso: questa si chiude. Se la porta è di un
     * altro programma, che non risponde come PageFlow, si apre lo stesso.
     */
    fun claim(port: Int = PORT): Boolean {
        val socket = runCatching { ServerSocket(port, 8, InetAddress.getLoopbackAddress()) }.getOrNull()
            ?: return !askOpen(port)
        server = socket
        thread(isDaemon = true, name = "PageFlow-instance") {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching {
                    client.use {
                        it.soTimeout = 3000
                        if (it.getInputStream().bufferedReader().readLine() == ASK_OPEN) {
                            it.getOutputStream().write("$ANSWER\n".toByteArray())
                            it.getOutputStream().flush()
                            open()
                        }
                    }
                }
            }
        }
        return true
    }

    private fun askOpen(port: Int): Boolean = runCatching {
        Socket().use {
            it.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 2000)
            it.soTimeout = 3000
            it.getOutputStream().write("$ASK_OPEN\n".toByteArray())
            it.getOutputStream().flush()
            it.getInputStream().bufferedReader().readLine() == ANSWER
        }
    }.getOrDefault(false)

    /** Lascia la porta, prima di far partire un'altra PageFlow (vedi `relaunchApp`) o nelle prove. */
    fun release() {
        runCatching { server?.close() }
        server = null
    }

    /** Chiusa la finestra, PageFlow resta accesa: la prima volta lo dice, con come chiuderla davvero. */
    fun windowClosed() {
        val prefs = openSettingsStore(context, PREFS)
        if (prefs.getBoolean(KEY_NOTICE_SHOWN, false)) return
        if (DesktopNotifications.show(NotifyStrings.stillRunningTitle, NotifyStrings.stillRunningText)) {
            prefs.edit().putBoolean(KEY_NOTICE_SHOWN, true).apply()
        }
    }
}
