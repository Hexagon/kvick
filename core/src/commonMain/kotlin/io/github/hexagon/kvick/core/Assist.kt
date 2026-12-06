package io.github.hexagon.kvick.core

/**
 * A language model on the device. Implementations live in the apps (Gemini Nano through ML Kit on Android, for
 * example); everything that decides what the model may do lives here, so every platform behaves the same.
 *
 * The model is never on the path from keystroke to results. It is used in two places only:
 *
 * 1. [choose]: after Enter, when the best results are too close to call ([isUncertain]). The model only picks
 *    one of the candidates the rules produced; it cannot add a target of its own.
 * 2. [proposeRule]: when nothing matched, on the user's request. The model writes a rule; [RuleCheck] verifies it
 *    (it parses, its examples pass, it answers the input, it does not take a default trigger, it only opens web or
 *    map links) and the user sees the rule and its result before it is added to their rules.toml.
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
        val real = candidates.filter { it.source != Candidate.Source.SEARCH }
        if (real.size < 2) return false
        val (a, b) = real
        if (a.source == Candidate.Source.ALIAS && a.score >= 100.0) return false
        if (usage.inputMatch(a.target.key, input) >= 1.0) return false
        return a.score - b.score < UNCERTAIN_GAP
    }

    /** Asks the model to pick among the (at most 5) best candidates. Null when it gives no clear answer. */
    suspend fun choose(model: LocalModel, input: String, candidates: List<Candidate>): Candidate? {
        val options = candidates.filter { it.source != Candidate.Source.SEARCH }.take(5)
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

    /** Asks the model for a rule that handles [input], and checks it. */
    suspend fun proposeRule(model: LocalModel, input: String, rules: RuleSet, registry: Registry): RuleCheck.Result {
        val answer = model.complete(rulePrompt(input, rules, registry))
            ?: return RuleCheck.Result(null, null, listOf("The on-device model is not available."))
        return RuleCheck.check(extractToml(answer), input, rules, registry)
    }

    fun rulePrompt(input: String, rules: RuleSet, registry: Registry): String = buildString {
        appendLine("Write one rule for Kvick, a phone launcher, so that the command below opens what the user wants.")
        appendLine("Command: $input")
        appendLine()
        appendLine("Rules are TOML. The first word of a command is the trigger. Placeholders: {name} is one word,")
        appendLine("{name...} the rest of the words, {n:int} a number. In open, {q|join:+} joins words with +;")
        appendLine("without a filter words are joined with -. Example:")
        appendLine("[[rule]]")
        appendLine("trigger = \"so\"")
        appendLine("args = \"q...\"")
        appendLine("open = \"https://stackoverflow.com/search?q={q|join:+}\"")
        appendLine("description = \"Search Stack Overflow\"")
        appendLine("examples = [{ input = \"so kotlin flow\", open = \"https://stackoverflow.com/search?q=kotlin+flow\" }]")
        appendLine()
        appendLine("Use the first word of the command as the trigger. It must not be one of these, which are taken:")
        appendLine((registry.triggers.keys + rules.rules.map { it.rule.trigger }).distinct().sorted().joinToString(" "))
        appendLine("Only https:// links. Include the command itself as an example.")
        append("Answer with the TOML only.")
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
            if (got != want) problems += "Example '${ex.input}' gives ${got?.key ?: "nothing"}, not ${want?.key}."
        }
        val preview = engine.top(input, 0)
        if (preview == null || preview.source != Candidate.Source.RULE) problems += "The rule does not match '$input'."
        return Result(toml, preview, problems)
    }
}
