package io.github.hexagon.kvick.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import io.github.hexagon.kvick.core.Candidate
import io.github.hexagon.kvick.core.Shortcut
import io.github.hexagon.kvick.core.Target
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.MouseInfo
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

private val WIDTH = 680.dp
private val HEIGHT = 120.dp
private val PAD = 16.dp

/**
 * The input box: a borderless window over everything, in the upper third of the screen the mouse is on. Type,
 * ↑↓ to choose, Enter to open, Esc (or clicking elsewhere) to close. Opening it again starts empty.
 */
@Composable
fun LauncherWindow(app: App) {
    val state = rememberWindowState(size = DpSize(WIDTH, HEIGHT), position = WindowPosition.PlatformDefault)
    Window(
        onCloseRequest = app::hide,
        visible = app.launcherVisible,
        title = "Kvick",
        icon = remember { trayIcon() },
        state = state,
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
    ) {
        // Closes when another window gets the focus, like the Start menu and PowerToys Run.
        DisposableEffect(window) {
            val listener = object : WindowAdapter() {
                override fun windowDeactivated(e: WindowEvent) = app.hide()
            }
            window.addWindowListener(listener)
            onDispose { window.removeWindowListener(listener) }
        }
        LaunchedEffect(app.opening, app.launcherVisible) {
            if (!app.launcherVisible) return@LaunchedEffect
            val screen = MouseInfo.getPointerInfo()?.device?.defaultConfiguration?.bounds
            if (screen != null) {
                window.setLocation(screen.x + (screen.width - window.width) / 2, screen.y + screen.height / 5)
            }
            window.toFront()
            if (Store.isWindows) runCatching { User32.INSTANCE.SetForegroundWindow(WinDef.HWND(Native.getWindowPointer(window))) }
            window.requestFocus()
        }
        // The window is as tall as the box: nothing transparent is left over to catch clicks or, without a
        // compositor, to show as black.
        val density = androidx.compose.ui.platform.LocalDensity.current
        key(app.opening) {
            Launcher(app) { contentPx ->
                val h = contentPx + with(density) { (PAD * 2).roundToPx() }
                if (window.height != h) window.setSize(window.width, h)
            }
        }
    }
}

@Composable
private fun Launcher(app: App, onHeight: (Int) -> Unit) {
    val store = app.store
    var text by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Candidate>()) }
    // A different command each time the box opens (as on Android); with the box empty, what was last typed for the
    // preselected row, so the box says what Enter will run.
    val hint = remember { store.hint() }
    var topInput by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }

    // On Windows the shortcut can open the launcher before its window gains focus.
    if (app.launcherVisible && LocalWindowInfo.current.isWindowFocused) {
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
    LaunchedEffect(text) {
        val (found, input) = withContext(Dispatchers.Default) {
            val engine = store.engine()
            val found = engine.suggest(text, System.currentTimeMillis())
            found to if (text.isBlank()) found.firstOrNull()?.let(engine::lastInput) else null
        }
        results = found
        topInput = input
        selected = 0
    }

    val noRuleMatched = text.isNotBlank() && results.all { it.source == Candidate.Source.SEARCH || it.source == Candidate.Source.HISTORY }
    val makeRule = Candidate(
        "Make a rule for “${text.trim()}”",
        "Opens your rules with a draft to fill in. Nothing is saved until you save.",
        Target.Notice(""),
        0.0,
    )
    val rows = if (noRuleMatched) results + makeRule else results

    fun run(c: Candidate) {
        if (c === makeRule) {
            app.openSettings("rules", Shortcut.draft(text, store.readRules(), store.engine().rules, store.registry))
            return
        }
        when (val t = c.target) {
            is Target.AddAlias -> {
                val error = store.addAlias(t.name, t.value)
                message = error ?: "Added: ${t.name} opens ${t.label}"
                if (error == null) text = t.name
            }
            is Target.Configure -> app.openSettings("pack:${t.pack}")
            is Target.Notice -> message = t.message
            else -> {
                val error = app.runner.run(t)
                if (error != null) {
                    message = error
                } else {
                    val engine = store.engine()
                    val input = text
                    app.scope.launch(Dispatchers.IO) { store.record(engine, input, c, System.currentTimeMillis()) }
                    app.hide()
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().padding(PAD), contentAlignment = Alignment.TopCenter) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            tonalElevation = 4.dp,
            shadowElevation = 10.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)
                .onSizeChanged { onHeight(it.height) },
        ) {
            Column {
                Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("›", Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.primary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        if (text.isEmpty()) {
                            Text(topInput ?: hint ?: "gh croner", maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), fontFamily = FontFamily.Monospace, fontSize = 20.sp)
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it; message = null },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 20.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Command" }.focusRequester(focus).onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    e.key == Key.Escape -> { app.hide(); true }
                                    e.key == Key.DirectionDown -> { if (rows.isNotEmpty()) selected = (selected + 1) % rows.size; true }
                                    e.key == Key.DirectionUp -> { if (rows.isNotEmpty()) selected = (selected - 1 + rows.size) % rows.size; true }
                                    e.key == Key.Enter || e.key == Key.NumPadEnter -> { rows.getOrNull(selected)?.let(::run); true }
                                    e.isCtrlPressed && e.key == Key.Comma -> { app.openSettings(); true }
                                    else -> false
                                }
                            },
                        )
                    }
                    TextButton(onClick = { app.openSettings() }) {
                        Text("⚙", Modifier.clearAndSetSemantics { contentDescription = "Kvick settings" }, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                store.rulesError?.let { Line("Your rules.toml has an error, so only the defaults are used: $it", error = true) }
                message?.let { Line(it, error = false) }
                if (rows.isNotEmpty()) {
                    HorizontalDivider()
                    Column(Modifier.padding(vertical = 6.dp)) {
                        rows.take(8).forEachIndexed { i, c -> ResultRow(c, i == selected) { run(c) } }
                    }
                    HorizontalDivider()
                    Text(
                        "↑↓ choose   Enter open   Esc close   Ctrl+, settings",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Line(text: String, error: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

@Composable
private fun ResultRow(c: Candidate, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                RoundedCornerShape(8.dp),
            )
            .selectable(selected, onClick = onClick)
            // Compose on the desktop passes on names and selection, but no state description.
            .semantics { if (selected) contentDescription = "${c.title}, ${c.subtitle}, Enter runs this" }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Column(Modifier.weight(1f)) {
            Text(c.title, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                c.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Text("↵", Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.primary)
        }
    }
}
