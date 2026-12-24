package io.github.hexagon.kvick

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.hexagon.kvick.core.OwnerFetch
import io.github.hexagon.kvick.core.RepoIndex
import io.github.hexagon.kvick.core.RulesFile
import io.github.hexagon.kvick.core.Setting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** The rule packs, one row each: name, triggers, and how many settings it has. A tap opens [PackScreen]. */
@Composable
fun PackList(packs: List<RulesFile>, disabled: Set<String>, onOpen: (String) -> Unit) {
    Column {
        packs.forEach { p ->
            val name = p.pack?.name ?: return@forEach
            val triggers = p.rule.map { it.trigger }.distinct().joinToString("  ")
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(name) }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (name in disabled) name + " · " + stringResource(R.string.pack_off) else name,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (name in disabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(triggers, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                    if (p.setting.isNotEmpty()) {
                        Text(
                            pluralStringResource(R.plurals.pack_has_settings, p.setting.size, p.setting.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text("›", style = MaterialTheme.typography.titleLarge)
            }
            HorizontalDivider()
        }
    }
}

/**
 * One pack: its settings, generated from its `[[setting]]` declarations, and its commands (the examples). A pack
 * whose rules use the GitHub repository index also shows the index and refreshes it on save.
 */
@Composable
fun PackScreen(store: Store, pack: RulesFile, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val values = remember { mutableStateMapOf<String, String>().apply { pack.setting.forEach { put(it.key, store.settings.values[it.key].orEmpty()) } } }
    var saved by remember { mutableStateOf<String?>(null) }
    val usesIndex = pack.rule.any { it.resolve == "github_repo" }
    var indexState by remember { mutableStateOf<RepoIndex?>(store.index) }
    val savedText = stringResource(R.string.pack_saved)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader(pack.pack?.name.orEmpty(), onBack)
        pack.pack?.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val name = pack.pack?.name.orEmpty()
        var enabled by remember { mutableStateOf(name !in store.settings.disabledPacks) }
        Row(
            Modifier.heightIn(min = 48.dp).toggleable(enabled, role = Role.Switch, onValueChange = { enabled = it; store.setPackEnabled(name, it) }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Switch(enabled, onCheckedChange = null)
            Text(stringResource(R.string.pack_use), modifier = Modifier.padding(start = 12.dp))
        }
        if (!enabled) Text(stringResource(R.string.pack_off_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (pack.setting.isNotEmpty()) {
            Text(stringResource(R.string.pack_settings), style = MaterialTheme.typography.titleMedium)
            pack.setting.forEach { st -> SettingField(st, values[st.key].orEmpty()) { values[st.key] = it; saved = null } }
            if (usesIndex) Text(indexState?.let { indexSummary(it) } ?: stringResource(R.string.index_updating), style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                store.saveValues(values.toMap())
                saved = savedText
                if (usesIndex && store.indexOwners.isNotEmpty()) {
                    indexState = null
                    scope.launch {
                        indexState = withContext(Dispatchers.IO) { store.refreshIndex(force = true) }
                    }
                }
            }) { Text(stringResource(R.string.pack_save)) }
            saved?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }

        Text(stringResource(R.string.pack_commands), style = MaterialTheme.typography.titleMedium)
        pack.rule.forEach { r ->
            r.examples.forEach { ex ->
                Column {
                    Text(ex.input, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                    Text(r.description.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SettingField(st: Setting, value: String, onChange: (String) -> Unit) {
    Column {
        when (st.type) {
            Setting.CHOICE -> {
                Text(st.title, style = MaterialTheme.typography.bodyLarge)
                st.options.forEach { opt ->
                    val selected = (value.ifBlank { st.default }) == opt
                    Row(
                        Modifier.fillMaxWidth().selectable(selected, onClick = { onChange(opt) }).padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected, onClick = null)
                        Text(opt, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            Setting.LIST -> ListSettingField(st, value, onChange)
            else -> OutlinedTextField(
                value,
                onChange,
                label = { Text(st.title) },
                placeholder = { Text(st.placeholder.ifBlank { st.default }) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val hint = listOfNotNull(
            st.description.takeIf { it.isNotBlank() },
            if (st.required && value.isBlank()) stringResource(R.string.setting_required) else null,
            st.default.takeIf { it.isNotBlank() }?.let { stringResource(R.string.setting_default, it) },
        ).joinToString(" ")
        if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A `list` setting as its entries, each changed or removed on its own, and a field to add one. It is saved as
 * before, comma separated.
 */
@Composable
private fun ListSettingField(st: Setting, value: String, onChange: (String) -> Unit) {
    // Kept here while editing, so an entry being retyped does not vanish when it is empty for a moment.
    var items by remember { mutableStateOf(value.split(',').map { it.trim() }.filter { it.isNotEmpty() }) }
    var adding by remember { mutableStateOf("") }
    fun update(list: List<String>) {
        items = list
        onChange(list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", "))
    }
    Text(st.title, style = MaterialTheme.typography.bodyLarge)
    Column {
        items.forEachIndexed { i, e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    e,
                    { v -> update(items.toMutableList().also { it[i] = v.replace(",", "") }) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                val remove = stringResource(R.string.setting_list_remove, e)
                androidx.compose.material3.TextButton(onClick = { update(items.filterIndexed { j, _ -> j != i }) }) {
                    Text("✕", modifier = Modifier.semantics { contentDescription = remove })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                adding,
                { adding = it.replace(",", "") },
                placeholder = { Text(st.placeholder.ifBlank { st.default }) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(
                onClick = { update(items + adding.trim()); adding = "" },
                enabled = adding.isNotBlank(),
            ) { Text(stringResource(R.string.setting_list_add)) }
        }
    }
}

/** How large and how old the repository index is, and what is wrong with the owners that could not be fetched. */
@Composable
private fun indexSummary(i: RepoIndex): String {
    fun time(at: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(at))
    val lines = mutableListOf(
        if (i.updated == 0L) stringResource(R.string.index_empty)
        else pluralStringResource(R.plurals.index_summary, i.repos.size, i.repos.size, time(i.updated)),
    )
    i.owners.values.firstOrNull { it.rateLimited }?.let { lines += stringResource(R.string.index_rate_limited, time(it.next)) }
    i.owners.forEach { (owner, f) ->
        val failure = f.failure
        when {
            failure == null || f.rateLimited -> {}
            f.notFound -> lines += stringResource(R.string.index_not_found, owner)
            failure == OwnerFetch.NO_ANSWER -> lines += stringResource(R.string.index_no_answer, owner, time(f.next))
            else -> lines += stringResource(R.string.index_error, owner, failure, time(f.next))
        }
    }
    return lines.joinToString("\n")
}
