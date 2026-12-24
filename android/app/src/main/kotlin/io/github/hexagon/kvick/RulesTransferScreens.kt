package io.github.hexagon.kvick

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.hexagon.kvick.core.Links
import io.github.hexagon.kvick.core.RulesImport
import io.github.hexagon.kvick.core.RulesImport.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** The text being reviewed. Outside the saved state, which has no room for a large file; it survives a rotation. */
internal object PendingImport {
    var text: String? = null
}

/**
 * Import from a file or the clipboard, and export of rules.toml to a file or the share menu. The system's file
 * picker gives access to the one file the user picks, so this needs no storage permission.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransferButtons(text: String, hasRules: Boolean, review: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val notText = stringResource(R.string.rules_import_unreadable)
    val noClip = stringResource(R.string.rules_import_no_clip)
    val failed = stringResource(R.string.rules_export_failed)
    val saved = stringResource(R.string.rules_exported)
    val noApp = stringResource(R.string.no_app)
    val shareTitle = stringResource(R.string.rules_share)

    fun start(imported: String?, error: String) {
        if (imported.isNullOrBlank()) message = error to false else { PendingImport.text = imported; review() }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { start(withContext(Dispatchers.IO) { readText(context, uri) }, notText) }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/toml")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { writeText(context, uri, text) }
            message = if (ok) saved to true else failed to false
        }
    }
    /** A phone without a file picker, or a share menu that cannot open, says so instead of closing the app. */
    fun launching(block: () -> Unit) {
        message = null
        try { block() } catch (_: ActivityNotFoundException) { message = noApp to false }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // TOML has no type most file apps know, so the picker shows every file.
        OutlinedButton(onClick = { launching { importFile.launch(arrayOf("*/*")) } }) { Text(stringResource(R.string.rules_import_file)) }
        OutlinedButton(onClick = {
            val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
            message = null
            start(clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString(), noClip)
        }) { Text(stringResource(R.string.rules_import_paste)) }
        if (hasRules) {
            OutlinedButton(onClick = { launching { exportFile.launch("kvick-rules.toml") } }) { Text(stringResource(R.string.rules_export_file)) }
            OutlinedButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                launching { context.startActivity(Intent.createChooser(send, shareTitle)) }
            }) { Text(shareTitle) }
        }
    }
    message?.let { (t, ok) ->
        Text(t, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

/** What the imported file holds and what each part does here, to pick from. Nothing is saved until Import. */
@Composable
internal fun ImportPage(store: Store, text: String, back: () -> Unit) {
    val imported = PendingImport.text ?: run { LaunchedEffect(Unit) { back() }; return }
    val scope = rememberCoroutineScope()
    val result = remember(imported, text) {
        runCatching { RulesImport.plan(text, imported, store.packs, store.settings.disabledPacks, store.settings.values) }
    }
    PageHeader(stringResource(R.string.rules_import_title), back)
    val plan = result.getOrNull()
    if (plan == null) {
        Text(stringResource(R.string.rules_import_broken, result.exceptionOrNull()?.message ?: "?"), color = MaterialTheme.colorScheme.error)
        return
    }
    val (same, items) = plan.items.partition { it.status == Status.SAME }
    if (items.isEmpty()) {
        Text(stringResource(if (same.isEmpty()) R.string.rules_import_empty else R.string.rules_import_all_same))
        return
    }
    var picked by rememberSaveable { mutableStateOf(ArrayList(plan.suggested)) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Text(stringResource(R.string.rules_import_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column {
        items.forEach { item ->
            ImportRow(item, item.key in picked) { on ->
                picked = ArrayList(if (on) picked + item.key else picked - item.key)
                error = null
            }
        }
    }
    if (same.isNotEmpty()) {
        Text(stringResource(R.string.rules_import_same, same.joinToString(", ") { it.name }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (plan.unset.isNotEmpty()) {
        Text(stringResource(R.string.rules_import_unset, plan.unset.joinToString(", ") { it.key }), style = MaterialTheme.typography.bodySmall)
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = picked.isNotEmpty() && !busy, onClick = {
            busy = true
            scope.launch {
                // Each part is checked by parsing the result: off the main thread for a large file.
                val out = withContext(Dispatchers.Default) {
                    runCatching { RulesImport.apply(text, plan, picked.toSet(), store.rulesUntouched) }
                }
                error = out.fold({ store.saveRules(it) }, { it.message ?: "?" })
                busy = false
                if (error == null) back()
            }
        }) { Text(stringResource(R.string.rules_import_button, picked.size)) }
        OutlinedButton(onClick = back) { Text(stringResource(R.string.rules_cancel)) }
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
            val note = when (item.status) {
                Status.REPLACES_OWN -> R.string.rules_import_replaces_own
                Status.REPLACES_DEFAULT -> R.string.rules_import_replaces_default
                else -> null
            }
            if (note != null) {
                Text(
                    stringResource(note),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == Status.REPLACES_OWN) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
            val linkNote = when (item.link) {
                Links.Kind.BLOCKED -> R.string.rules_import_link_blocked
                Links.Kind.OTHER -> R.string.rules_import_link_other
                Links.Kind.KNOWN -> null
            }
            if (linkNote != null) {
                Text(stringResource(linkNote), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            // Every link in full: this is where the user sees what someone else's rules open.
            item.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    HorizontalDivider()
}

/** The text of the picked file, or null when it cannot be read, is not text or is too large to be rules. */
private fun readText(context: Context, uri: Uri): String? = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val buffer = ByteArray(RulesImport.MAX_BYTES + 1)
        var size = 0
        while (size < buffer.size) {
            val n = input.read(buffer, size, buffer.size - size)
            if (n < 0) break
            size += n
        }
        if (size > RulesImport.MAX_BYTES) null else buffer.decodeToString(0, size, throwOnInvalidSequence = true)
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}

private fun writeText(context: Context, uri: Uri, text: String): Boolean = try {
    // "wt" empties a file that is written over, so nothing of a longer old one is left.
    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.encodeToByteArray()) } != null
} catch (_: IOException) {
    false
} catch (_: SecurityException) {
    false
}
