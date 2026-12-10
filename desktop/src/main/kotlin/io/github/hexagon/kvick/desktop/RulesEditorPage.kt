package io.github.hexagon.kvick.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.hexagon.kvick.core.Actions
import io.github.hexagon.kvick.core.Pattern
import io.github.hexagon.kvick.core.Rule
import io.github.hexagon.kvick.core.RuleSet
import io.github.hexagon.kvick.core.RulesEditor
import io.github.hexagon.kvick.core.RulesException
import io.github.hexagon.kvick.core.Shortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object Sub {
    const val ADVANCED = "advanced"
    const val NEW_ALIAS = "new-alias"
    const val ALIAS = "alias:"
    const val NEW_RULE = "new-rule"
    const val RULE = "rule:"
}

/**
 * "Your rules": shortcuts and commands as lists, each opening a form, the default commands to take over, and
 * rules.toml itself as Advanced. Same as on Android; the changes go through [RulesEditor].
 */
@Composable
fun RulesPage(app: App) {
    val draft = app.rulesDraft
    var sub by remember(draft) { mutableStateOf(if (draft != null) Sub.ADVANCED else null) }
    var text by remember(draft) { mutableStateOf(app.store.readRules()) }
    val toList: () -> Unit = { sub = null; app.rulesDraft = null; text = app.store.readRules() }
    val current = sub
    when {
        current == Sub.ADVANCED -> AdvancedPage(app, toList)
        current == Sub.NEW_ALIAS -> AliasForm(app, text, null, toList)
        current?.startsWith(Sub.ALIAS) == true -> AliasForm(app, text, current.removePrefix(Sub.ALIAS), toList)
        current == Sub.NEW_RULE -> RuleForm(app, text, null, toList)
        current?.startsWith(Sub.RULE) == true -> RuleForm(app, text, current.removePrefix(Sub.RULE).toIntOrNull(), toList)
        else -> RulesList(app, text, { text = it }) { sub = it }
    }
}

@Composable
private fun RulesList(app: App, text: String, setText: (String) -> Unit, open: (String) -> Unit) {
    Heading("Your rules")
    val file = RulesEditor.read(text)
    if (file == null) {
        val error = runCatching { RuleSet.parse(text) }.exceptionOrNull()?.message.orEmpty()
        Text("Your rules.toml has an error, so the lists cannot be shown. Fix it under Advanced: $error", color = MaterialTheme.colorScheme.error)
        Button(onClick = { open(Sub.ADVANCED) }) { Text("Advanced: rules.toml") }
        return
    }
    Hint("Your own shortcuts and commands. A trigger you define here replaces the default one on this computer. Click one to change it.")
    var query by remember { mutableStateOf("") }
    OutlinedTextField(query, { query = it }, label = { Text("Search your rules") }, singleLine = true, modifier = Modifier.width(420.dp))
    val q = query.trim().lowercase()
    fun hit(vararg s: String?) = q.isEmpty() || s.any { it?.lowercase()?.contains(q) == true }

    EditorSection("Shortcuts", "One word that opens a link or an app.")
    Column {
        HorizontalDivider()
        val aliases = file.alias.entries.filter { hit(it.key, it.value) }
        if (aliases.isEmpty()) Empty()
        aliases.forEach { (name, value) -> EntryRow(name, aliasLabel(app, value)) { open(Sub.ALIAS + name) } }
    }
    OutlinedButton(onClick = { open(Sub.NEW_ALIAS) }) { Text("+ Add a shortcut") }

    EditorSection("Commands", "A trigger and the words after it, and what they do.")
    Column {
        HorizontalDivider()
        val rules = file.rule.withIndex().filter { (_, r) -> hit(r.trigger, r.pattern, r.args, r.open, r.description) }
        if (rules.isEmpty()) Empty()
        rules.forEach { (i, r) -> EntryRow(ruleTitle(r), ruleSummary(r)) { open(Sub.RULE + i) } }
    }
    OutlinedButton(onClick = { open(Sub.NEW_RULE) }) { Text("+ Add a command") }

    DefaultCommands(app, text, q, setText)

    EditorSection("Advanced", "rules.toml itself, for what the forms do not cover and for syncing. The forms keep your comments and order.")
    OutlinedButton(onClick = { open(Sub.ADVANCED) }) { Text("rules.toml") }
}

