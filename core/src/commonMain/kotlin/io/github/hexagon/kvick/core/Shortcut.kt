package io.github.hexagon.kvick.core

/** An app installed on the device, as the platform lists it. [id] is what starts it (the package on Android). */
data class InstalledApp(val label: String, val id: String)

/**
 * `add juicessh as j`: a shortcut from a word to an app, a link or what a command gives. Shortcuts are aliases in
 * the user's rules.toml (`j = "app:com.sonelli.juicessh"`), so they can be edited or removed like any rule.
 *
 * This is deterministic. The on-device model only helps with free phrasing: it rewrites "make j open my ssh app"
 * into this form ([Assist.rewriteShortcut]), and the result is checked here like anything typed.
 */
object Shortcut {
    const val APP_SCHEME = "app:"
    const val SCORE = 200.0

    private val GRAMMAR = Regex("^(?:add|lägg till|lagg till)\\s+(.+?)\\s+(?:as|som)\\s+(\\S+)$", RegexOption.IGNORE_CASE)
    private val LINK = Regex("^(https?://)?[\\w-]+(\\.[\\w-]+)+(/\\S*)?$")
    private val NAME = Regex("^[\\p{L}\\p{N}_-]+$")
    private val BARE_KEY = Regex("^[A-Za-z0-9_-]+$")

    data class Request(val what: String, val name: String)

    /** `add <what> as <name>`, or null. Not when the user's own rules define the first word as a trigger. */
    fun parse(input: String, rules: RuleSet? = null): Request? {
        val m = GRAMMAR.find(input.trim()) ?: return null
        val first = input.trim().substringBefore(' ').lowercase()
        if (rules != null && rules.rules.any { it.rule.trigger.lowercase() == first }) return null
        return Request(m.groupValues[1].trim(), m.groupValues[2].lowercase())
    }

    /** What [what] can mean, best first: installed apps by name, a link, or the result of a command. */
    fun targets(what: String, engine: Kvick, apps: List<InstalledApp>): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        apps.map { it to appScore(what, it.label) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(3)
            .forEach { (a, _) -> out += "$APP_SCHEME${a.id}" to a.label }
        if (LINK.matches(what)) {
            val uri = if (what.startsWith("http")) what.replaceFirst("http://", "https://") else "https://$what"
            out += uri to Kvick.display(uri)
        }
        val top = engine.top(what, 0)
        val open = top?.target as? Target.Open
        if (top != null && open != null && top.source != Candidate.Source.SEARCH && out.none { it.first == open.uri }) {
            out += open.uri to top.title
        }
        return out
    }

    /** Why [name] cannot be a new shortcut, or null if it can. */
    fun problem(name: String, rules: RuleSet, registry: Registry?): String? = when {
        !NAME.matches(name) -> "A shortcut is one word of letters and digits."
        registry?.isReserved(name) == true -> "“$name” is a default trigger. Pick another name, or take it over yourself in your rules.toml."
        rules.rules.any { it.rule.trigger.lowercase() == name } -> "“$name” is already a trigger in your rules."
        name in rules.aliases -> "“$name” is already a shortcut. Change or remove it in your rules.toml."
        else -> null
    }

    /** The rows for `add … as …`: one per meaning, or one that says why it cannot be added. */
    fun candidates(input: String, engine: Kvick, apps: List<InstalledApp>, registry: Registry?): List<Candidate> {
        val req = parse(input, engine.rules) ?: return emptyList()
        val problem = problem(req.name, engine.rules, registry)
        if (problem != null) return listOf(Candidate("Can’t add “${req.name}”", problem, Target.Notice(problem), SCORE, Candidate.Source.COMMAND))
        val targets = targets(req.what, engine, apps)
        if (targets.isEmpty()) {
            val msg = "No app or link called “${req.what}”."
            return listOf(Candidate("Can’t add “${req.name}”", msg, Target.Notice(msg), SCORE, Candidate.Source.COMMAND))
        }
        return targets.mapIndexed { i, (value, label) ->
            Candidate("Add “${req.name}” → $label", "Typing ${req.name} will open $label", Target.AddAlias(req.name, value, label), SCORE - i, Candidate.Source.COMMAND)
        }
    }

    /** [rules] (the text of rules.toml) with the alias added to its `[alias]` table, or a new one at the end. */
    fun addAlias(rules: String, name: String, value: String, comment: String? = null): String {
        val key = if (BARE_KEY.matches(name)) name else "\"${escape(name)}\""
        val entry = listOfNotNull(comment?.let { "# $it" }, "$key = \"${escape(value)}\"")
        val lines = rules.lines().toMutableList()
        val i = lines.indexOfFirst { it.trim() == "[alias]" }
        if (i >= 0) {
            lines.addAll(i + 1, entry)
            return lines.joinToString("\n")
        }
        return rules.trimEnd() + "\n\n[alias]\n" + entry.joinToString("\n") + "\n"
    }

    /**
     * Without an on-device model, "Make a rule" opens the user's rules with a draft to fill in: for one word an alias,
     * otherwise a rule with the first word as the trigger. The link is a placeholder; nothing is saved until the user
     * edits and saves. A trigger that is taken gets a free name, so the draft never shadows a default.
     */
    fun draft(input: String, rulesText: String, rules: RuleSet, registry: Registry?): String {
        val words = input.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val first = words.firstOrNull()?.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.orEmpty().ifEmpty { "my" }
        var name = first
        var n = 2
        while (problem(name, rules, registry) != null) name = "$first${n++}"
        if (words.size <= 1) {
            return addAlias(rulesText, name, "https://", "Draft from Kvick: put the link $name should open between the quotes, then Save.")
        }
        val example = (listOf(name) + words.drop(1)).joinToString(" ")
        return rulesText.trimEnd() + """
            |
            |
            |# Draft from Kvick for "${input.trim()}": change the link in open (and in the example), then Save.
            |# {q|join:+} is the rest of the words, joined with +.
            |[[rule]]
            |trigger = "$name"
            |args = "q..."
            |open = "https://example.com/search?q={q|join:+}"
            |examples = [{ input = "$example", open = "https://example.com/search?q=${words.drop(1).joinToString("+")}" }]
            |""".trimMargin()
    }

    /** How well what is typed names an app, 0 to 1: words as prefixes of the label's words, or of the label run together. */
    fun appScore(text: String, label: String): Double {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return 0.0
        val compactText = words.joinToString("").lowercase().filter { it.isLetterOrDigit() }
        val compactLabel = label.lowercase().filter { it.isLetterOrDigit() }
        val compact = when {
            compactText.isEmpty() -> 0.0
            compactText == compactLabel -> 1.0
            compactLabel.startsWith(compactText) -> 0.4 + 0.5 * compactText.length / compactLabel.length
            else -> 0.0
        }
        return maxOf(Fuzzy.score(words, label.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")), compact)
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
