package io.github.hexagon.kvick.desktop

import io.github.hexagon.kvick.core.ClockTime
import io.github.hexagon.kvick.core.Links
import io.github.hexagon.kvick.core.SettingsPages
import io.github.hexagon.kvick.core.Target
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.net.URI
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Does what a candidate says, on the computer: opens a link in the default browser (or the app registered for its
 * scheme, such as spotify:), starts an app, opens a page of Windows Settings (`s wifi` → ms-settings:network-wifi),
 * or runs a timer or an alarm. Windows has no way for an app to start the Clock app's timer, so Kvick keeps timers and
 * alarms itself, while it runs, and says so with a notification.
 */
class Runner(private val scope: CoroutineScope, private val notify: (title: String, text: String) -> Unit) {
    /** Timers and alarms that are running, for the tray menu. */
    val pending = androidx.compose.runtime.mutableStateListOf<Pair<String, Job>>()

    /** Runs [target]; returns a message for the input box if it could not, or null. */
    fun run(target: Target): String? = when (target) {
        is Target.Open -> if (open(target.uri)) null else "Nothing on this computer can open ${target.uri}"
        is Target.App -> if (Apps.start(target.id)) null else "Could not start the app."
        is Target.Settings -> {
            val uri = if (Store.isWindows) windowsSettings(target.page) else null
            if (uri != null && open(uri)) null else "This page of the settings is not available here."
        }
        is Target.Timer -> {
            val label = "Timer, ${duration(target.seconds)}"
            schedule(label, target.seconds * 1000) { notify("Time is up", label) }
            null
        }
        is Target.Alarm -> {
            val now = LocalDateTime.now()
            var at = now.with(LocalTime.of(target.hour, target.minute)).truncatedTo(ChronoUnit.MINUTES)
            if (!at.isAfter(now)) at = at.plusDays(1)
            val label = listOfNotNull("Alarm ${ClockTime.format(target.hour, target.minute)}", target.label).joinToString(", ")
            schedule(label, ChronoUnit.MILLIS.between(now, at)) { notify("Alarm", label) }
            null
        }
        is Target.Notice -> target.message
        is Target.Copy -> {
            java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(target.text), null)
            null
        }
        is Target.AddAlias, is Target.Configure -> null // The input box does these.
    }

    private fun schedule(label: String, ms: Long, done: () -> Unit) {
        lateinit var entry: Pair<String, Job>
        val job = scope.launch {
            delay(ms)
            java.awt.Toolkit.getDefaultToolkit().beep()
            done()
            pending.remove(entry)
        }
        entry = label to job
        pending += entry
        notify("Kvick", "$label started. It runs while Kvick is in the tray.")
    }

    companion object {
        /** Opens a link or a URI with the app the system has for it; false for what [Links] blocks, such as files. */
        fun open(uri: String): Boolean {
            if (Links.kind(uri) == Links.Kind.BLOCKED) return false
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(URI(uri))
                    return true
                }
            } catch (_: Exception) {
                // Not a valid java.net.URI, or no handler: let the system try.
            }
            return try {
                // No shell in between, so characters in the link are never interpreted as commands.
                if (Store.isWindows) ProcessBuilder("rundll32.exe", "url.dll,FileProtocolHandler", uri).start()
                else ProcessBuilder("xdg-open", uri).start()
                true
            } catch (_: Exception) {
                false
            }
        }

        /** The ms-settings: page for one of [SettingsPages]' ids, or null if Windows has none. */
        fun windowsSettings(page: String): String? {
            if (page == SettingsPages.MAIN) return "ms-settings:"
            if (page.startsWith(SettingsPages.APP)) return "ms-settings:appsfeatures"
            return WINDOWS_SETTINGS[page]?.let { "ms-settings:$it" }
        }

        private val WINDOWS_SETTINGS = mapOf(
            "wifi" to "network-wifi",
            "hotspot" to "network-mobilehotspot",
            "bluetooth" to "bluetooth",
            "network" to "network-status",
            "airplane" to "network-airplanemode",
            "display" to "display",
            "nightlight" to "nightlight",
            "sound" to "sound",
            "dnd" to "quiethours",
            "notifications" to "notifications",
            "battery" to "batterysaver",
            "location" to "privacy-location",
            "apps" to "appsfeatures",
            "defaults" to "defaultapps",
            "storage" to "storagesense",
            "security" to "windowsdefender",
            "privacy" to "privacy",
            "accounts" to "yourinfo",
            "accessibility" to "easeofaccess",
            "language" to "regionlanguage",
            "keyboard" to "typing",
            "date" to "dateandtime",
            "vpn" to "network-vpn",
            "cast" to "project",
            "developer" to "developers",
            "update" to "windowsupdate",
            "about" to "about",
        )

        fun duration(seconds: Long): String {
            val h = seconds / 3600
            val m = seconds % 3600 / 60
            val s = seconds % 60
            return listOfNotNull("$h h".takeIf { h > 0 }, "$m min".takeIf { m > 0 }, "$s s".takeIf { s > 0 })
                .joinToString(" ").ifEmpty { "0 s" }
        }
    }
}