@Composable
private fun DefaultCommands(app: App, text: String, q: String, setText: (String) -> Unit) {
    val store = app.store
    val own = RulesEditor.read(text)?.rule.orEmpty().map { it.trigger.lowercase() }.toSet()
    val packs = store.packs.filter { it.pack?.name !in store.settings.disabledPacks }
    val byTrigger = packs.flatMap { p -> p.rule.map { p.pack?.name.orEmpty() to it } }
        .filter { it.second.trigger.lowercase() !in own }
        .groupBy { it.second.trigger.lowercase() }
    var show by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    EditorSection("Default commands", "From the rule packs. Take one over to change it: your copy replaces the default on this computer.")
    if (!show && q.isEmpty()) {
        OutlinedButton(onClick = { show = true }) { Text("Show default commands (${byTrigger.size})") }
    } else {
        Column {
            HorizontalDivider()
            byTrigger.filter { (t, rs) -> q.isEmpty() || t.contains(q) || rs.any { it.second.description?.lowercase()?.contains(q) == true } }
                .forEach { (trigger, rs) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("$trigger · ${rs.first().first}", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
                            Hint(rs.mapNotNull { it.second.description }.distinct().joinToString(" · "))
                        }
                        TextButton(onClick = {
                            message = runCatching { RulesEditor.takeOver(text, packs, trigger) }.fold(
                                { out -> store.saveRules(out) ?: "Copied “$trigger” to your commands.".also { setText(out) } },
                                { it.message },
                            )
                        }) { Text("Take over") }
                    }
                    HorizontalDivider()
                }
        }
        if (q.isEmpty()) TextButton(onClick = { show = false }) { Text("Hide default commands") }
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
}

