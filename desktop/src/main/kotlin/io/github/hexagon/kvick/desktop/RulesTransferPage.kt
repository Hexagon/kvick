package io.github.hexagon.kvick.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.hexagon.kvick.core.Links
import io.github.hexagon.kvick.core.RulesImport
import io.github.hexagon.kvick.core.RulesImport.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.IOException

/** Import from a file or the clipboard, and export of rules.toml to a file or the clipboard. Same as on Android. */
@Composable
internal fun TransferButtons(text: String, hasRules: Boolean, review: (String) -> Unit) {
    var message by remember { mutableStateOf<String?>(null) }
    fun start(imported: String?, error: String) {
        if (imported.isNullOrBlank()) message = error else review(imported)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            message = null
            pickFile("Import rules", FileDialog.LOAD)?.let { start(readRulesFile(it), "That file is not a rules file: it is empty, too large or not text.") }
        }) { Text("Import a file") }
        OutlinedButton(onClick = {
            message = null
            val clip = runCatching { Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String }.getOrNull()
            start(clip, "The clipboard has no text. Copy the rules first.")
        }) { Text("Paste") }
        if (hasRules) {
            OutlinedButton(onClick = {
                message = null
                pickFile("Save your rules", FileDialog.SAVE)?.let { f ->
                    message = try {
                        f.writeText(text)
                        "✓ Saved. The file has your rules and shortcuts, not the settings of the packs or your history."
                    } catch (_: IOException) {
                        "The file could not be written."
                    }
                }
            }) { Text("Save to a file") }
            OutlinedButton(onClick = {
                message = runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
                    .fold({ "✓ Copied" }, { "The clipboard is busy. Try again." })
            }) { Text("Copy") }
        }
    }
    message?.let {
        Text(it, color = if (it.startsWith("✓")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

/** What the imported file holds and what each part does here, to pick from. Nothing is saved until Import. */
@Composable
internal fun ImportPage(app: App, text: String, imported: String, back: () -> Unit) {
    val store = app.store
    val scope = rememberCoroutineScope()
    val result = remember(imported, text) {
        runCatching { RulesImport.plan(text, imported, store.packs, store.settings.disabledPacks, store.settings.values) }
    }
    BackLink("‹ Your rules", back)
    Heading("Import rules")
    val plan = result.getOrNull()
    if (plan == null) {
        Text("This is not a rules file Kvick can read: ${result.exceptionOrNull()?.message}", color = MaterialTheme.colorScheme.error)
        return
    }
    val (same, items) = plan.items.partition { it.status == Status.SAME }
    if (items.isEmpty()) {
        Text(if (same.isEmpty()) "There are no rules in it." else "You already have everything in it.")
        return
    }
    var picked by remember(plan) { mutableStateOf(plan.suggested) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Hint("Pick what to add. Check the links if the file is from someone else.")
    Column {
        items.forEach { item ->
            ImportRow(item, item.key in picked) { on ->
                picked = if (on) picked + item.key else picked - item.key
                error = null
            }
        }
    }
    if (same.isNotEmpty()) Hint("Already here: ${same.joinToString(", ") { it.name }}")
    if (plan.unset.isNotEmpty()) Hint("These rules need a value for ${plan.unset.joinToString(", ") { it.key }}. Set it under [defaults] in Advanced.")
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = picked.isNotEmpty() && !busy, onClick = {
            busy = true
            scope.launch {
                val out = withContext(Dispatchers.Default) { runCatching { RulesImport.apply(text, plan, picked, store.rulesUntouched) } }
                error = out.fold({ store.saveRules(it) }, { it.message ?: "?" })
                busy = false
                if (error == null) back()
            }
        }) { Text("Import (${picked.size})") }
        OutlinedButton(onClick = back) { Text("Cancel") }
    }
}

@Composable
private fun ImportRow(item: RulesImport.Item, on: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, enabled = !item.blocked, role = Role.Checkbox, onValueChange = set).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(on, onCheckedChange = null, enabled = !item.blocked)
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
            when (item.status) {
                Status.REPLACES_OWN -> Text("Replaces yours", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Status.REPLACES_DEFAULT -> Text("Replaces the default on this computer", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                else -> Unit
            }
            when (item.link) {
                Links.Kind.BLOCKED -> Text("Not a link Kvick opens, so it can’t be imported", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Links.Kind.OTHER -> Text("Not a web link: opens another app", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Links.Kind.KNOWN -> Unit
            }
            item.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    HorizontalDivider()
}

/** The system's file dialog; null when the user cancels. */
private fun pickFile(title: String, mode: Int): File? {
    val dialog = FileDialog(null as Frame?, title, mode)
    dialog.file = if (mode == FileDialog.SAVE) "kvick-rules.toml" else "*.toml"
    dialog.isVisible = true
    return dialog.files.firstOrNull()
}

/** The text of [file], or null when it cannot be read, is not text or is too large to be rules. */
internal fun readRulesFile(file: File): String? = try {
    if (file.length() > RulesImport.MAX_BYTES) null else file.readBytes().decodeToString(throwOnInvalidSequence = true)
} catch (_: IOException) {
    null
}
