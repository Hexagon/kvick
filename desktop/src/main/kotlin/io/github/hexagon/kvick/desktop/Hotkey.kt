package io.github.hexagon.kvick.desktop

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * A global shortcut: modifiers and one key. Written as "Ctrl+Alt+K". At least Ctrl, Alt or Win is needed, so the
 * shortcut never takes a key that is typed on its own. The default is Ctrl+Alt+K (see docs/plan/09-windows.md).
 */
data class Hotkey(
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val win: Boolean = false,
    /** "A"–"Z", "0"–"9", "Space" or "F1"–"F12". */
    val key: String,
) {
    fun format(): String = listOfNotNull(
        "Ctrl".takeIf { ctrl }, "Alt".takeIf { alt }, "Shift".takeIf { shift }, "Win".takeIf { win }, key,
    ).joinToString("+")

    /** The Windows virtual-key code; the same numbers as AWT's VK_ codes for these keys. */
    val virtualKey: Int
        get() = when {
            key == "Space" -> 0x20
            key.length == 1 -> key[0].code
            else -> 0x70 + key.removePrefix("F").toInt() - 1
        }

    /** RegisterHotKey's modifiers, with MOD_NOREPEAT so holding the keys down opens the box once. */
    val modifiers: Int
        get() = (if (alt) 0x1 else 0) or (if (ctrl) 0x2 else 0) or (if (shift) 0x4 else 0) or (if (win) 0x8 else 0) or 0x4000

    companion object {
        val DEFAULT = Hotkey(ctrl = true, alt = true, key = "K")

        private val KEY = Regex("^([A-Z0-9]|Space|F([1-9]|1[0-2]))$")

        /** "ctrl+alt+k", "Ctrl + Win + Space" …; null if it is not a usable shortcut. */
        fun parse(text: String): Hotkey? {
            val parts = text.split('+').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isEmpty()) return null
            var h = Hotkey(key = "")
            for (p in parts.dropLast(1)) {
                h = when (p.lowercase()) {
                    "ctrl", "control" -> h.copy(ctrl = true)
                    "alt" -> h.copy(alt = true)
                    "shift" -> h.copy(shift = true)
                    "win", "windows", "meta", "super" -> h.copy(win = true)
                    else -> return null
                }
            }
            val last = parts.last()
            val key = when {
                last.equals("space", ignoreCase = true) -> "Space"
                else -> last.uppercase()
            }
            if (!KEY.matches(key)) return null
            return h.copy(key = key).takeIf { it.ctrl || it.alt || it.win }
        }

        /** A shortcut from a key press in the settings (AWT key code and modifiers), or null if it cannot be one. */
        fun fromKeyPress(keyCode: Int, ctrl: Boolean, alt: Boolean, shift: Boolean, win: Boolean): Hotkey? {
            val key = when (keyCode) {
                in 0x41..0x5A, in 0x30..0x39 -> keyCode.toChar().toString()
                0x20 -> "Space"
                in 0x70..0x7B -> "F${keyCode - 0x6F}"
                else -> return null
            }
            return Hotkey(ctrl, alt, shift, win, key).takeIf { it.ctrl || it.alt || it.win }
        }
    }
}

/** Registers the global shortcut with the system. Only Windows has one Kvick can register; elsewhere [supported] is false. */
interface GlobalShortcut {
    val supported: Boolean

    /** Replaces the current shortcut; false if the system refused it (usually: another program has it). */
    fun register(hotkey: Hotkey): Boolean

    fun close()

    companion object {
        fun create(onPress: () -> Unit): GlobalShortcut = if (Store.isWindows) WindowsShortcut(onPress) else None
    }

    object None : GlobalShortcut {
        override val supported = false
        override fun register(hotkey: Hotkey) = false
        override fun close() {}
    }
}

/**
 * RegisterHotKey on a thread of its own with a message loop, as Windows requires: WM_HOTKEY comes to the thread that
 * registered it. Changing the shortcut ends that thread (WM_QUIT) and starts a new one. If the new shortcut is taken,
 * the old one is registered again.
 */
private class WindowsShortcut(private val onPress: () -> Unit) : GlobalShortcut {
    override val supported = true
    private var loop: Loop? = null
    private var current: Hotkey? = null

    private class Loop(val thread: Thread, val threadId: Int)

    @Synchronized
    override fun register(hotkey: Hotkey): Boolean {
        stop()
        if (start(hotkey)) {
            current = hotkey
            return true
        }
        current?.let { start(it) }
        return false
    }

    private fun start(hotkey: Hotkey): Boolean {
        val result = CompletableFuture<Pair<Boolean, Int>>()
        val thread = Thread({
            val id = Kernel32.INSTANCE.GetCurrentThreadId()
            val ok = User32.INSTANCE.RegisterHotKey(null, HOTKEY_ID, hotkey.modifiers, hotkey.virtualKey)
            result.complete(ok to id)
            if (!ok) return@Thread
            val msg = WinUser.MSG()
            while (User32.INSTANCE.GetMessage(msg, null, 0, 0) > 0) {
                if (msg.message == WinUser.WM_HOTKEY) onPress()
            }
            User32.INSTANCE.UnregisterHotKey(null, HOTKEY_ID)
        }, "kvick-hotkey").apply { isDaemon = true; start() }
        val (ok, id) = result.get(5, TimeUnit.SECONDS)
        if (ok) loop = Loop(thread, id)
        return ok
    }

    private fun stop() {
        val l = loop ?: return
        User32.INSTANCE.PostThreadMessage(l.threadId, WinUser.WM_QUIT, WinDef.WPARAM(0), WinDef.LPARAM(0))
        l.thread.join(2_000)
        loop = null
    }

    @Synchronized
    override fun close() = stop()

    companion object {
        const val HOTKEY_ID = 0x4B56 // "KV"
    }
}
