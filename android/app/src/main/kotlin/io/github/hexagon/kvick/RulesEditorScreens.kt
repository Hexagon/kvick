package io.github.hexagon.kvick

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hexagon.kvick.core.Actions
import io.github.hexagon.kvick.core.Kvick
import io.github.hexagon.kvick.core.Rule
import io.github.hexagon.kvick.core.RulesEditor
import io.github.hexagon.kvick.core.Shortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Your rules": the user's shortcuts and commands as lists, each opening a form ([AliasForm], [RuleForm]), the
 * default commands to take over, import and export, and rules.toml itself as Advanced. The changes go through [RulesEditor], so the
 * file keeps its comments and order.
 */
@Composable
fun RulesPage(store: Store, draft: String?, back: () -> Unit) {
    // A draft from "Make a rule" is raw TOML at the end of the file: it opens in Advanced.
    var sub by rememberSaveable { mutableStateOf(if (draft != null) Sub.ADVANCED else null) }
    // The draft is shown once: leaving Advanced without saving drops it.
    var draftLeft by rememberSaveable { mutableStateOf(false) }
    var text by remember { mutableStateOf(store.readRules()) }
    val toList: () -> Unit = { sub = null; draftLeft = true; text = store.readRules() }
    val current = sub
    if (current != null) BackHandler(onBack = toList)
    // Tighter than the other settings pages: lists and forms with many rows.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { when {
        current == Sub.ADVANCED -> AdvancedPage(store, draft.takeIf { !draftLeft }, toList)
        current == Sub.IMPORT -> ImportPage(store, text) { PendingImport.text = null; toList() }
        current == Sub.NEW_ALIAS -> AliasForm(store, text, null, toList)
        current?.startsWith(Sub.ALIAS) == true -> AliasForm(store, text, current.removePrefix(Sub.ALIAS), toList)
        current == Sub.NEW_RULE -> RuleForm(store, text, null, toList)
        current?.startsWith(Sub.RULE) == true -> RuleForm(store, text, current.removePrefix(Sub.RULE).toIntOrNull(), toList)
        else -> RulesList(store, text, { text = it }, { sub = it }, back)
    } }
}

private object Sub {
    const val ADVANCED = "advanced"
    const val IMPORT = "import"
    const val NEW_ALIAS = "new-alias"
    const val ALIAS = "alias:"
    const val NEW_RULE = "new-rule"
    const val RULE = "rule:"
}

