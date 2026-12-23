package io.github.hexagon.kvick.core

/**
 * The rule editor in the settings: lists the user's shortcuts (`[alias]`) and rules, and changes one at a time in
 * the text of rules.toml. Everything outside the entry that changes stays as it was: comments, order and blank
 * lines. rules.toml stays the truth; the raw file is still there as Advanced.
 *
 * Each change is checked by parsing the result: if the text has a form the editor cannot change line by line (an
 * inline `alias = { … }` table, a multi-line string that looks like a header), it throws [RulesException] and the
 * file is left to Advanced.
 */
object RulesEditor {
    /** The kinds of rule the form offers: a link, or one of [Actions]. */
    const val OPEN = "open"
    val kinds = listOf(OPEN, Actions.TIMER, Actions.ALARM, Actions.SETTINGS)

    /** The words a new rule of [kind] starts with: what that kind reads. */
    fun defaultWords(kind: String) = when (kind) {
        Actions.TIMER -> "{duration}"
        Actions.ALARM -> "{time} {label...}"
        Actions.SETTINGS -> "{page...}"
        else -> "{q...}"
    }

    private val PLACEHOLDER = Regex("\\{[^}]*\\}")
    private val HEADER = Regex("^\\s*\\[\\[?\\s*([A-Za-z0-9_.-]+)\\s*\\]\\]?\\s*(#.*)?$")
    private val KEY = Regex("^\\s*(?:\"((?:[^\"\\\\]|\\\\.)*)\"|([A-Za-z0-9_-]+))\\s*=")
    private val BARE_KEY = Regex("^[A-Za-z0-9_-]+$")

    /** The user's file, or null when it does not parse (then only Advanced can fix it). Never throws. */
    fun read(text: String): RulesFile? = try {
        if (text.isBlank()) RulesFile() else RuleSet.parse(text)
    } catch (_: Exception) {
        null
    }

    /** The words of [rule] as the form shows them: its pattern, or its `args` as a pattern; as written if they do not parse. */
    fun wordsOf(rule: Rule): String = rule.pattern ?: rule.args?.let { a ->
        try { Pattern.fromArgs(a).source } catch (_: Exception) { a }
    } ?: ""

    // ---- Shortcuts ----

    /** Why [name] → [value] cannot be saved (in place of [old], or as a new shortcut), or null if it can. */
    fun aliasProblem(text: String, old: String?, name: String, value: String, registry: Registry?): String? {
        val file = read(text) ?: return "Your rules.toml has an error. Fix it under Advanced first."
        if (value.isBlank()) return "Write what the shortcut opens: a link, or app: and an app."
        val others = file.copy(alias = file.alias.filterKeys { it != old })
        return Shortcut.problem(name.trim().lowercase(), RuleSet(emptyList(), listOf(others)), registry.takeIf { name.trim().lowercase() != old?.lowercase() })
    }

    /** [text] with the shortcut [old] replaced by [name] → [value], or with a new one when [old] is null. */
    fun setAlias(text: String, old: String?, name: String, rawValue: String): String {
        val file = read(text) ?: throw RulesException("Your rules.toml has an error.")
        val key = name.trim().lowercase()
        val value = aliasValue(rawValue)
        val out = if (old == null) {
            Shortcut.addAlias(text, key, value.trim())
        } else {
            val lines = text.lines().toMutableList()
            val i = aliasLine(lines, old) ?: throw RulesException("Could not find the shortcut “$old”. Change it under Advanced.")
            lines[i] = lines[i].takeWhile { it.isWhitespace() } + "${tomlKey(key)} = ${str(value.trim())}"
            lines.joinToString("\n")
        }
        val want = LinkedHashMap(file.alias).apply { if (old != null) remove(old); put(key, value.trim()) }
        return verify(out) { it.alias == want && it.rule == file.rule }
    }

    /** What a shortcut stores for [value]: `example.com` as `https://example.com`, anything else as typed. */
    fun aliasValue(value: String): String {
        val v = value.trim()
        if (v.startsWith(Shortcut.APP_SCHEME) || v.contains("://")) return v
        return Kvick.url(v) ?: v
    }

    /** [text] without the shortcut [name]. */
    fun removeAlias(text: String, name: String): String {
        val file = read(text) ?: throw RulesException("Your rules.toml has an error.")
        val lines = text.lines().toMutableList()
        val i = aliasLine(lines, name) ?: throw RulesException("Could not find the shortcut “$name”. Remove it under Advanced.")
        lines.removeAt(i)
        return verify(lines.joinToString("\n")) { it.alias == file.alias - name && it.rule == file.rule }
    }

    private fun aliasLine(lines: List<String>, name: String): Int? = keyLine(lines, "alias", name)

