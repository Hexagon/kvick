package io.github.hexagon.kvick.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import io.github.hexagon.kvick.core.OwnerFetch
import io.github.hexagon.kvick.core.RepoIndex
import io.github.hexagon.kvick.core.RulesFile
import io.github.hexagon.kvick.core.Setting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.text.DateFormat
import java.util.Date

private object Page {
    const val GENERAL = "general"
    const val PACKS = "packs"
    const val PACK = "pack:"
    const val RULES = "rules"
    const val PRIVACY = "privacy"
    const val ABOUT = "about"
}

/** The settings: a list of pages on the left, like Windows' own Settings, and the page on the right. */
@Composable
fun SettingsWindow(app: App) {
    val state = rememberWindowState(size = DpSize(920.dp, 680.dp), position = WindowPosition.PlatformDefault)
    Window(
        onCloseRequest = { app.settingsOpen = false },
        title = "Kvick settings",
        icon = remember { trayIcon() },
        state = state,
    ) {
        LaunchedEffect(app.settingsPage, app.rulesDraft) { window.toFront() }
        var page by remember(app.settingsPage, app.rulesDraft) { mutableStateOf(app.settingsPage ?: Page.GENERAL) }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Row {
                Column(
                    Modifier.width(220.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Kvick", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(12.dp, 8.dp, 12.dp, 16.dp))
                    NavItem("General", page == Page.GENERAL) { page = Page.GENERAL }
                    NavItem("Rule packs", page == Page.PACKS || page.startsWith(Page.PACK)) { page = Page.PACKS }
                    NavItem("Your rules", page == Page.RULES) { page = Page.RULES }
                    NavItem("Privacy", page == Page.PRIVACY) { page = Page.PRIVACY }
                    NavItem("About", page == Page.ABOUT) { page = Page.ABOUT }
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(32.dp, 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when {
                        page.startsWith(Page.PACK) -> {
                            val pack = app.store.packs.firstOrNull { it.pack?.name == page.removePrefix(Page.PACK) }
                            if (pack != null) PackPage(app, pack) { page = Page.PACKS }
                        }
                        page == Page.PACKS -> PacksPage(app) { page = Page.PACK + it }
                        page == Page.RULES -> RulesPage(app)
                        page == Page.PRIVACY -> PrivacyPage(app)
                        page == Page.ABOUT -> AboutPage()
                        else -> GeneralPage(app)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavItem(title: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.bodyLarge,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent,
                RoundedCornerShape(8.dp),
            )
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(12.dp, 10.dp),
    )
}

@Composable
internal fun Heading(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall)

@Composable
internal fun Section(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))

@Composable
internal fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun GeneralPage(app: App) {
    Heading("General")
    FileProblems(app.store)
    run {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kvick is running in the tray", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (app.shortcut.supported) "Press ${app.hotkey.format()} anywhere to open it, type a command and press Enter. " +
                        "Try gh croner, w aurora, s wifi or the name of an app."
                    else "Starting Kvick again opens the input box: bind a keyboard shortcut in your desktop's settings to run kvick.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { app.show() }) { Text("Try it") }
            }
        }
    }

    Section("Keyboard shortcut")
    if (app.shortcut.supported) {
        Hint("Opens the input box from anywhere. It needs Ctrl, Alt or Win, and a letter, a digit, Space or F1–F12.")
        ShortcutRecorder(app)
        app.shortcutProblem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Ctrl+Alt+K", "Alt+Win+K", "Ctrl+Alt+Space").forEach { s ->
                OutlinedButton(onClick = { Hotkey.parse(s)?.let(app::registerShortcut) }) { Text(s) }
            }
        }
    } else {
        Hint(
            "Kvick can register a global shortcut on Windows only. Here, add a shortcut in your desktop's keyboard " +
                "settings (GNOME, KDE …) that runs Kvick: starting it while it runs opens the input box.",
        )
    }

    Section("Start")
    if (Autostart.supported) {
        var on by remember { mutableStateOf(Autostart.enabled) }
        Row(
            Modifier.heightIn(min = 48.dp).toggleable(on, role = Role.Switch, onValueChange = { Autostart.enabled = it; on = Autostart.enabled }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Switch(on, onCheckedChange = null)
            Text("Start Kvick when you sign in to Windows", modifier = Modifier.padding(start = 12.dp))
        }
    } else {
        Hint("To start Kvick with the computer, add it to your startup apps.")
    }

    Section("Files")
    Hint("Settings, your rules.toml and the history are in ${app.store.dir}. rules.toml is the same format as on Android.")
    OutlinedButton(onClick = { runCatching { Desktop.getDesktop().open(app.store.dir) } }) { Text("Open the folder") }
}

/** Says that saved files could not be read and were set aside, or that the last save failed. */
@Composable
private fun FileProblems(store: Store) {
    var damaged by remember { mutableStateOf(store.settings.damaged) }
    store.saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (damaged.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Some saved data could not be read", style = MaterialTheme.typography.titleMedium)
            Text(
                "Kvick started over without it. The unreadable file is kept in Kvick's folder as " +
                    "${damaged.sorted().joinToString { "$it.bad" }}. Your rules are not affected.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = { store.dismissDamaged(); damaged = emptySet() }) { Text("OK") }
        }
    }
}

/** Click, then press the new shortcut. Esc cancels. */
@Composable
private fun ShortcutRecorder(app: App) {
    var recording by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(recording) { if (recording) focus.requestFocus() }
    Text(
        if (recording) "Press the new shortcut…  (Esc cancels)" else app.hotkey.format(),
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
        modifier = Modifier
            .border(1.dp, if (recording) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .clickable { recording = true }
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (!recording || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (e.key == Key.Escape) {
                    recording = false
                    return@onPreviewKeyEvent true
                }
                val h = Hotkey.fromKeyPress(e.key.nativeKeyCode, e.isCtrlPressed, e.isAltPressed, e.isShiftPressed, e.isMetaPressed)
                if (h != null) {
                    recording = false
                    app.registerShortcut(h)
                }
                true
            }
            .padding(16.dp, 10.dp),
    )
    if (!recording) Hint("Click it to change it.")
}

@Composable
private fun PacksPage(app: App, open: (String) -> Unit) {
    Heading("Rule packs")
    Hint("The default commands, by pack. Open a pack for its commands and settings, such as your GitHub user name.")
    Column {
        HorizontalDivider()
        app.store.packs.forEach { p ->
            val name = p.pack?.name ?: return@forEach
            val off = name in app.store.settings.disabledPacks
            Row(Modifier.fillMaxWidth().clickable { open(name) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (off) "$name · off" else name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        p.rule.map { it.trigger }.distinct().joinToString("  "),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (p.setting.isNotEmpty()) Text(if (p.setting.size == 1) "1 setting" else "${p.setting.size} settings", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Text("›", style = MaterialTheme.typography.titleLarge)
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun PackPage(app: App, pack: RulesFile, back: () -> Unit) {
    val store = app.store
    val scope = rememberCoroutineScope()
    val name = pack.pack?.name.orEmpty()
    val values = remember(name) { mutableStateMapOf<String, String>().apply { pack.setting.forEach { put(it.key, store.settings.values[it.key].orEmpty()) } } }
    var saved by remember(name) { mutableStateOf(false) }
    val usesIndex = pack.rule.any { it.resolve == "github_repo" }
    var indexState by remember(name) { mutableStateOf(indexSummary(store.index)) }

    TextButton(onClick = back, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("‹ Rule packs") }
    Heading(name)
    pack.pack?.description?.takeIf { it.isNotBlank() }?.let { Hint(it) }
    var enabled by remember(name) { mutableStateOf(name !in store.settings.disabledPacks) }
    Row(
        Modifier.heightIn(min = 48.dp).toggleable(enabled, role = Role.Switch, onValueChange = { enabled = it; store.setPackEnabled(name, it) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Switch(enabled, onCheckedChange = null)
        Text("Use this pack", modifier = Modifier.padding(start = 12.dp))
    }
    if (!enabled) Hint("Its commands are off on this computer. Its triggers stay reserved, so your own rules can still use them.")

    if (pack.setting.isNotEmpty()) {
        Section("Settings")
        pack.setting.forEach { st -> SettingField(st, values[st.key].orEmpty()) { values[st.key] = it; saved = false } }
        if (usesIndex) Hint(indexState)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                store.saveValues(values.toMap())
                saved = true
                if (usesIndex && store.indexOwners.isNotEmpty()) {
                    indexState = "Updating the repository index…"
                    scope.launch {
                        indexState = indexSummary(withContext(Dispatchers.IO) { store.refreshIndex(force = true) })
                    }
                }
            }) { Text("Save") }
            if (saved) Text("✓ Saved", color = MaterialTheme.colorScheme.primary)
        }
    }

    Section("Commands")
    pack.rule.forEach { r ->
        r.examples.forEach { ex ->
            Column {
                Text(ex.input, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
                Hint(r.description.orEmpty())
            }
        }
    }
}

@Composable
private fun SettingField(st: Setting, value: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (st.type == Setting.CHOICE) {
            Text(st.title, style = MaterialTheme.typography.bodyLarge)
            st.options.forEach { opt ->
                val selected = value.ifBlank { st.default } == opt
                Row(Modifier.selectable(selected, onClick = { onChange(opt) }).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected, onClick = null)
                    Text(opt, modifier = Modifier.padding(start = 8.dp))
                }
            }
        } else if (st.type == Setting.LIST) {
            ListSettingField(st, value, onChange)
        } else {
            OutlinedTextField(
                value,
                onChange,
                label = { Text(st.title) },
                placeholder = { Text(st.placeholder.ifBlank { st.default }) },
                singleLine = true,
                modifier = Modifier.width(420.dp),
            )
        }
        val hint = listOfNotNull(
            st.description.takeIf { it.isNotBlank() },
            "Needed by this pack's commands.".takeIf { st.required && value.isBlank() },
            st.default.takeIf { it.isNotBlank() }?.let { "Default: $it." },
        ).joinToString(" ")
        if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PrivacyPage(app: App) {
    val uri = LocalUriHandler.current
    var cleared by remember { mutableIntStateOf(0) }
    Heading("Privacy")
    Hint(
        "Everything Kvick learns stays on this computer: what you type, what you choose and your rules. Kvick has no " +
            "account, no analytics and no ads. The only network use is the GitHub repository index, for the owners you list.",
    )
    Section("History")
    Hint("What Kvick has learned from your choices: it ranks results and makes short forms work. Clearing it starts over; your rules and settings stay.")
    OutlinedButton(onClick = { app.store.clearHistory(); cleared++ }) { Text(if (cleared > 0) "History cleared" else "Clear history") }
    OutlinedButton(onClick = { uri.openUri("https://kvick.56k.guru/privacy/") }) { Text("Privacy policy") }
}

@Composable
private fun AboutPage() {
    val uri = LocalUriHandler.current
    Heading("About")
    Text("Kvick ${Store.version}", style = MaterialTheme.typography.titleMedium)
    Hint("Free and open source (GPL-3.0-or-later). Made by Hexagon, with rule packs from the community.")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(
            "Website and guides" to "https://kvick.56k.guru",
            "What's new" to "https://github.com/Hexagon/kvick/releases",
            "Report a problem or suggest a command" to "https://github.com/Hexagon/kvick/issues",
            "Source code" to "https://github.com/Hexagon/kvick",
        ).forEach { (title, url) -> TextButton(onClick = { uri.openUri(url) }) { Text(title) } }
    }
}

/** How large and how old the repository index is, and what is wrong with the owners that could not be fetched. */
internal fun indexSummary(i: RepoIndex): String {
    fun time(at: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(at))
    val lines = mutableListOf(
        when {
            i.updated == 0L -> "No repositories indexed yet."
            i.repos.size == 1 -> "1 repository, updated ${time(i.updated)}."
            else -> "${i.repos.size} repositories, updated ${time(i.updated)}."
        },
    )
    i.owners.values.firstOrNull { it.rateLimited }
        ?.let { lines += "GitHub takes no more requests from this network right now. Kvick tries again after ${time(it.next)}." }
    i.owners.forEach { (owner, f) ->
        when {
            f.failure == null || f.rateLimited -> {}
            f.notFound -> lines += "$owner: not found on GitHub. Check the spelling."
            f.failure == OwnerFetch.NO_ANSWER -> lines += "$owner: no answer from GitHub. Kvick tries again after ${time(f.next)}."
            else -> lines += "$owner: GitHub answered with error ${f.failure}. Kvick tries again after ${time(f.next)}."
        }
    }
    return lines.joinToString("\n")
}

/** A `list` setting as its entries, each changed or removed on its own, and a field to add one. Saved comma separated. */
@Composable
private fun ListSettingField(st: Setting, value: String, onChange: (String) -> Unit) {
    var items by remember { mutableStateOf(value.split(',').map { it.trim() }.filter { it.isNotEmpty() }) }
    var adding by remember { mutableStateOf("") }
    fun update(list: List<String>) {
        items = list
        onChange(list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", "))
    }
    Text(st.title, style = MaterialTheme.typography.bodyLarge)
    items.forEachIndexed { i, e ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(e, { v -> update(items.toMutableList().also { it[i] = v.replace(",", "") }) }, singleLine = true, modifier = Modifier.width(420.dp))
            TextButton(onClick = { update(items.filterIndexed { j, _ -> j != i }) }) { Text("Remove") }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            adding,
            { adding = it.replace(",", "") },
            placeholder = { Text(st.placeholder.ifBlank { st.default }) },
            singleLine = true,
            modifier = Modifier.width(420.dp),
        )
        TextButton(onClick = { update(items + adding.trim()); adding = "" }, enabled = adding.isNotBlank()) { Text("Add") }
    }
}
