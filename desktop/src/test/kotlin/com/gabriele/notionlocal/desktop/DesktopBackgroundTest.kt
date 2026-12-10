package com.gabriele.notionlocal.desktop

import com.gabriele.notionlocal.data.notify.DesktopBackground
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

/**
 * **Una PageFlow sola sul PC** (dal 10/12/2026, vedi `DesktopBackground`): la prima tiene la porta; una aperta dopo
 * le chiede la finestra e si chiude. Una porta presa da un altro programma non impedisce di aprire PageFlow.
 */
class DesktopBackgroundTest {
    @After
    fun tearDown() = DesktopBackground.release()

    private fun freePort() = ServerSocket(0).use { it.localPort }

    @Test
    fun theSecondPageFlowAsksTheFirstForItsWindow() = runBlocking {
        val port = freePort()
        while (DesktopBackground.requests.tryReceive().isSuccess) Unit
        assertTrue(DesktopBackground.claim(port))
        assertFalse(DesktopBackground.claim(port))
        assertEquals(DesktopBackground.Request.OPEN, withTimeout(5000) { DesktopBackground.requests.receive() })
    }

    @Test
    fun aPortHeldBySomethingElseDoesNotStopPageFlow() {
        ServerSocket(0, 8, InetAddress.getLoopbackAddress()).use { other ->
            // Accetta e chiude senza rispondere, come un programma qualunque.
            Thread { runCatching { other.accept().close() } }.apply { isDaemon = true }.start()
            assertTrue(DesktopBackground.claim(other.localPort))
        }
    }

    @Test
    fun windowsStartsItWithoutAWindow() {
        val command = DesktopBackground.runKeyCommand("""C:\Program Files\PageFlow\PageFlow.exe""", on = true)
        assertEquals("""\"C:\Program Files\PageFlow\PageFlow.exe\" --tray""", command[command.indexOf("/d") + 1])
        assertEquals("delete", DesktopBackground.runKeyCommand("x", on = false)[1])
    }
}
