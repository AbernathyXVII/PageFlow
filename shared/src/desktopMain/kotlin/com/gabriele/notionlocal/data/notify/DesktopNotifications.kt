package com.gabriele.notionlocal.data.notify

import com.gabriele.notionlocal.data.settings.AppSettings
import com.gabriele.notionlocal.ui.i18n.NotifyStrings
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.imageio.ImageIO

/**
 * **Le notifiche sul PC** (dal 09/11/2026): l'icona di PageFlow nell'area di
 * notifica di Windows (accanto all'orologio), che mostra i messaggi come
 * notifiche del sistema. Cliccandone una si apre quello che riguarda — la
 * pagina del promemoria, i widget — come toccando la notifica sul telefono
 * (`NotificationTarget`), e la finestra torna davanti.
 *
 * Dal 10/12/2026 l'icona c'è sempre, anche a finestra chiusa, e le notifiche
 * arrivano lo stesso (vedi `DesktopBackground`).
 */
object DesktopNotifications {
    private var tray: TrayIcon? = null

    /** Cosa fare cliccando l'ultima notifica. */
    private var lastClick: () -> Unit = {}

    /** La finestra davanti (la mette `Main.kt`). */
    var bringToFront: () -> Unit = {}

    /** Le notifiche messe a tacere dalle impostazioni, come sul telefono (`Notifier.muted`). */
    val muted: Boolean get() = AppSettings.notificationsMuted || AppSettings.mutedUntil != null

    /** All'avvio: l'icona vicino all'orologio, col suo menu. Falso se il sistema non ha l'area di notifica. */
    @Synchronized
    fun install(): Boolean = runCatching { tray != null || createTray() != null }.getOrDefault(false)

    /** Mostra una notifica; cliccandola [onClick] (aprire la pagina…). Falso se il sistema non ha l'area di notifica. */
    @Synchronized
    fun show(title: String, text: String, onClick: () -> Unit = {}): Boolean = runCatching {
        val icon = tray ?: createTray() ?: return false
        lastClick = onClick
        icon.displayMessage(title, text, TrayIcon.MessageType.NONE)
        true
    }.getOrDefault(false)

    private fun createTray(): TrayIcon? {
        if (!SystemTray.isSupported()) return null
        val image = DesktopNotifications::class.java.getResourceAsStream("/pageflow-icon-192.png")?.use { ImageIO.read(it) } ?: return null
        return TrayIcon(image, "PageFlow").apply {
            isImageAutoSize = true
            // Il tasto destro sull'icona: riaprire la finestra o chiudere davvero PageFlow (vedi `DesktopBackground`).
            popupMenu = PopupMenu().apply {
                add(MenuItem(NotifyStrings.openPageFlow).apply { addActionListener { DesktopBackground.open() } })
                addSeparator()
                add(MenuItem(NotifyStrings.quitPageFlow).apply { addActionListener { DesktopBackground.quit() } })
            }
            // Il clic sulla notifica (o il doppio clic sull'icona): quello che riguarda, e la finestra davanti (o di nuovo aperta).
            addActionListener {
                lastClick()
                // Una volta sola: un altro clic sull'icona porta solo la finestra davanti.
                lastClick = {}
                DesktopBackground.open()
            }
            // Un clic sull'icona basta per la finestra.
            addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    if (e.button == MouseEvent.BUTTON1) DesktopBackground.open()
                }
            })
            SystemTray.getSystemTray().add(this)
            tray = this
        }
    }

    /** Toglie l'icona dall'area di notifica, quando PageFlow si chiude davvero. */
    @Synchronized
    fun close() {
        tray?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        tray = null
    }
}
