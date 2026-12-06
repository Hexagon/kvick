package io.github.hexagon.kvick.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File

/**
 * "Start with Windows": a value under HKCU\…\Run that starts Kvick.exe hidden in the tray at sign-in. Only for the
 * installed or unzipped app (the exe jpackage makes); not when run from Gradle.
 */
object Autostart {
    private const val KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private const val NAME = "Kvick"

    /** Kvick.exe, if Kvick runs from one. jpackage sets jpackage.app-path to it. */
    val exe: File?
        get() = System.getProperty("jpackage.app-path")?.let(::File)?.takeIf { it.isFile && it.name.endsWith(".exe", true) }

    val supported: Boolean get() = Store.isWindows && exe != null

    var enabled: Boolean
        get() = Store.isWindows && runCatching { Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, KEY, NAME) }.getOrDefault(false)
        set(on) {
            if (!Store.isWindows) return
            val path = exe ?: return
            runCatching {
                if (on) Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, KEY, NAME, "\"${path.absolutePath}\" --tray")
                else if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, KEY, NAME)) {
                    Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, KEY, NAME)
                }
            }
        }

    /** Points an existing entry at this exe, in case Kvick was moved or updated to another folder. */
    fun refresh() {
        if (enabled) enabled = true
    }
}
