package io.github.hexagon.kvick.core

import kotlin.math.ln
import kotlin.math.min

/**
 * The engine: from what is typed to ranked candidates. Pure and fast (no I/O); the app supplies the rules, the
 * resolvers' data and the usage history.
 */
class Kvick(
    val rules: RuleSet,
    private val resolvers: Map<String, Resolver> = emptyMap(),
    val usage: Usage = Usage(),
    /** The installed apps, for `juice` → JuiceSSH and for shortcuts to apps. */
    private val apps: () -> List<InstalledApp> = { emptyList() },
    /** The default triggers, which a shortcut may not take. */
    val registry: Registry? = null,
) {
    fun suggest(input: String, now: Long, limit: Int = 8): List<Candidate> {
        val text = input.trim()
        if (text.isEmpty()) return recent(now, limit)
        val found = mutableListOf<Candidate>()
        found += Shortcut.candidates(text, this, apps(), registry)
        found += link(text)
        found += Answer.candidates(text)
        found += aliases(text)
        found += ruleMatches(text, now)
        found += setupRows(text)
        found += appMatches(text)
        found += history(text, now)
        val ranked = found.mapNotNull(::openable)
            .map { it.copy(score = it.score + boost(it.target.key, text, now)) }
            .groupBy { sameTarget(it.target) }
            // Keep the best score, but the most specific source: a rule found again through history is a rule.
            .map { (_, same) -> same.maxBy { it.score }.copy(source = same.minOf { it.source }) }
            .sortedByDescending { it.score }
            .take(limit - 1)
        return ranked + webSearch(text)
    }

    /** [c], or a row that says why a link in the rules is not opened ([Links]); null for an earlier use of one. */
    private fun openable(c: Candidate): Candidate? = when {
        !blocked(c.target) -> c
        c.source == Candidate.Source.HISTORY -> null
        else -> c.copy(subtitle = Links.BLOCKED_MESSAGE, target = Target.Notice(Links.BLOCKED_MESSAGE))
    }

    private fun blocked(t: Target) = t is Target.Open && Links.kind(t.uri) == Links.Kind.BLOCKED

    /**
     * What makes two candidates the same row: their key, with the host in lower case, and all of a GitHub link, where
     * owner and repository are not case-sensitive. So `github.com/hexagon/croner` from the history and
     * `github.com/Hexagon/croner` from the repository index are one row.
     */
    private fun sameTarget(t: Target): String {
        if (t !is Target.Open) return t.key
        val m = URL_HOST.find(t.uri) ?: return t.key
        val host = m.groupValues[2].lowercase()
        val rest = t.uri.substring(m.range.last + 1)
        return m.groupValues[1].lowercase() + host + if (host == "github.com" || host == "www.github.com") rest.lowercase() else rest
    }

    /**
     * What the user last typed for [candidate], if it came from their history: the empty input box shows it as the
     * placeholder over its preselected row, so the box says what Enter will run (`gh kvick` over hexagon/kvick).
     */
    fun lastInput(candidate: Candidate): String? =
        if (candidate.source == Candidate.Source.HISTORY) usage.entries[candidate.target.key]?.inputs?.firstOrNull() else null

    /** The best candidate, as Enter runs it. */
    fun top(input: String, now: Long): Candidate? = suggest(input, now, 2).firstOrNull()

    fun record(input: String, candidate: Candidate, now: Long) = if (candidate.target is Target.Copy) this else Kvick(rules, resolvers, usage.record(input, candidate, now), apps, registry)

    /** The same engine with other rules: for checking a rule before it is added. */
    fun withRules(other: RuleSet) = Kvick(other, resolvers, usage, apps, registry)

    private fun aliases(text: String): List<Candidate> {
        val lower = text.lowercase()
        return rules.aliases.filterKeys { it.startsWith(lower) }.mapNotNull { (name, written) ->
            val value = RulesEditor.aliasValue(written)
            val score = if (name == lower) 100.0 else 40.0 + 10.0 * lower.length / name.length
            if (value.startsWith(Shortcut.APP_SCHEME)) {
                val id = value.removePrefix(Shortcut.APP_SCHEME)
                val label = apps().firstOrNull { it.id == id }?.label ?: return@mapNotNull null // not installed
                Candidate(name, label, Target.App(id), score, Candidate.Source.ALIAS)
            } else {
                Candidate(name, display(value), Target.Open(value), score, Candidate.Source.ALIAS)
            }
        }
    }

    /** A typed link, `example.com/x` or `https://…`: opens it in the default browser (or the app that takes it). */
    private fun link(text: String): List<Candidate> {
        val uri = url(text) ?: return emptyList()
        return listOf(Candidate("Open ${display(uri)}", "Link", Target.Open(uri), 95.0, Candidate.Source.COMMAND))
    }

    /** `gh …` before the GitHub user name is set: a row that opens the github pack's settings. Below real results. */
    private fun setupRows(text: String): List<Candidate> {
        val trigger = text.substringBefore(' ').lowercase()
        if (trigger in rules.overridden) return emptyList()
        return rules.unsetRequired[trigger].orEmpty().map { (pack, st) ->
            Candidate("Set up “$trigger”: ${st.title}", st.description.ifBlank { "Opens the settings of the $pack pack" }, Target.Configure(pack), 45.0, Candidate.Source.COMMAND)
        }.distinctBy { it.title }
    }

    /** Installed apps whose name starts with what is typed, word by word or run together. Below a rule's match. */
    private fun appMatches(text: String): List<Candidate> = apps()
        .map { it to Shortcut.appScore(text, it.label) }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .take(5)
        .map { (a, s) -> Candidate(a.label, "App", Target.App(a.id), 50.0 + 35.0 * s, Candidate.Source.APP) }

    private fun ruleMatches(text: String, now: Long): List<Candidate> {
        val trigger = text.substringBefore(' ').lowercase()
        val args = text.substringAfter(' ', "")
        val out = mutableListOf<Candidate>()
        for (cr in rules.rules) {
            if (cr.rule.trigger.lowercase() != trigger) continue
            val captured = cr.pattern.match(args) ?: continue
            val base = 80.0 + min(cr.pattern.specificity, 15)
            out += expand(cr, captured, base, now)
        }
        return out
    }

    private fun expand(cr: CompiledRule, captured: Map<String, List<String>>, base: Double, now: Long): List<Candidate> {
        val rule = cr.rule
        val values = rules.defaults.mapValues { listOf(it.value) } + captured
        if (rule.action == Actions.TIMER) {
            val words = captured.values.firstOrNull() ?: return emptyList()
            val secs = Duration.seconds(words.joinToString("")) ?: return emptyList()
            return listOf(Candidate("Timer ${Duration.format(secs)}", rule.description ?: "Start a timer", Target.Timer(secs), base))
        }
        if (rule.action == Actions.ALARM) {
            val timeSlot = cr.pattern.placeholders.firstOrNull { it.type == Placeholder.Type.TIME } ?: return emptyList()
            val (h, m) = ClockTime.parse(captured[timeSlot.name].orEmpty().joinToString("")) ?: return emptyList()
            val label = captured.filterKeys { it != timeSlot.name }.values.flatten().joinToString(" ").ifEmpty { null }
            val title = "Alarm ${ClockTime.format(h, m)}" + (label?.let { " – $it" } ?: "")
            return listOf(Candidate(title, rule.description ?: "Set an alarm", Target.Alarm(h, m, label), base))
        }
        if (rule.action == Actions.SETTINGS) return settings(captured.values.firstOrNull().orEmpty(), rule, base)
        val open = rule.open ?: return emptyList()
        val resolver = rule.resolve?.let { resolvers[it] }
        val slot = cr.resolved
        if (rule.resolve != null && slot != null) {
            val words = captured[slot.name] ?: return emptyList()
            val resolved = resolver?.resolve(words, rules.defaults) ?: emptyList()
            // The five best, counting how often each was chosen: a repository used every day is not cut for
            // five that only match as well.
            return resolved.take(50).mapNotNull { r ->
                val uri = fillOrNull(open, values + (slot.name to listOf(r.value)), setOf(slot.name)) ?: return@mapNotNull null
                Candidate(r.label, display(uri), Target.Open(uri), base - 10.0 * (1.0 - r.score))
            }.sortedByDescending { it.score + 8.0 * ln(1.0 + usage.frecency(it.target.key, now)) }.take(5)
        }
        val uri = fillOrNull(open, values) ?: return emptyList()
        return listOf(Candidate(display(uri), rule.description ?: rule.trigger, Target.Open(uri), base))
    }

    /** `s` → the settings; `s hotspot` → that page; `s juicessh` → the app's info page. Unknown: the main settings. */
    private fun settings(words: List<String>, rule: Rule, base: Double): List<Candidate> {
        val desc = rule.description ?: "Settings"
        if (words.isEmpty()) return listOf(Candidate("Settings", desc, Target.Settings(SettingsPages.MAIN), base))
        val text = words.joinToString(" ")
        val pages = SettingsPages.match(words).map { (p, s) ->
            Candidate(p.title, desc, Target.Settings(p.id), base - 10.0 * (1.0 - s))
        }
        val appInfo = apps().map { it to Shortcut.appScore(text, it.label) }.filter { it.second > 0 }.map { (a, s) ->
            Candidate("App info: ${a.label}", desc, Target.Settings(SettingsPages.APP + a.id), base - 1.0 - 10.0 * (1.0 - s))
        }
        val found = (pages + appInfo).sortedByDescending { it.score }.take(5)
        return found.ifEmpty { listOf(Candidate("Settings", desc, Target.Settings(SettingsPages.MAIN), base - 20.0)) }
    }

    private fun fillOrNull(template: String, values: Map<String, List<String>>, raw: Set<String> = emptySet()) =
        try { Template.fill(template, values, raw + rules.defaults.keys) } catch (_: RulesException) { null }

    /** Earlier results whose typed input or title starts with what is typed now. */
    private fun history(text: String, now: Long): List<Candidate> = usage.entries.values.mapNotNull { e ->
        val byInput = usage.inputMatch(e.target.key, text)
        val byTitle = if (Fuzzy.prefixWords(text, e.title)) 0.5 else 0.0
        val m = maxOf(byInput, byTitle)
        if (m == 0.0) null else Candidate(e.title, e.subtitle, e.target, 50.0 + 30.0 * m, Candidate.Source.HISTORY)
    }

    private fun recent(now: Long, limit: Int): List<Candidate> = usage.entries.values
        .filter { !blocked(it.target) }
        .map { Candidate(it.title, it.subtitle, it.target, usage.frecency(it.target.key, now), Candidate.Source.HISTORY) }
        .sortedByDescending { it.score }
        .take(limit)

    private fun boost(key: String, text: String, now: Long): Double =
        8.0 * ln(1.0 + usage.frecency(key, now)) + 15.0 * usage.inputMatch(key, text)

    private fun webSearch(text: String): Candidate {
        val words = mapOf("q" to text.split(Regex("\\s+")))
        val uri = rules.defaults["search_url"]?.let { Template.fill(it, words) }?.takeIf { Links.kind(it) != Links.Kind.BLOCKED }
            ?: Template.fill("https://www.google.com/search?q={q|join:+}", words)
        return Candidate("Search the web for “$text”", display(uri), Target.Open(uri), 0.0, Candidate.Source.SEARCH)
    }

    companion object {
        fun display(uri: String) = uri.removePrefix("https://").removePrefix("http://").removePrefix("www.")

        private val SCHEME = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
        private val URL_HOST = Regex("^(https?://)([^/?#]+)", RegexOption.IGNORE_CASE)
        private val HOST = Regex(
            "^(localhost|\\d{1,3}(\\.\\d{1,3}){3}|([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z][a-z0-9-]{1,23})(:\\d{1,5})?([/?#]\\S*)?$",
            RegexOption.IGNORE_CASE,
        )

        /**
         * The link [text] is, or null: `https://…` and `http://…` as typed, and a bare host (`example.com/x`,
         * `kvick.56k.guru`, `localhost:8080`, `192.168.1.1`) with https:// (http:// for localhost and addresses).
         */
        fun url(text: String): String? {
            val t = text.trim()
            if (t.isEmpty() || t.any { it.isWhitespace() }) return null
            if (SCHEME.matches(t)) return t
            val m = HOST.matchEntire(t) ?: return null
            val host = m.groupValues[1]
            val local = host.equals("localhost", ignoreCase = true) || host.first().isDigit() && host.all { it.isDigit() || it == '.' }
            if (local && !host.equals("localhost", true) && host.split('.').any { it.toInt() > 255 }) return null
            return (if (local) "http://" else "https://") + t
        }
    }
}