    private fun tableHeader(lines: List<String>, table: String): Int =
        lines.indexOfFirst { HEADER.matchEntire(it)?.let { m -> m.groupValues[1] == table && !it.trim().startsWith("[[") } == true }

    /** The line of [name] in the table [table], or null. */
    private fun keyLine(lines: List<String>, table: String, name: String): Int? {
        val start = tableHeader(lines, table)
        if (start < 0) return null
        for (i in start + 1 until lines.size) {
            if (HEADER.matches(lines[i])) return null
            val m = KEY.find(lines[i]) ?: continue
            val key = m.groupValues[2].ifEmpty { unescape(m.groupValues[1]) }
            if (key == name) return i
        }
        return null
    }

    // ---- Defaults ----

    /** [text] with [key] set to [value] in `[defaults]`: in place, or added to the table, or in a new one at the end. */
    fun setDefault(text: String, key: String, value: String): String {
        val file = read(text) ?: throw RulesException("Your rules.toml has an error.")
        val entry = "${tomlKey(key)} = ${str(value)}"
        val lines = text.lines().toMutableList()
        val at = keyLine(lines, "defaults", key)
        val header = tableHeader(lines, "defaults")
        val out = when {
            at != null -> { lines[at] = entry; lines.joinToString("\n") }
            header >= 0 -> { lines.add(header + 1, entry); lines.joinToString("\n") }
            else -> text.trimEnd().let { if (it.isEmpty()) "" else "$it\n\n" } + "[defaults]\n$entry\n"
        }
        return verify(out) { it.defaults == file.defaults + (key to value) && it.alias == file.alias && it.rule == file.rule }
    }

    // ---- Rules ----

    /** A rule as the form edits it. [words] is the pattern (`{q...}`); [args] is kept when the words did not change. */
    data class Form(
        val trigger: String = "",
        val words: String = "{q...}",
        val kind: String = OPEN,
        val open: String = "",
        val description: String = "",
        /** Commands to try the rule with; saved as its examples, with what they give. */
        val tests: List<String> = emptyList(),
        /** Kept as they are: the form has no fields for them. */
        val resolve: String? = null,
        val args: String? = null,
    ) {
        /** The placeholders in [words], to put into the link; empty while the words do not parse. */
        val placeholders: List<String>
            get() = try { Pattern(words).placeholders.map { it.name } } catch (_: Exception) { emptyList() }

        /**
         * The form with the trigger [t]: the commands to try follow it, so renaming `so` to `st` turns `so kotlin`
         * into `st kotlin`, and a first empty command becomes `st `.
         */
        fun withTrigger(t: String): Form {
            val old = trigger.trim().lowercase()
            val new = t.trim().lowercase()
            val moved = tests.map { test ->
                val words = test.trimStart()
                when {
                    words.isEmpty() || old.isNotEmpty() && words.lowercase() == old -> if (new.isEmpty()) "" else "$new "
                    old.isNotEmpty() && words.lowercase().startsWith("$old ") -> if (new.isEmpty()) words.substringAfter(' ') else "$new " + words.substringAfter(' ')
                    else -> test
                }
            }
            return copy(trigger = t.trim(), tests = moved)
        }

        /** The form as [kind]: the words follow the kind unless the user changed them. */
        fun withKind(k: String): Form {
            val keep = words.isNotBlank() && words != defaultWords(kind)
            return copy(kind = k, words = if (keep) words else defaultWords(k))
        }

        /**
         * A link with a placeholder in place of the words a command to try puts there: with the words `{q...}`, the
         * command `so kotlin flow` and the link `https://stackoverflow.com/search?q=kotlin+flow`, the link
         * `https://stackoverflow.com/search?q={q|join:+}`. One placeholder at a time, the longest value first; null
         * when each is in the link already or its words are not. So a link copied from the browser after a search
         * becomes the rule's link in a tap.
         */
        fun linkFromExample(): LinkSuggestion? {
            if (kind != OPEN) return null
            return try { suggestLink() } catch (_: Exception) { null }
        }

        private fun suggestLink(): LinkSuggestion? {
            val pattern = try { Pattern(words) } catch (_: RulesException) { return null }
            val present = Template.names(open).toSet()
            val taken = PLACEHOLDER.findAll(open).map { it.range }.toList()
            val t = trigger.trim().lowercase()
            for (test in tests) {
                val args = test.trim().takeIf { it.lowercase().startsWith("$t ") }?.substringAfter(' ') ?: continue
                val captured = pattern.match(args) ?: continue
                val slots = pattern.placeholders.filter { it.name !in present }
                for (p in slots.sortedByDescending { captured[it.name].orEmpty().joinToString(" ").length }) {
                    val ws = captured[p.name].orEmpty().ifEmpty { continue }
                    val seps = if (ws.size == 1) listOf("-") else listOf("+", "%20", "-", "_")
                    for (sep in seps) {
                        val found = ws.joinToString(sep) { Template.encode(it) }
                        var i = open.indexOf(found, ignoreCase = true)
                        while (i >= 0 && taken.any { i <= it.last && i + found.length > it.first }) i = open.indexOf(found, i + 1, ignoreCase = true)
                        if (i < 0) continue
                        val ph = if (sep == "-") "{${p.name}}" else "{${p.name}|join:$sep}"
                        return LinkSuggestion(ws.joinToString(" "), ph, open.replaceRange(i, i + found.length, ph))
                    }
                }
            }
            return null
        }

        fun toRule(examples: List<Example> = emptyList()): Rule {
            val keepArgs = args != null && wordsOf(Rule(trigger = trigger, args = args)) == words.trim()
            return Rule(
                trigger = trigger.trim().lowercase(),
                args = if (keepArgs) args else null,
                pattern = if (keepArgs) null else words.trim().takeIf { it.isNotEmpty() },
                resolve = resolve,
                open = if (kind == OPEN) open.trim() else null,
                action = if (kind == OPEN) null else kind,
                description = description.trim().takeIf { it.isNotEmpty() },
                examples = examples,
            )
        }

        companion object {
            fun of(rule: Rule) = Form(
                trigger = rule.trigger,
                words = wordsOf(rule),
                kind = rule.action ?: OPEN,
                open = rule.open.orEmpty(),
                description = rule.description.orEmpty(),
                tests = rule.examples.map { it.input }.ifEmpty { listOf("") },
                resolve = rule.resolve,
                args = rule.args,
            )
        }
    }

