package io.github.hexagon.kvick.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.TrayState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/**
 * Kvick for the desktop. Lives in the tray (the notification area); the global shortcut (Ctrl+Alt+K by default,
 * changeable in the settings) opens the input box over whatever is on screen. Arguments: `--tray` starts hidden (used
 * by "Start with Windows"), `--settings` opens the settings. Starting Kvick again while it runs opens the input box.
 */
fun main(args: Array<String>) {
    val store = Store()
    val app = App(store)
    val instance = SingleInstance(store.dir)
    val claimed = instance.claim(if ("--settings" in args) SingleInstance.SETTINGS else SingleInstance.SHOW) { msg ->
        SwingUtilities.invokeLater { if (msg == SingleInstance.SETTINGS) app.openSettings() else app.show() }
    }
    if (!claimed) return

    app.start(firstRun = !store.settings.onboarded, hidden = "--tray" in args, settings = "--settings" in args)
    application {
        KvickTheme {
            app.Tray(this)
            LauncherWindow(app)
            if (app.settingsOpen) SettingsWindow(app)
        }
    }
    app.shortcut.close()
    instance.close()
}

/** The state shared by the tray, the input box and the settings. */
class App(val store: Store) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Whether the input box shows; [opening] changes each time it is opened, which resets it. */
    var launcherVisible by mutableStateOf(false)
    var opening by mutableIntStateOf(0)
    var settingsOpen by mutableStateOf(false)

    /** The page the settings open at: null for the first, "rules" with a [rulesDraft], or "pack:<name>". */
    var settingsPage by mutableStateOf<String?>(null)
    var rulesDraft by mutableStateOf<String?>(null)

    /** Why the global shortcut is not registered, shown in the settings; null when it works. */
    var shortcutProblem by mutableStateOf<String?>(null)

    var tray: TrayState? = null
    val runner = Runner(scope) { title, text -> notify(title, text) }
    val shortcut: GlobalShortcut = GlobalShortcut.create { SwingUtilities.invokeLater { toggle() } }

    val hotkey: Hotkey get() = Hotkey.parse(store.settings.hotkey) ?: Hotkey.DEFAULT

    fun start(firstRun: Boolean, hidden: Boolean, settings: Boolean) {
        registerShortcut(hotkey)
        Autostart.refresh()
        scope.launch(Dispatchers.IO) { store.loadApps(0) }
        refreshIndexIfStale()
        when {
            firstRun || settings -> openSettings()
            !hidden && !shortcut.supported -> show()
        }
        if (firstRun) store.saveSettings(store.settings.copy(onboarded = true))
    }

    /** Registers [h]; on success it is saved, otherwise [shortcutProblem] says why and the old one stays. */
    fun registerShortcut(h: Hotkey): Boolean {
        if (!shortcut.supported) {
            shortcutProblem = null
            return false
        }
        val ok = shortcut.register(h)
        if (ok) {
            if (h.format() != store.settings.hotkey) store.saveSettings(store.settings.copy(hotkey = h.format()))
            shortcutProblem = null
        } else {
            shortcutProblem = "${h.format()} is taken by another program, or by Windows. Pick another shortcut."
        }
        return ok
    }

    fun show() {
        opening++
        launcherVisible = true
        scope.launch(Dispatchers.IO) { store.loadApps() }
    }

    fun hide() {
        launcherVisible = false
    }

    fun toggle() = if (launcherVisible) hide() else show()

    fun openSettings(page: String? = null, draft: String? = null) {
        hide()
        settingsPage = page
        rulesDraft = draft
        settingsOpen = true
    }

    fun notify(title: String, text: String) {
        tray?.sendNotification(Notification(title, text, Notification.Type.Info))
    }

    fun refreshIndexIfStale() {
        val owners = store.indexOwners
        if (owners.isEmpty() || System.currentTimeMillis() - store.index.updated < GithubIndex.MAX_AGE_MS) return
        scope.launch(Dispatchers.IO) { runCatching { GithubIndex.fetch(owners) }.onSuccess { store.saveIndex(it) } }
    }

    @Composable
    fun Tray(scope: ApplicationScope) {
        if (!isTraySupported) return
        val state = rememberTrayState()
        tray = state
        val icon = remember { trayIcon() }
        scope.Tray(
            icon = icon,
            state = state,
            tooltip = if (shortcut.supported) "Kvick (${hotkey.format()})" else "Kvick",
            onAction = { show() },
            menu = {
                Item(if (shortcut.supported) "Open Kvick   ${hotkey.format()}" else "Open Kvick", onClick = { show() })
                Item("Settings", onClick = { openSettings() })
                runner.pending.toList().forEach { entry ->
                    Item("Cancel: ${entry.first}", onClick = { entry.second.cancel(); runner.pending.remove(entry) })
                }
                Separator()
                Item("Quit Kvick", onClick = { scope.exitApplication() })
            },
        )
    }
}

fun trayIcon(): Painter {
    val image = Store::class.java.classLoader.getResourceAsStream("tray.png")!!.use { ImageIO.read(it) }
    return BitmapPainter(image.toComposeImageBitmap())
}

private val Teal = Color(0xFF0F766E)
private val TealLight = Color(0xFF5EEAD4)
private val Ink = Color(0xFF1D2330)

/** Kvick's colors, as on kvick.56k.guru and the Android app without Material You; dark or light as the system is. */
@Composable
fun KvickTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = TealLight, surface = Ink, background = Ink, surfaceContainer = Color(0xFF252C3B))
    } else {
        lightColorScheme(primary = Teal)
    }
    MaterialTheme(colorScheme = colors, content = content)
}
