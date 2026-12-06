package io.github.hexagon.kvick.core

/**
 * A language model on the device. Implementations live in the apps (Gemini Nano through ML Kit on Android, for
 * example); everything that decides what the model may do lives here, so every platform behaves the same.
 *
 * The model is never on the path from keystroke to results. It is used in two places only:
 *
 * 1. [choose]: after Enter, when the best results are too close to call ([isUncertain]). The model only picks
 *    one of the candidates the rules produced; it cannot add a target of its own.
 * 2. When nothing matched, on the user's request ("Make a rule"):
 *    - [rewriteShortcut]: if the command asks for a shortcut in its own words ("make j open my ssh app"), the model
 *      rewrites it as `add <app or link> as <name>`. Kvick puts that in the input box, where [Shortcut] reads it
 *      like anything typed and the user presses Enter to add it.
 *    - otherwise [proposeRule]: the model writes a rule; [RuleCheck] verifies it (it parses, its examples pass, it
 *      answers the input, it does not take a default trigger, it only opens web or map links) and the user sees the
 *      rule and its result before it is added to their rules.toml.
 */
fun interface LocalModel {
    /** The model's answer to [prompt], or null if it is not available. */
    suspend fun complete(prompt: String): String?
}

object Assist {
    /** How close the two best results must be, in score, for Enter to ask the model. */
    const val UNCERTAIN_GAP = 6.0

    /**
     * Whether Enter should ask the model: two or more real results (not the web search) whose scores are within
     * [UNCERTAIN_GAP], and the best one not an exact alias, and not something the user chose for this input before.
     */
    fun isUncertain(candidates: List<Candidate>, input: String, usage: Usage): Boolean {
        if (candidates.firstOrNull()?.source == Candidate.Source.COMMAND) return false
        val real = candidates.filter { it.source != Candidate.Source.SEARCH && it.source != Candidate.Source.COMMAND }
        if (real.size < 2) return false
        val (a, b) = real
        if (a.source == Candidate.Source.ALIAS && a.score >= 100.0) return false
        if (usage.inputMatch(a.target.key, input) >= 1.0) return false
        return a.score - b.score < UNCERTAIN_GAP
    }

    /** Asks the model to pick among the (at most 5) best candidates. Null when it gives no clear answer. */
    suspend fun choose(model: LocalModel, input: String, candidates: List<Candidate>): Candidate? {
        val options = candidates.filter { it.source != Candidate.Source.SEARCH && it.source != Candidate.Source.COMMAND }.take(5)
        if (options.size < 2) return options.firstOrNull()
        val answer = model.complete(choosePrompt(input, options)) ?: return null
        val n = Regex("\\d+").find(answer)?.value?.toIntOrNull() ?: return null
        return options.getOrNull(n - 1)
    }

    fun choosePrompt(input: String, options: List<Candidate>): String = buildString {
        appendLine("A user typed a short command into a phone launcher. Which result did they most likely mean?")
        appendLine("Command: $input")
        appendLine("Results:")
        options.forEachIndexed { i, c -> appendLine("${i + 1}. ${c.title} (${c.subtitle})") }
        append("Answer with the number only.")
    }

    /**
     * Asks the model for a rule that handles [input], and checks it. The model only names the link, with {q} where the
     * rest of the command goes: a small model gets TOML wrong (it puts the example in args, for one), so Kvick writes
     * the rule itself with [ruleFromLink].
     */
    suspend fun proposeRule(model: LocalModel, input: String, rules: RuleSet, registry: Registry): RuleCheck.Result {
        val answer = model.complete(rulePrompt(input))
            ?: return RuleCheck.Result(null, null, listOf("The on-device model is not available."))
        val toml = ruleFromLink(input, answer)
            ?: return RuleCheck.Result(null, null, listOf("The model did not answer with an https:// link."))
        return RuleCheck.check(toml, input, rules, registry)
    }

    fun rulePrompt(input: String): String = buildString {
        appendLine("A user typed a command into a phone launcher. The first word names a web site or service, the rest is")
        appendLine("what to open or look up there. Which https link opens it? Write {q} where the rest of the command goes.")
        appendLine("To search in an app, use the web address it opens.")
        appendLine("Examples:")
        appendLine("so kotlin flow -> https://stackoverflow.com/search?q={q}")
        appendLine("pypi requests -> https://pypi.org/project/{q}/")
        appendLine("imdb the matrix -> https://www.imdb.com/find/?q={q}")
        appendLine("play maps -> https://play.google.com/store/search?q={q}")
        appendLine("Command: $input")
        append("Answer with the link only.")
    }

