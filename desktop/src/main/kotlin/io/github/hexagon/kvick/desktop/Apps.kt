package io.github.hexagon.kvick.desktop

import io.github.hexagon.kvick.core.InstalledApp
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The installed apps, for `notepad` → Notepad and `add notepad as n`.
 *
 * Windows: the Start menu's apps, desktop programs and Store apps alike, from PowerShell's Get-StartApps. The id is
 * the AppUserModelID, which `explorer shell:AppsFolder\<id>` starts. Linux: the .desktop files, started with gtk-launch.
 */
object Apps {
    fun list(): List<InstalledApp> = try {
        if (Store.isWindows) windows() else linux()
    } catch (_: Exception) {
        emptyList()
    }

    private fun windows(): List<InstalledApp> {
        val script = "[Console]::OutputEncoding=[Text.Encoding]::UTF8; Get-StartApps | ForEach-Object { \$_.Name + \"`t\" + \$_.AppID }"
        val p = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
            .redirectErrorStream(true)
            .start()
        val out = p.inputStream.bufferedReader(Charsets.UTF_8).readText()
        if (!p.waitFor(20, TimeUnit.SECONDS)) p.destroy()
        return parseStartApps(out)
    }

    /** Get-StartApps output, one "name<TAB>id" per line, without uninstallers, help files and Kvick itself. */
    fun parseStartApps(out: String): List<InstalledApp> = out.lines()
        .mapNotNull { line ->
            val (name, id) = line.split('\t').takeIf { it.size == 2 }?.map { it.trim() } ?: return@mapNotNull null
            InstalledApp(name, id).takeIf { name.isNotEmpty() && id.isNotEmpty() }
        }
        .filterNot { a -> SKIP.any { a.label.contains(it, ignoreCase = true) } || a.label.equals("Kvick", ignoreCase = true) }
        .distinctBy { it.id }
        .sortedBy { it.label.lowercase() }

    private val SKIP = listOf("uninstall", "avinstallera", "readme", "documentation", "release notes")

    private fun linux(): List<InstalledApp> {
        val dirs = listOf(
            File(System.getProperty("user.home"), ".local/share/applications"),
            File("/usr/share/applications"),
            File("/var/lib/flatpak/exports/share/applications"),
        )
        return dirs.flatMap { d -> d.listFiles { f -> f.name.endsWith(".desktop") }.orEmpty().toList() }
            .mapNotNull { f ->
                val lines = f.readLines()
                if (lines.any { it.trim() == "NoDisplay=true" || it.trim() == "Hidden=true" }) return@mapNotNull null
                val name = lines.firstOrNull { it.startsWith("Name=") }?.removePrefix("Name=") ?: return@mapNotNull null
                InstalledApp(name, f.name.removeSuffix(".desktop"))
            }
            .filterNot { it.id == "kvick" }
            .distinctBy { it.id }
            .sortedBy { it.label.lowercase() }
    }

    /** Starts an app by its id from [list]. */
    fun start(id: String): Boolean = try {
        if (Store.isWindows) ProcessBuilder("explorer.exe", "shell:AppsFolder\\$id").start()
        else ProcessBuilder("gtk-launch", id).start()
        true
    } catch (_: Exception) {
        false
    }
}
