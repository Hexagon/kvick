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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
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
    const val IMPORT = "import"
    const val NEW_ALIAS = "new-alias"
    const val ALIAS = "alias:"
    const val NEW_RULE = "new-rule"
    const val RULE = "rule:"
}

/**
 * "Your rules": shortcuts and commands as lists, each opening a form, the default commands to take over, import and
 * export, and rules.toml itself as Advanced. Same as on Android; the changes go through [RulesEditor].
 */
@Composable
fun RulesPage(app: App) {
    val draft = app.rulesDraft
    var sub by remember(draft) { mutableStateOf(if (draft != null) Sub.ADVANCED else null) }
    var text by remember(draft) { mutableStateOf(app.store.readRules()) }
    val toList: () -> Unit = { sub = null; app.rulesDraft = null; text = app.store.readRules() }
    var imported by remember { mutableStateOf("") }
    val current = sub
    // Tighter than the other settings pages: lists and forms with many rows.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { when {
        current == Sub.ADVANCED -> AdvancedPage(app, toList)
        current == Sub.IMPORT -> ImportPage(app, text, imported, toList)
        current == Sub.NEW_ALIAS -> AliasForm(app, text, null, toList)
        current?.startsWith(Sub.ALIAS) == true -> AliasForm(app, text, current.removePrefix(Sub.ALIAS), toList)
        current == Sub.NEW_RULE -> RuleForm(app, text, null, toList)
        current?.startsWith(Sub.RULE) == true -> RuleForm(app, text, current.removePrefix(Sub.RULE).toIntOrNull(), toList)
        else -> RulesList(app, text, { text = it }, { imported = it; sub = Sub.IMPORT }) { sub = it }
    } }
}

@Composable
private fun RulesList(app: App, text: String, setText: (String) -> Unit, review: (String) -> Unit, open: (String) -> Unit) {
    Heading("Your rules")
    val file = RulesEditor.read(text)
    if (file == null) {
        val error = runCatching { RuleSet.parse(text) }.exceptionOrNull()?.message.orEmpty()
        Text("Your rules.toml has an error, so the lists cannot be shown. Fix it under Advanced: $error", color = MaterialTheme.colorScheme.error)
        Button(onClick = { open(Sub.ADVANCED) }) { Text("Advanced: rules.toml") }
        return
    }
    Hint("Shortcuts open a link or an app with one word. Commands read the words after a trigger. Yours replace the defaults on this computer.")
    var query by remember { mutableStateOf("") }
    // A search field only once there is something to search.
    if (file.alias.size + file.rule.size > SEARCH_FROM || query.isNotEmpty()) {
        OutlinedTextField(query, { query = it }, label = { Text("Search your rules") }, singleLine = true, modifier = Modifier.width(420.dp))
    }
    val q = query.trim().lowercase()
    fun hit(vararg s: String?) = q.isEmpty() || s.any { it?.lowercase()?.contains(q) == true }

    EditorSection("Shortcuts", "+ Add") { open(Sub.NEW_ALIAS) }
    Column {
        val aliases = file.alias.entries.filter { hit(it.key, it.value) }
        if (aliases.isEmpty()) Empty(if (q.isEmpty()) "None yet. A shortcut is one word, like hn for news.ycombinator.com." else "None.")
        aliases.forEach { (name, value) -> EntryRow(name, aliasLabel(app, value)) { open(Sub.ALIAS + name) } }
    }

    EditorSection("Commands", "+ Add") { open(Sub.NEW_RULE) }
    Column {
        val rules = file.rule.withIndex().filter { (_, r) -> hit(r.trigger, r.pattern, r.args, r.open, r.description) }
        if (rules.isEmpty()) Empty(if (q.isEmpty()) "None yet. A command is a trigger and words, like so kotlin to search Stack Overflow." else "None.")
        rules.forEach { (i, r) -> EntryRow(ruleTitle(r), ruleSummary(r)) { open(Sub.RULE + i) } }
    }

    DefaultCommands(app, text, q, setText)

    EditorSection("Import and export")
    Hint("Move your rules to another device, keep a copy, or add a pack or a friend's rules. You see what a file does before anything is added.")
    TransferButtons(text, file.alias.isNotEmpty() || file.rule.isNotEmpty() || file.defaults.isNotEmpty(), review)

    EditorSection("Advanced")
    Column { EntryRow("rules.toml", "For what the forms do not cover, and for syncing. The forms keep its comments and order.") { open(Sub.ADVANCED) } }
}