@Composable
private fun RulesList(store: Store, text: String, setText: (String) -> Unit, open: (String) -> Unit, back: () -> Unit) {
    PageHeader(stringResource(R.string.rules_title), back)
    val file = RulesEditor.read(text)
    if (file == null) {
        val error = runCatching { io.github.hexagon.kvick.core.RuleSet.parse(text) }.exceptionOrNull()?.message ?: "?"
        Text(stringResource(R.string.rules_broken, error), color = MaterialTheme.colorScheme.error)
        Button(onClick = { open(Sub.ADVANCED) }) { Text(stringResource(R.string.rules_advanced)) }
        return
    }
    Text(stringResource(R.string.rules_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    var query by rememberSaveable { mutableStateOf("") }
    // A search field only once there is something to search.
    if (file.alias.size + file.rule.size > SEARCH_FROM || query.isNotEmpty()) {
        OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.rules_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    }
    val q = query.trim().lowercase()
    fun hit(vararg s: String?) = q.isEmpty() || s.any { it?.lowercase()?.contains(q) == true }

    EditorSection(stringResource(R.string.rules_shortcuts), stringResource(R.string.rules_add)) { open(Sub.NEW_ALIAS) }
    Column {
        val aliases = file.alias.entries.filter { hit(it.key, it.value) }
        if (aliases.isEmpty()) Empty(stringResource(if (q.isEmpty()) R.string.rules_shortcuts_none else R.string.rules_none))
        aliases.forEach { (name, value) -> EntryRow(name, aliasLabel(store, value)) { open(Sub.ALIAS + name) } }
    }

    EditorSection(stringResource(R.string.rules_commands), stringResource(R.string.rules_add)) { open(Sub.NEW_RULE) }
    Column {
        val rules = file.rule.withIndex().filter { (_, r) -> hit(r.trigger, r.pattern, r.args, r.open, r.description) }
        if (rules.isEmpty()) Empty(stringResource(if (q.isEmpty()) R.string.rules_commands_none else R.string.rules_none))
        rules.forEach { (i, r) -> EntryRow(ruleTitle(r), ruleSummary(r)) { open(Sub.RULE + i) } }
    }

    DefaultCommands(store, text, q, setText)

    EditorSection(stringResource(R.string.rules_transfer))
    Text(stringResource(R.string.rules_transfer_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    TransferButtons(text, file.alias.isNotEmpty() || file.rule.isNotEmpty() || file.defaults.isNotEmpty()) { open(Sub.IMPORT) }

    EditorSection(stringResource(R.string.rules_advanced_section))
    Column { EntryRow(stringResource(R.string.rules_advanced_title), stringResource(R.string.rules_advanced_text)) { open(Sub.ADVANCED) } }
}

private const val SEARCH_FROM = 6

/** The packs' commands, by trigger, that the user has not taken over: each can be copied to their own rules. */
@Composable
private fun DefaultCommands(store: Store, text: String, q: String, setText: (String) -> Unit) {
    val own = RulesEditor.read(text)?.rule.orEmpty().map { it.trigger.lowercase() }.toSet()
    val packs = store.packs.filter { it.pack?.name !in store.settings.disabledPacks }
    val byTrigger = packs.flatMap { p -> p.rule.map { (p.pack?.name.orEmpty()) to it } }
        .filter { it.second.trigger.lowercase() !in own }
        .groupBy { it.second.trigger.lowercase() }
    var show by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val open = show || q.isNotEmpty()
    EditorSection(
        stringResource(R.string.rules_defaults),
        if (q.isNotEmpty()) null else stringResource(if (show) R.string.rules_defaults_hide else R.string.rules_defaults_show, byTrigger.size),
    ) { show = !show }
    val takenText = stringResource(R.string.rules_taken_over, "%s")
    message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
    if (!open) return
    Text(stringResource(R.string.rules_defaults_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column {
        byTrigger.filter { (t, rs) -> q.isEmpty() || t.contains(q) || rs.any { it.second.description?.lowercase()?.contains(q) == true } }
            .forEach { (trigger, rs) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("$trigger · ${rs.first().first}", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
                        Text(
                            rs.mapNotNull { it.second.description }.distinct().joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    TextButton(onClick = {
                        val out = runCatching { RulesEditor.takeOver(text, packs, trigger) }
                        message = out.fold({ store.saveRules(it) ?: takenText.format(trigger).also { _ -> setText(it) } }, { it.message ?: "?" })
                    }) { Text(stringResource(R.string.rules_take_over)) }
                }
                HorizontalDivider()
            }
    }
}

/** A shortcut: its name and what it opens, with installed apps to pick from as the value is typed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AliasForm(store: Store, text: String, old: String?, back: () -> Unit) {
    val file = RulesEditor.read(text) ?: run { LaunchedEffect(Unit) { back() }; return }
    var name by rememberSaveable { mutableStateOf(old.orEmpty()) }
    var value by rememberSaveable { mutableStateOf(old?.let { file.alias[it] }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (store.apps.isEmpty()) withContext(Dispatchers.IO) { store.loadApps() } }

    PageHeader(old ?: stringResource(R.string.rules_shortcut_new), back)
    OutlinedTextField(
        name, { name = it; error = null },
        label = { Text(stringResource(R.string.rules_shortcut_name)) },
        placeholder = { Text(stringResource(R.string.rules_shortcut_name_hint)) },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value, { value = it; error = null },
        label = { Text(stringResource(R.string.rules_shortcut_value)) },
        supportingText = {
            val stored = RulesEditor.aliasValue(value)
            Text(
                when {
                    value.startsWith(Shortcut.APP_SCHEME) -> aliasLabel(store, value)
                    stored != value.trim() -> "→ $stored"
                    else -> stringResource(R.string.rules_shortcut_value_hint)
                },
            )
        },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    val apps = remember(value, store.apps) {
        if (value.isBlank() || value.contains(':') || value.contains('.')) emptyList()
        else store.apps.map { it to Shortcut.appScore(value, it.label) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(5).map { it.first }
    }
    if (apps.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            apps.forEach { a -> AssistChip(onClick = { value = Shortcut.APP_SCHEME + a.id }, label = { Text(a.label) }) }
        }
    }
    val problem = RulesEditor.aliasProblem(text, old, name, value, store.registry).takeIf { name.isNotBlank() }
    (error ?: problem)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    FormButtons(
        canSave = name.isNotBlank() && problem == null,
        onSave = {
            error = runCatching { RulesEditor.setAlias(text, old, name, value) }.fold({ store.saveRules(it) }, { it.message ?: "?" })
            if (error == null) back()
        },
        onDelete = old?.let { o ->
            {
                error = runCatching { RulesEditor.removeAlias(text, o) }.fold({ store.saveRules(it) }, { it.message ?: "?" })
                if (error == null) back()
            }
        },
        onCancel = back,
    )
}

/**
 * A command: trigger, what it does, the words after the trigger, the link, and commands to try it with, checked as
 * they are typed. A link pasted from a search becomes a template in one tap ([RulesEditor.Form.linkFromExample]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleForm(store: Store, text: String, index: Int?, back: () -> Unit) {
    val file = RulesEditor.read(text) ?: run { LaunchedEffect(Unit) { back() }; return }
    val start = remember { index?.let { file.rule.getOrNull(it) }?.let(RulesEditor.Form::of) ?: RulesEditor.Form(tests = listOf("")) }
    // A rule that is gone (the file changed under Advanced) goes back to the list instead of a blank form.
    if (index != null && file.rule.getOrNull(index) == null) { LaunchedEffect(Unit) { back() }; return }
    var form by remember { mutableStateOf(start) }
    var link by remember { mutableStateOf(TextFieldValue(start.open)) }
    var error by remember { mutableStateOf<String?>(null) }
    val engineFor: (String) -> Kvick = { store.engineFor(it) }
    val check = remember(form, text) { RulesEditor.check(text, index, form, engineFor) }
    val trigger = form.trigger.trim().lowercase()
    val mono = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)

    PageHeader(if (index == null) stringResource(R.string.rules_command_new) else ruleTitle(form.toRule()), back)
    OutlinedTextField(
        form.trigger, { form = form.withTrigger(it) },
        label = { Text(stringResource(R.string.rules_trigger)) },
        placeholder = { Text(stringResource(R.string.rules_trigger_hint)) },
        supportingText = if (trigger.isNotEmpty() && store.registry.isReserved(trigger)) {
            { Text(stringResource(R.string.rules_trigger_default, trigger)) }
        } else null,
        singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = mono,
    )

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RulesEditor.kinds.forEach { k ->
            FilterChip(form.kind == k, onClick = { form = form.withKind(k) }, label = { Text(kindLabel(k)) })
        }
    }

    OutlinedTextField(
        form.words, { form = form.copy(words = it) },
        label = { Text(stringResource(R.string.rules_words)) },
        supportingText = { Text(stringResource(wordsHint(form.kind))) },
        singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = mono,
    )
    form.resolve?.let { r ->
        Text(stringResource(R.string.rules_resolve, form.placeholders.firstOrNull().orEmpty(), r), style = MaterialTheme.typography.bodySmall)
    }

    if (form.kind == RulesEditor.OPEN) {
        OutlinedTextField(
            link, { link = it; form = form.copy(open = it.text) },
            label = { Text(stringResource(R.string.rules_link)) },
            placeholder = { Text("https://…") },
            supportingText = { Text(stringResource(R.string.rules_link_hint)) },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
        val fromExample = form.linkFromExample()
        if (form.placeholders.isNotEmpty() || fromExample != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fromExample?.let { sug ->
                    AssistChip(onClick = {
                        link = TextFieldValue(sug.link, TextRange(sug.link.length))
                        form = form.copy(open = sug.link)
                    }, label = { Text(stringResource(R.string.rules_link_from_example, sug.placeholder, sug.words)) })
                }
                form.placeholders.forEach { p ->
                    AssistChip(onClick = {
                        val insert = "{$p}"
                        val s = link.selection
                        val next = link.text.replaceRange(s.min, s.max, insert)
                        link = TextFieldValue(next, TextRange(s.min + insert.length))
                        form = form.copy(open = next)
                    }, label = { Text("{$p}", fontFamily = FontFamily.Monospace) })
                }
            }
        }
    }

    Text(stringResource(R.string.rules_tests), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
    form.tests.forEachIndexed { i, t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                t, { v -> form = form.copy(tests = form.tests.toMutableList().also { it[i] = v }) },
                placeholder = { Text(if (trigger.isEmpty()) "so kotlin" else "$trigger …") },
                supportingText = {
                    val c = check.results.firstOrNull { it.first == t.trim() }?.second
                    Text(c?.let { "→ " + it.title + " · " + it.subtitle } ?: stringResource(R.string.rules_test_none), maxLines = 2)
                },
                singleLine = true, modifier = Modifier.weight(1f), textStyle = mono,
            )
            if (form.tests.size > 1) {
                val remove = stringResource(R.string.setting_list_remove, t)
                TextButton(onClick = { form = form.copy(tests = form.tests.filterIndexed { j, _ -> j != i }) }) {
                    Text("✕", Modifier.clearAndSetSemantics { contentDescription = remove })
                }
            }
        }
    }
    TextButton(onClick = { form = form.copy(tests = form.tests + (if (trigger.isEmpty()) "" else "$trigger ")) }) {
        Text("+ " + stringResource(R.string.rules_test_add))
    }

    OutlinedTextField(
        form.description, { form = form.copy(description = it) },
        label = { Text(stringResource(R.string.rules_description)) },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
    )

    // What is wrong shows once the form is changed, not on an empty new form.
    val problems = listOfNotNull(error) + check.problems.takeIf { form != start }.orEmpty()
    problems.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    FormButtons(
        canSave = check.ok && form != start,
        onSave = {
            error = check.text?.let { store.saveRules(it) }
            if (error == null) back()
        },
        onDelete = index?.let { i ->
            {
                error = runCatching { RulesEditor.removeRule(text, i) }.fold({ store.saveRules(it) }, { it.message ?: "?" })
                if (error == null) back()
            }
        },
        onCancel = back,
    )
}

/** The raw file, as before the forms: for what they do not cover, and for a draft from "Make a rule". */
@Composable
private fun AdvancedPage(store: Store, draft: String?, back: () -> Unit) {
    val uri = LocalUriHandler.current
    var rules by remember { mutableStateOf(draft ?: store.readRules()) }
    val draftNote = stringResource(R.string.rules_draft)
    var rulesState by remember { mutableStateOf(if (draft != null) draftNote else null) }
    PageHeader(stringResource(R.string.rules_advanced_title), back)
    Text(stringResource(R.string.rules_advanced_text), style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { rulesState = store.saveRules(rules) ?: "✓" }) { Text(stringResource(R.string.rules_save)) }
        OutlinedButton(onClick = { uri.openUri("https://kvick.56k.guru/rules/") }) { Text(stringResource(R.string.rules_help)) }
    }
    rulesState?.let { Text(it, color = if (it == "✓") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
    OutlinedTextField(
        rules,
        { rules = it; rulesState = null },
        modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp),
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
    )
}

/** Save, Cancel, and Delete, which asks once more before it deletes. */
@Composable
private fun FormButtons(canSave: Boolean, onSave: () -> Unit, onDelete: (() -> Unit)?, onCancel: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onSave, enabled = canSave) { Text(stringResource(R.string.rules_save)) }
        OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.rules_cancel)) }
        if (onDelete != null) {
            TextButton(onClick = { if (confirm) onDelete() else confirm = true }) {
                Text(stringResource(if (confirm) R.string.rules_delete_confirm else R.string.rules_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun EntryRow(title: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace), maxLines = 1)
            if (summary.isNotBlank()) {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

/** A section's title, with an action at the end of the row (Add, Show) when there is one. */
@Composable
private fun EditorSection(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun Empty(text: String) = Text(
    text,
    Modifier.padding(vertical = 8.dp),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

private fun wordsHint(kind: String) = when (kind) {
    Actions.TIMER -> R.string.rules_words_hint_timer
    Actions.ALARM -> R.string.rules_words_hint_alarm
    Actions.SETTINGS -> R.string.rules_words_hint_settings
    else -> R.string.rules_words_hint
}

@Composable
private fun kindLabel(kind: String) = stringResource(
    when (kind) {
        Actions.TIMER -> R.string.rules_kind_timer
        Actions.ALARM -> R.string.rules_kind_alarm
        Actions.SETTINGS -> R.string.rules_kind_settings
        else -> R.string.rules_kind_open
    },
)

private fun aliasLabel(store: Store, value: String): String =
    if (value.startsWith(Shortcut.APP_SCHEME)) {
        val id = value.removePrefix(Shortcut.APP_SCHEME)
        store.apps.firstOrNull { it.id == id }?.label ?: id
    } else value

internal fun ruleTitle(r: Rule): String =
    listOf(r.trigger, RulesEditor.wordsOf(r)).joinToString(" ").trim()

private fun ruleSummary(r: Rule): String =
    listOfNotNull(r.description, r.open ?: r.action).joinToString(" · ")
