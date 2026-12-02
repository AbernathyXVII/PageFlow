package com.gabriele.notionlocal.data.automations

import com.gabriele.notionlocal.data.notify.NoteAlarms
import com.gabriele.notionlocal.platform.PlatformContext

/** Sul telefono: quelle arrivate mentre l'app era chiusa, poi la sveglia delle notifiche anche per la prossima. */
actual suspend fun startScheduledAutomations(context: PlatformContext) {
    runCatching { Automations.runDue(context) }
    NoteAlarms.reschedule()
}
