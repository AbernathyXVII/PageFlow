package com.gabriele.notionlocal.data.automations

import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.buttons.ButtonPlace
import com.gabriele.notionlocal.data.buttons.ButtonStep
import com.gabriele.notionlocal.data.entity.AutomationTrigger
import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.data.settings.openSettingsStore
import com.gabriele.notionlocal.platform.PlatformContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/** Sul PC quelle a orario le guarda [DesktopAutomations], con le sue regole. */
actual suspend fun startScheduledAutomations(context: PlatformContext) = Unit

/**
 * **Le automazioni sul PC** (dal 02/12/2026, chiesto dall'utente: prima giravano solo sul telefono).
 *
 * "Page added" e "Property edited" partono come sul telefono: le modifiche fatte sul PC passano da
 * `DatabaseRepository`, quelle arrivate con la sincronizzazione no (le ha già fatte partire l'altro dispositivo).
 *
 * Quelle **a orario**, finché PageFlow è aperta, con un'attesa al posto della sveglia di Android, e con due regole
 * perché telefono e PC accesi insieme non facciano le cose due volte:
 * - **solo notifiche**: arrivano su tutti e due; il PC si segna fin dove le ha mandate nelle sue impostazioni,
 *   senza toccare "l'ultima volta" dell'automazione (che direbbe al telefono di non mandare la sua);
 * - **le altre** (una pagina nuova, delle proprietà cambiate): il PC aspetta [GRACE_MS] dopo l'ora, perché
 *   la sincronizzazione porti "l'ultima volta" del telefono se l'ha già fatta; altrimenti la fa lui.
 */
object DesktopAutomations {
    private const val PREFS = "automations"
    private const val GRACE_MS = 3 * 60_000L
    private const val MISSED_WINDOW_MS = 12 * 60 * 60 * 1000L
    private const val MAX_WAIT_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null

    fun init(context: PlatformContext) {
        Automations.init(context)
        loop?.cancel()
        loop = scope.launch {
            while (isActive) {
                runCatching { runDue(context, ZonedDateTime.now(AppSettings.zoneId)) }
                val next = Automations.nextAt(context) ?: Long.MAX_VALUE
                // Al massimo un minuto (la sospensione del PC, l'orologio cambiato), e mai di corsa.
                delay((next - System.currentTimeMillis()).coerceIn(1_000L, MAX_WAIT_MS))
            }
        }
    }

    /** Quelle a orario arrivate a [now], con le regole qui sopra. */
    suspend fun runDue(context: PlatformContext, now: ZonedDateTime) {
        val db = AppDatabase.getInstance(context)
        val prefs = openSettingsStore(context, PREFS)
        val nowMs = now.toInstant().toEpochMilli()
        for (automation in db.automationDao().allEnabled()) {
            val schedule = automation.config.trigger as? AutomationTrigger.Schedule ?: continue
            val last = schedule.lastOccurrence(now)?.toInstant()?.toEpochMilli() ?: continue
            val actions = automation.config.actions
            if (actions.isNotEmpty() && actions.all { it is ButtonStep.Notify }) {
                val key = "notified:" + automation.id
                val done = prefs.getLong(key, 0L).takeIf { it > 0L } ?: automation.createdAt
                if (last > done) {
                    // Una persa a PC spento arriva alla riapertura, se non è passata da più di 12 ore.
                    if (nowMs - last <= MISSED_WINDOW_MS) {
                        runCatching { Automations.run(context, db, automation, ButtonPlace(pageId = null), nowMs, markRun = false) }
                    }
                    prefs.edit().putLong(key, last).apply()
                }
            } else if (last > (automation.lastRunAt ?: automation.createdAt) && nowMs - last >= GRACE_MS) {
                // Riletta: la sincronizzazione può aver portato "l'ultima volta" del telefono durante l'attesa.
                val fresh = db.automationDao().getById(automation.id)?.takeIf { it.enabled } ?: continue
                if (last > (fresh.lastRunAt ?: fresh.createdAt)) {
                    runCatching { Automations.run(context, db, fresh, ButtonPlace(pageId = null), nowMs) }
                }
            }
        }
    }
}
