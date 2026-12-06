package io.github.hexagon.kvick.desktop

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.StandardOpenOption
import kotlin.concurrent.thread

/**
 * One Kvick at a time. The first holds a lock in the data folder and listens on a local port; starting Kvick again
 * (Kvick.exe, the Start menu, or a shortcut the desktop environment runs on Linux) tells it to show the input box,
 * and exits. So on Linux, where Kvick cannot register a global shortcut, a desktop shortcut to `kvick` works too.
 */
class SingleInstance(dir: File) {
    private val lockFile = File(dir, "instance.lock")
    private val portFile = File(dir, "instance.port")
    private var lock: FileLock? = null
    private var server: ServerSocket? = null

    /** True if this is the only Kvick; false if another one is running (and has been told to [message]). */
    fun claim(message: String, onMessage: (String) -> Unit): Boolean {
        val channel = FileChannel.open(lockFile.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        lock = runCatching { channel.tryLock() }.getOrNull()
        if (lock == null) {
            channel.close()
            send(message)
            return false
        }
        val s = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        server = s
        portFile.writeText(s.localPort.toString())
        thread(isDaemon = true, name = "kvick-instance") {
            while (!s.isClosed) {
                runCatching {
                    s.accept().use { c ->
                        c.soTimeout = 2_000
                        val line = c.getInputStream().bufferedReader().readLine().orEmpty()
                        if (line in MESSAGES) onMessage(line)
                    }
                }
            }
        }
        return true
    }

    private fun send(message: String) {
        val port = portFile.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: return
        runCatching {
            Socket(InetAddress.getLoopbackAddress(), port).use { it.getOutputStream().write("$message\n".toByteArray()) }
        }
    }

    fun close() {
        runCatching { server?.close() }
        runCatching { lock?.release() }
    }

    companion object {
        const val SHOW = "show"
        const val SETTINGS = "settings"
        private val MESSAGES = setOf(SHOW, SETTINGS)
    }
}