    /** Separators a link may use between words, the most likely first. */
    private val SEPARATORS = listOf("+", "%20", "-", "_", " ")

    /**
     * The rule for [input] from the first https link in [answer]: the first word is the trigger, the rest of the words
     * go where the link has a placeholder (any `{…}`), or, if it has none, where the link already has those words.
     * The command itself is the example. Null without a link.
     */
    fun ruleFromLink(input: String, answer: String): String? {
        // Quotes and backslashes would break the TOML; RuleCheck then reports that the rule does not match.
        val words = input.trim().split(Regex("\\s+")).map { w -> w.filter { it != '"' && it != '\\' } }.filter { it.isNotEmpty() }
        val trigger = words.firstOrNull()?.lowercase() ?: return null
        val command = (listOf(trigger) + words.drop(1)).joinToString(" ")
        val rest = words.drop(1)
        var link = Regex("https://[^\\s\"'`<>\\\\]+").find(answer)?.value?.trimEnd('.', ',', ';') ?: return null
        link = link.replace(Regex("\\{[^}]*}"), "{q}")
        var sep: String? = null
        if (rest.isNotEmpty() && "{q}" !in link) {
            for (s in SEPARATORS) {
                val i = link.indexOf(rest.joinToString(s), ignoreCase = true)
                if (i > 0) {
                    link = link.substring(0, i) + "{q}" + link.substring(i + rest.joinToString(s).length)
                    sep = s
                    break
                }
            }
        }
        if (rest.isEmpty()) link = link.replace("{q}", "")
        val q = link.indexOf("{q}")
        if (q >= 0) {
            val join = sep ?: if (link.lastIndexOf('?', q) >= 0) "+" else "-"
            val placeholder = if (join == "-") "{q}" else "{q|join:$join}"
            link = link.substring(0, q) + placeholder + link.substring(q + 3).replace("{q}", "")
        }
        val host = link.removePrefix("https://").substringBefore('/')
        fun rule(example: String) = buildString {
            appendLine("[[rule]]")
            appendLine("trigger = \"$trigger\"")
            if (rest.isNotEmpty()) appendLine("args = \"q...\"")
            appendLine("open = \"$link\"")
            appendLine("description = \"Open $host\"")
            append("examples = [{ input = \"$command\", open = \"$example\" }]")
        }
        // The example's link is what the engine makes of the command, so it passes; RuleCheck shows it to the user.
        val got = try {
            Kvick(RuleSet(emptyList(), listOf(RuleSet.parse(rule(link))))).top(command, 0)
        } catch (e: RulesException) {
            null
        }
        return rule((got?.target as? Target.Open)?.uri ?: link)
    }

    /** How many installed app names the shortcut prompt lists, at most. */
    const val MAX_APPS_IN_PROMPT = 150

    /**
     * If [input] asks for a shortcut in other words, the same request as `add <what> as <name>`, checked by
     * [Shortcut.parse]; null when it does not, or the model gives no usable answer.
     */
    suspend fun rewriteShortcut(model: LocalModel, input: String, apps: List<InstalledApp>): String? {
        val answer = model.complete(shortcutPrompt(input, apps)) ?: return null
        val line = answer.lines().map { it.trim().trim('`', '"', '.') }.firstOrNull { it.isNotEmpty() } ?: return null
        val req = Shortcut.parse(line) ?: return null
        return "add ${closestApp(req.what, apps)} as ${req.name}"
    }

    /**
     * The model's name for an app as the phone names it: "Google Play Store" is "Play Store" on most phones. Kept as
     * is when an app already matches it, or no label shares a word with it.
     */
    fun closestApp(what: String, apps: List<InstalledApp>): String {
        if (apps.isEmpty() || apps.any { Shortcut.appScore(what, it.label) > 0 }) return what
        val asked = words(what)
        return apps.map { it.label to words(it.label).count { w -> w in asked } }
            .filter { it.second > 0 }
            .maxWithOrNull(compareBy<Pair<String, Int>> { it.second }.thenBy { -it.first.length })
            ?.first ?: what
    }