@Composable
private fun AliasForm(app: App, text: String, old: String?, back: () -> Unit) {
    val store = app.store
    val file = RulesEditor.read(text) ?: run { LaunchedEffect(Unit) { back() }; return }
    var name by remember { mutableStateOf(old.orEmpty()) }
    var value by remember { mutableStateOf(old?.let { file.alias[it] }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { store.loadApps() } }

    BackLink("‹ Your rules", back)
    Heading(old ?: "New shortcut")
    OutlinedTextField(
        name, { name = it; error = null },
        label = { Text("Name") }, placeholder = { Text("What you type, one word: hn") },
        singleLine = true, modifier = Modifier.width(420.dp),
    )
    OutlinedTextField(
        value, { value = it; error = null },
        label = { Text("Opens") },
        supportingText = { Text(if (value.startsWith(Shortcut.APP_SCHEME)) aliasLabel(app, value) else "A link, or the name of an app to pick it.") },
        singleLine = true, modifier = Modifier.width(560.dp),
    )
    val apps = remember(value, store.apps) {
        if (value.isBlank() || value.contains(':') || value.contains('.')) emptyList()
        else store.apps.map { it to Shortcut.appScore(value, it.label) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(5).map { it.first }
    }
    if (apps.isNotEmpty()) {
        Section("Apps")
        Column(Modifier.width(560.dp)) {
            apps.forEach { a ->
                Text(a.label, Modifier.fillMaxWidth().clickable { value = Shortcut.APP_SCHEME + a.id }.padding(vertical = 8.dp))
                HorizontalDivider()
            }
        }
    }
    val problem = RulesEditor.aliasProblem(text, old, name, value, store.registry).takeIf { name.isNotBlank() }
    (error ?: problem)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    FormButtons(
        canSave = name.isNotBlank() && problem == null,
        onSave = {
            error = runCatching { RulesEditor.setAlias(text, old, name, value) }.fold({ store.saveRules(it) }, { it.message })
            if (error == null) back()
        },
        onDelete = old?.let { o ->
            {
                error = runCatching { RulesEditor.removeAlias(text, o) }.fold({ store.saveRules(it) }, { it.message })
                if (error == null) back()
            }
        },
        onCancel = back,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleForm(app: App, text: String, index: Int?, back: () -> Unit) {
    val store = app.store
    val file = RulesEditor.read(text) ?: run { LaunchedEffect(Unit) { back() }; return }
    val start = remember { index?.let { file.rule.getOrNull(it) }?.let(RulesEditor.Form::of) ?: RulesEditor.Form(tests = listOf("")) }
    var form by remember { mutableStateOf(start) }
    var link by remember { mutableStateOf(TextFieldValue(start.open)) }
    var error by remember { mutableStateOf<String?>(null) }
    val check = remember(form, text) { RulesEditor.check(text, index, form) { store.engineFor(it) } }
    val trigger = form.trigger.trim().lowercase()

    BackLink("‹ Your rules", back)
    Heading(if (index == null) "New command" else ruleTitle(form.toRule()))
    OutlinedTextField(
        form.trigger, { form = form.copy(trigger = it.trim()) },
        label = { Text("Trigger") }, placeholder = { Text("The first word: so") },
        supportingText = { if (trigger.isNotEmpty() && store.registry.isReserved(trigger)) Text("Replaces the default trigger “$trigger” on this computer.") },
        singleLine = true, modifier = Modifier.width(420.dp),
    )

    Section("Does")
    Column {
        RulesEditor.kinds.forEach { k ->
            Row(
                Modifier.selectable(form.kind == k, onClick = {
                    val words = if (form.words == RulesEditor.defaultWords(form.kind) || form.words.isBlank()) RulesEditor.defaultWords(k) else form.words
                    form = form.copy(kind = k, words = words)
                }).padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(form.kind == k, onClick = null)
                Text(kindLabel(k), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }

    OutlinedTextField(
        form.words, { form = form.copy(words = it) },
        label = { Text("Words after the trigger") },
        supportingText = { Text("{q} is one word, {q...} the rest, {n:int} a number. Other text must be typed as is.") },
        singleLine = true, modifier = Modifier.width(560.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
    )
    form.resolve?.let { r -> Hint("Finds ${form.placeholders.firstOrNull().orEmpty()} with the $r resolver (only in rules.toml).") }

    if (form.kind == RulesEditor.OPEN) {
        OutlinedTextField(
            link, { link = it; form = form.copy(open = it.text) },
            label = { Text("Link") },
            supportingText = { Text("Click a word to put it in the link. {q|join:+} joins the words with +.") },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
        if (form.placeholders.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

    OutlinedTextField(
        form.description, { form = form.copy(description = it) },
        label = { Text("Description (optional)") },
        singleLine = true, modifier = Modifier.width(560.dp),
    )

    Section("Try it")
    Hint("Commands that use the rule. They are saved as its examples.")
    form.tests.forEachIndexed { i, t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                t, { v -> form = form.copy(tests = form.tests.toMutableList().also { it[i] = v }) },
                label = { Text("Command") },
                placeholder = { Text(if (trigger.isEmpty()) "so kotlin" else "$trigger …") },
                supportingText = {
                    val c = check.results.firstOrNull { it.first == t.trim() }?.second
                    Text(c?.let { it.title + " · " + it.subtitle } ?: "Nothing yet")
                },
                singleLine = true, modifier = Modifier.width(560.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            )
            if (form.tests.size > 1) TextButton(onClick = { form = form.copy(tests = form.tests.filterIndexed { j, _ -> j != i }) }) { Text("✕") }
        }
    }
    TextButton(onClick = { form = form.copy(tests = form.tests + (if (trigger.isEmpty()) "" else "$trigger ")) }) { Text("+ Add a command to try") }

    (listOfNotNull(error) + check.problems).forEach { Text(it, color = MaterialTheme.colorScheme.error) }
    FormButtons(
        canSave = check.ok,
        onSave = {
            error = check.text?.let { store.saveRules(it) }
            if (error == null) back()
        },
        onDelete = index?.let { i ->
            {
                error = try {
                    store.saveRules(RulesEditor.removeRule(text, i))
                } catch (e: RulesException) {
                    e.message
                }
                if (error == null) back()
            }
        },
        onCancel = back,
    )
}

@Composable
private fun AdvancedPage(app: App, back: () -> Unit) {
    val uri = LocalUriHandler.current
    val draft = app.rulesDraft
    var rules by remember(draft) { mutableStateOf(draft ?: app.store.readRules()) }
    var state by remember(draft) {
        mutableStateOf(if (draft != null) "A draft rule is at the end. Change its link, then Save; go back without saving to drop it." else null)
    }
    BackLink("‹ Your rules", back)
    Heading("rules.toml")
    Hint("The file itself, for what the forms do not cover and for syncing. The same file works on Android.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = {
            state = app.store.saveRules(rules) ?: "✓ Saved"
            if (state == "✓ Saved") app.rulesDraft = null
        }) { Text("Save") }
        OutlinedButton(onClick = { uri.openUri("https://kvick.56k.guru/rules/") }) { Text("Syntax") }
    }
    state?.let { Text(it, color = if (it.startsWith("✓")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
    OutlinedTextField(
        rules,
        { rules = it; state = null },
        modifier = Modifier.fillMaxWidth().heightIn(min = 420.dp),
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
    )
}

@Composable
private fun FormButtons(canSave: Boolean, onSave: () -> Unit, onDelete: (() -> Unit)?, onCancel: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onSave, enabled = canSave) { Text("Save") }
        OutlinedButton(onClick = onCancel) { Text("Cancel") }
        if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun BackLink(text: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp)) { Text(text) }

@Composable
private fun EntryRow(title: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

@Composable
private fun EditorSection(title: String, text: String) {
    Column(Modifier.padding(top = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Hint(text)
    }
}

@Composable
private fun Empty() = Text("None yet.", Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun kindLabel(kind: String) = when (kind) {
    Actions.TIMER -> "Starts a timer ({duration})"
    Actions.ALARM -> "Shows an alarm notice ({time}, the rest is its label)"
    Actions.SETTINGS -> "Opens a settings page ({page...})"
    else -> "Opens a link"
}

private fun aliasLabel(app: App, value: String): String =
    if (value.startsWith(Shortcut.APP_SCHEME)) {
        val id = value.removePrefix(Shortcut.APP_SCHEME)
        app.store.apps.firstOrNull { it.id == id }?.label ?: id
    } else value

private fun ruleTitle(r: Rule): String =
    listOf(r.trigger, r.pattern ?: r.args?.let { Pattern.fromArgs(it).source }.orEmpty()).joinToString(" ").trim()

private fun ruleSummary(r: Rule): String = listOfNotNull(r.description, r.open ?: r.action).joinToString(" · ")