    /** [placeholder] in place of [words] makes [link]. */
    data class LinkSuggestion(val words: String, val placeholder: String, val link: String)

    /** What [form] would save: the new text of rules.toml, what each test gives, and what is wrong. */
    data class Check(val text: String?, val results: List<Pair<String, Candidate?>>, val problems: List<String>) {
        val ok get() = problems.isEmpty() && text != null
    }

    /**
     * Checks [form] as rule number [index] (or a new rule when null) of [text]. Each test runs in the engine
     * [engineFor] builds from the changed file, and must be matched by a rule. Saving needs at least one test, and
     * the tests become the rule's examples with what they give, so the examples always describe the rule.
     */
    fun check(text: String, index: Int?, form: Form, engineFor: (String) -> Kvick): Check = try {
        checkOrThrow(text, index, form, engineFor)
    } catch (e: Exception) {
        // A half-typed rule must never close the app: what went wrong is shown in the form instead.
        Check(null, emptyList(), listOf(e.message ?: "Not a valid rule."))
    }

    private fun checkOrThrow(text: String, index: Int?, form: Form, engineFor: (String) -> Kvick): Check {
        val problems = mutableListOf<String>()
        val trigger = form.trigger.trim().lowercase()
        if (trigger.isEmpty() || trigger.any { it.isWhitespace() }) problems += "The trigger is one word."
        if (form.kind == OPEN && form.open.isBlank()) problems += "Write the link the rule opens."
        val tests = form.tests.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (tests.isEmpty()) problems += "Write a command to try the rule with."
        for (t in tests) {
            if (t.lowercase() != trigger && !t.lowercase().startsWith("$trigger ")) problems += "“$t” does not start with the trigger “$trigger”."
        }
        if (problems.isNotEmpty() && trigger.isEmpty()) return Check(null, emptyList(), problems)

        val engine = try {
            engineFor(setRule(text, index, form.toRule()))
        } catch (e: RulesException) {
            return Check(null, emptyList(), problems + (e.message ?: "Not a valid rule."))
        }
        val results = tests.map { it to engine.top(it, 0) }
        val examples = mutableListOf<Example>()
        for ((t, c) in results) {
            val ex = if (c?.source == Candidate.Source.RULE) example(t, c.target) else null
            if (ex == null) problems += "No rule matches “$t”. Check the words after the trigger." else examples += ex
        }
        val out = try {
            setRule(text, index, form.toRule(examples))
        } catch (e: RulesException) {
            return Check(null, results, problems + (e.message ?: "Not a valid rule."))
        }
        return Check(out, results, problems)
    }

    private fun example(input: String, target: Target): Example? = when (target) {
        is Target.Open -> Example(input, open = target.uri)
        is Target.Timer -> Example(input, action = Actions.TIMER, seconds = target.seconds)
        is Target.Alarm -> Example(input, action = Actions.ALARM, time = ClockTime.format(target.hour, target.minute))
        is Target.Settings -> Example(input, action = Actions.SETTINGS, page = target.page)
        else -> null
    }