    private fun words(s: String): Set<String> =
        s.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.length >= 3 && it != "add" }.toSet()

    fun shortcutPrompt(input: String, apps: List<InstalledApp>): String = buildString {
        appendLine("A user typed a command into a phone launcher. Does it ask to create a shortcut word that opens an app or a")
        appendLine("web page? If it does, answer with one line: add <app name or link> as <word>")
        appendLine("Use the app's name exactly as in the list. If it does not, answer: no")
        appendLine("A word that searches something (it is followed by search terms) is not a shortcut: answer no.")
        appendLine("Examples:")
        appendLine("make j open juicessh -> add JuiceSSH as j")
        appendLine("lägg till spotify som sp -> add Spotify as sp")
        appendLine("let hn be news.ycombinator.com -> add news.ycombinator.com as hn")
        appendLine("use yt and a search term to search youtube -> no")
        appendLine("so compose state -> no")
        if (apps.isNotEmpty()) appendLine("Installed apps: " + promptApps(input, apps).joinToString(", "))
        appendLine("Command: $input")
        append("Answer:")
    }

    /** The app names for the prompt: those that share a word with [input] first, so a long list is not cut before them. */
    fun promptApps(input: String, apps: List<InstalledApp>): List<String> {
        val asked = words(input)
        return apps.map { it.label }.distinct().sorted()
            .sortedByDescending { label -> words(label).any { w -> asked.any { it.startsWith(w) || w.startsWith(it) } } }
            .take(MAX_APPS_IN_PROMPT)
    }

    /** The TOML in a model's answer, with or without a ``` fence. */
    fun extractToml(answer: String): String {
        // [\s\S] rather than DOT_MATCHES_ALL, which is not on every platform.
        val fence = Regex("```(?:toml)?\\s*\\n([\\s\\S]*?)```").find(answer)
        return (fence?.groupValues?.get(1) ?: answer).trim()
    }
}

/** Verifies a rule before it can be added to the user's rules. */
object RuleCheck {
    data class Result(
        val toml: String?,
        /** What the input gives with the rule added: shown to the user before they accept. */
        val preview: Candidate?,
        val problems: List<String>,
    ) {
        val ok get() = problems.isEmpty() && toml != null
    }

    private val ALLOWED_SCHEMES = listOf("https://", "geo:")

    fun check(toml: String, input: String, rules: RuleSet, registry: Registry): Result {
        val file = try {
            RuleSet.parse(toml)
        } catch (e: RulesException) {
            return Result(toml, null, listOf("Not a valid rule: ${e.message}"))
        }
        val problems = mutableListOf<String>()
        if (file.rule.size != 1) problems += "Expected exactly one rule, got ${file.rule.size}."
        if (file.pack != null || file.alias.isNotEmpty() || file.defaults.isNotEmpty()) {
            problems += "Only a rule may be added, not a pack, aliases or defaults."
        }
        val rule = file.rule.firstOrNull() ?: return Result(toml, null, problems)
        val trigger = rule.trigger.lowercase()
        if (registry.isReserved(trigger)) problems += "'$trigger' is a default trigger; Kvick will not replace it on its own."
        if (rules.rules.any { it.rule.trigger.lowercase() == trigger }) problems += "'$trigger' is already in use."
        if (!input.trim().lowercase().startsWith("$trigger ") && input.trim().lowercase() != trigger) {
            problems += "The rule's trigger '$trigger' is not the first word of the command."
        }
        val open = rule.open
        if (open != null && ALLOWED_SCHEMES.none { open.startsWith(it) }) problems += "Only https:// and geo: links are allowed."
        if (rule.examples.isEmpty()) problems += "The rule has no examples."

        // Run it: the examples must pass, and the command must give this rule's result first.
        val withRule = RuleSet(rules.packsAndUser.first, rules.packsAndUser.second + file)
        val engine = Kvick(withRule)
        for (ex in rule.examples) {
            val got = engine.top(ex.input, 0)?.target
            val want: Target? = ex.open?.let { Target.Open(it) } ?: ex.seconds?.let { Target.Timer(it) }
                ?: ex.page?.let { Target.Settings(it) }
                ?: ex.time?.let { t -> ClockTime.parse(t)?.let { (h, m) -> Target.Alarm(h, m) } }
            if (got != want) problems += "Example '${ex.input}' gives ${got?.key ?: "nothing"}, not ${want?.key}."
        }
        val preview = engine.top(input, 0)
        if (preview == null || preview.source != Candidate.Source.RULE) problems += "The rule does not match '$input'."
        return Result(toml, preview, problems)
    }
}