private const val SEARCH_FROM = 6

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
    EditorSection("Default commands", if (q.isNotEmpty()) null else if (show) "Hide" else "Show (${byTrigger.size})") { show = !show }
    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    if (!show && q.isEmpty()) return
    Hint("From the rule packs. Take one over to change it: your copy replaces the default on this computer.")
    Column {
        byTrigger.filter { (t, rs) -> q.isEmpty() || t.contains(q) || rs.any { it.second.description?.lowercase()?.contains(q) == true } }
            .forEach { (trigger, rs) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("$trigger · ${rs.first().first}", style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
                        Text(
                            rs.mapNotNull { it.second.description }.distinct().joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                        )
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
}

@OptIn(ExperimentalLayoutApi::class)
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
        supportingText = {
            val stored = RulesEditor.aliasValue(value)
            Text(
                when {
                    value.startsWith(Shortcut.APP_SCHEME) -> aliasLabel(app, value)
                    stored != value.trim() -> "→ $stored"
                    else -> "A link, or part of an app’s name to pick the app."
                },
            )
        },
        singleLine = true, modifier = Modifier.width(560.dp),
    )
    val apps = remember(value, store.apps) {
        if (value.isBlank() || value.contains(':') || value.contains('.')) emptyList()
        else store.apps.map { it to Shortcut.appScore(value, it.label) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(5).map { it.first }
    }
    if (apps.isNotEmpty()) {
        FlowRow(Modifier.width(560.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            apps.forEach { a -> AssistChip(onClick = { value = Shortcut.APP_SCHEME + a.id }, label = { Text(a.label) }) }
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

/**
 * A command: trigger, what it does, the words after the trigger, the link, and commands to try it with, checked as
 * they are typed. A link pasted from a search becomes a template in one click ([RulesEditor.Form.linkFromExample]).
 */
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
    val mono = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)

    BackLink("‹ Your rules", back)
    Heading(if (index == null) "New command" else ruleTitle(form.toRule()))
    OutlinedTextField(
        form.trigger, { form = form.withTrigger(it) },
        label = { Text("Trigger") }, placeholder = { Text("The first word: so") },
        supportingText = if (trigger.isNotEmpty() && store.registry.isReserved(trigger)) {
            { Text("Replaces the default trigger “$trigger” on this computer.") }
        } else null,
        singleLine = true, modifier = Modifier.width(420.dp), textStyle = mono,
    )

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RulesEditor.kinds.forEach { k -> FilterChip(form.kind == k, onClick = { form = form.withKind(k) }, label = { Text(kindLabel(k)) }) }
    }

    OutlinedTextField(
        form.words, { form = form.copy(words = it) },
        label = { Text("Words after the trigger") },
        supportingText = { Text(wordsHint(form.kind)) },
        singleLine = true, modifier = Modifier.width(560.dp), textStyle = mono,
    )
    form.resolve?.let { r -> Hint("Finds ${form.placeholders.firstOrNull().orEmpty()} with the $r resolver (only in rules.toml).") }

    if (form.kind == RulesEditor.OPEN) {
        OutlinedTextField(
            link, { link = it; form = form.copy(open = it.text) },
            label = { Text("Link") },
            placeholder = { Text("https://…") },
            supportingText = { Text("Search on the site and paste the link, and write the same search under Try it: one click puts {q} in its place.") },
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
                    }, label = { Text("${sug.placeholder} for “${sug.words}”") })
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

    Section("Try it")
    form.tests.forEachIndexed { i, t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                t, { v -> form = form.copy(tests = form.tests.toMutableList().also { it[i] = v }) },
                placeholder = { Text(if (trigger.isEmpty()) "so kotlin" else "$trigger …") },
                supportingText = {
                    val c = check.results.firstOrNull { it.first == t.trim() }?.second
                    Text(c?.let { "→ " + it.title + " · " + it.subtitle } ?: "Write a command that uses the rule. It is saved as an example.", maxLines = 2)
                },
                singleLine = true, modifier = Modifier.width(560.dp), textStyle = mono,
            )
            if (form.tests.size > 1) {
                TextButton(onClick = { form = form.copy(tests = form.tests.filterIndexed { j, _ -> j != i }) }) {
                    Text("✕", Modifier.clearAndSetSemantics { contentDescription = "Remove $t" })
                }
            }
        }
    }
    TextButton(onClick = { form = form.copy(tests = form.tests + (if (trigger.isEmpty()) "" else "$trigger ")) }) { Text("+ Add a command to try") }

    OutlinedTextField(
        form.description, { form = form.copy(description = it) },
        label = { Text("Description (optional)") },
        singleLine = true, modifier = Modifier.width(560.dp),
    )

    // What is wrong shows once the form is changed, not on an empty new form.
    (listOfNotNull(error) + check.problems.takeIf { form != start }.orEmpty()).forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    FormButtons(
        canSave = check.ok && form != start,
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

/** Save, Cancel, and Delete, which asks once more before it deletes. */
@Composable
private fun FormButtons(canSave: Boolean, onSave: () -> Unit, onDelete: (() -> Unit)?, onCancel: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onSave, enabled = canSave) { Text("Save") }
        OutlinedButton(onClick = onCancel) { Text("Cancel") }
        if (onDelete != null) {
            TextButton(onClick = { if (confirm) onDelete() else confirm = true }) {
                Text(if (confirm) "Click again to delete" else "Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
internal fun BackLink(text: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp)) { Text(text) }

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
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun Empty(text: String) = Text(text, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun wordsHint(kind: String) = when (kind) {
    Actions.TIMER -> "{duration} reads 10m, 1h30 or 90s."
    Actions.ALARM -> "{time} reads 7, 7:30 or 7pm; {label...} is the rest, as the alarm notice's label."
    Actions.SETTINGS -> "{page...} finds a Windows settings page by name."
    else -> "{q} is one word, {q...} the rest, {n:int} a number. Other text is typed as is."
}

private fun kindLabel(kind: String) = when (kind) {
    Actions.TIMER -> "Timer"
    Actions.ALARM -> "Alarm"
    Actions.SETTINGS -> "Settings page"
    else -> "Link"
}

private fun aliasLabel(app: App, value: String): String =
    if (value.startsWith(Shortcut.APP_SCHEME)) {
        val id = value.removePrefix(Shortcut.APP_SCHEME)
        app.store.apps.firstOrNull { it.id == id }?.label ?: id
    } else value

private fun ruleTitle(r: Rule): String =
    listOf(r.trigger, r.pattern ?: r.args?.let { Pattern.fromArgs(it).source }.orEmpty()).joinToString(" ").trim()

private fun ruleSummary(r: Rule): String = listOfNotNull(r.description, r.open ?: r.action).joinToString(" · ")
