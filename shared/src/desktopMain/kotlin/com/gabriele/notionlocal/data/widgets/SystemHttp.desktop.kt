package com.gabriele.notionlocal.data.widgets

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Sul PC **il curl di Windows** (c'è dal 2018): nelle prove del 09/12/2026 Yahoo non l'ha mai rifiutato, mentre a
 * Java diceva 429. Gli argomenti passano come testo, mai eseguiti; la risposta va in un file, come in `WinRtScript`.
 * Null se curl non c'è, non risponde in tempo, il servizio dà un errore o la risposta è più grande di [maxBytes].
 */
actual fun systemGet(url: String, accept: String, userAgent: String, maxBytes: Int): ByteArray? {
    val curl = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\curl.exe").takeIf { it.isFile } ?: return null
    val output = runCatching { File.createTempFile("pageflow-http", ".bin") }.getOrNull() ?: return null
    return try {
        val process = ProcessBuilder(
            curl.path, "--silent", "--fail", "--location", "--max-time", "10", "--max-filesize", maxBytes.toString(),
            "--user-agent", userAgent, "--header", "Accept: $accept", "--output", output.path, url
        ).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        if (!process.waitFor(15, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            null
        } else {
            output.readBytes().takeIf { process.exitValue() == 0 && it.size <= maxBytes }
        }
    } catch (e: Exception) {
        null
    } finally {
        output.delete()
    }
}