    /** [text] with rule number [index] replaced by [rule], or [rule] added at the end when [index] is null. */
    fun setRule(text: String, index: Int?, rule: Rule): String {
        val file = read(text) ?: throw RulesException("Your rules.toml has an error.")
        val out = if (index == null) {
            text.trimEnd().let { if (it.isEmpty()) "" else "$it\n\n" } + toToml(rule) + "\n"
        } else {
            val lines = text.lines().toMutableList()
            val (from, to) = ruleBlock(lines, index)
            repeat(to - from + 1) { lines.removeAt(from) }
            lines.addAll(from, toToml(rule).lines())
            lines.joinToString("\n")
        }
        val want = if (index == null) file.rule + rule else file.rule.toMutableList().also { it[index] = rule }
        return verify(out) { it.rule == want && it.alias == file.alias }
    }

    /** [text] without rule number [index]. */
    fun removeRule(text: String, index: Int): String {
        val file = read(text) ?: throw RulesException("Your rules.toml has an error.")
        val lines = text.lines().toMutableList()
        val (from, to) = ruleBlock(lines, index)
        repeat(to - from + 1) { lines.removeAt(from) }
        // No run of blank lines where the rule was.
        while (from < lines.size && from > 0 && lines[from].isBlank() && lines[from - 1].isBlank()) lines.removeAt(from)
        return verify(lines.joinToString("\n")) { it.rule == file.rule.filterIndexed { i, _ -> i != index } && it.alias == file.alias }
    }

    /**
     * [text] with the rules of the default trigger [trigger] copied from [packs] to the end, so the user can change
     * them. A trigger in the user's rules replaces all of the packs' rules for it, so all of them are copied.
     */
    fun takeOver(text: String, packs: List<RulesFile>, trigger: String): String {
        var out = text
        packs.forEach { p ->
            p.rule.filter { it.trigger.equals(trigger, ignoreCase = true) }.forEach { r -> out = setRule(out, null, r) }
        }
        return out
    }

    /** Lines [from, to] of rule number [index]: its `[[rule]]` header to its last value, without trailing comments. */
    private fun ruleBlock(lines: List<String>, index: Int): Pair<Int, Int> {
        val headers = lines.indices.filter { HEADER.matches(lines[it]) }
        val starts = headers.filter { lines[it].trim().startsWith("[[") && HEADER.matchEntire(lines[it])!!.groupValues[1] == "rule" }
        val from = starts.getOrNull(index) ?: throw RulesException("Could not find rule ${index + 1}. Change it under Advanced.")
        var to = (headers.firstOrNull { it > from } ?: lines.size) - 1
        while (to > from && (lines[to].isBlank() || lines[to].trim().startsWith("#"))) to--
        return from to to
    }

    /** One rule as TOML, in the order of the syntax page. */
    fun toToml(rule: Rule): String = buildString {
        appendLine("[[rule]]")
        appendLine("trigger = ${str(rule.trigger)}")
        rule.args?.let { appendLine("args = ${str(it)}") }
        rule.pattern?.let { appendLine("pattern = ${str(it)}") }
        rule.resolve?.let { appendLine("resolve = ${str(it)}") }
        rule.open?.let { appendLine("open = ${str(it)}") }
        rule.action?.let { appendLine("action = ${str(it)}") }
        rule.description?.let { appendLine("description = ${str(it)}") }
        if (rule.examples.isNotEmpty()) {
            appendLine("examples = [")
            rule.examples.forEach { ex ->
                val fields = listOfNotNull(
                    "input = ${str(ex.input)}",
                    ex.open?.let { "open = ${str(it)}" },
                    ex.action?.let { "action = ${str(it)}" },
                    ex.seconds?.let { "seconds = $it" },
                    ex.time?.let { "time = ${str(it)}" },
                    ex.page?.let { "page = ${str(it)}" },
                )
                appendLine("  { ${fields.joinToString(", ")} },")
            }
            appendLine("]")
        }
    }.trimEnd()

    private fun verify(text: String, ok: (RulesFile) -> Boolean): String {
        val parsed = try {
            RuleSet.parse(text)
        } catch (e: RulesException) {
            throw RulesException("The change would break rules.toml (${e.message}). Make it under Advanced.")
        }
        if (!ok(parsed)) throw RulesException("rules.toml has a form the editor cannot change. Make the change under Advanced.")
        return text
    }

    private fun tomlKey(k: String) = if (BARE_KEY.matches(k)) k else str(k)

    /** A TOML basic string. */
    fun str(s: String): String = buildString {
        append('"')
        s.forEach { c ->
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\t' -> append("\\t")
                '\r' -> append("\\r")
                else -> if (c < ' ') append("\\u" + c.code.toString(16).padStart(4, '0')) else append(c)
            }
        }
        append('"')
    }

    private fun unescape(s: String) = s.replace("\\\"", "\"").replace("\\\\", "\\")
}
