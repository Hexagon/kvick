package io.github.hexagon.kvick.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RulesEditorTest {
    private val text = """
        |# My rules
        |[defaults]
        |github_owner = "hexagon"
        |
        |[alias]
        |# the news
        |hn = "https://news.ycombinator.com"
        |"my-site" = "https://example.com" # mine
        |
        |# Stack Overflow
        |[[rule]]
        |trigger = "so"
        |args = "q..."
        |open = "https://stackoverflow.com/search?q={q|join:+}"
        |
        |# Timers
        |[[rule]]
        |trigger = "tt"
        |pattern = "{duration}"
        |action = "timer"
        |examples = [
        |  { input = "tt 5m", action = "timer", seconds = 300 },
        |]
        |""".trimMargin()

    private val registry = Registry(mapOf("t" to RegisteredTrigger("everyday", "Timer", "2026-12-06")))
    private val engineFor = { t: String -> Kvick(RuleSet(emptyList(), listOf(RuleSet.parse(t)))) }

    @Test fun changesAnAliasAndKeepsTheRest() {
        val out = RulesEditor.setAlias(text, "hn", "hn", "https://hn.algolia.com")
        assertEquals(text.replace("hn = \"https://news.ycombinator.com\"", "hn = \"https://hn.algolia.com\""), out)
        val renamed = RulesEditor.setAlias(text, "my-site", "me", "https://example.com")
        assertTrue("me = \"https://example.com\"" in renamed)
        assertFalse("my-site" in renamed)
        assertTrue("# the news" in renamed && "# Stack Overflow" in renamed)
    }

    @Test fun addsAndRemovesAliases() {
        val added = RulesEditor.setAlias(text, null, "Cr", "https://github.com/hexagon/croner")
        assertEquals("https://github.com/hexagon/croner", RulesEditor.read(added)!!.alias["cr"])
        val removed = RulesEditor.removeAlias(text, "hn")
        assertEquals(setOf("my-site"), RulesEditor.read(removed)!!.alias.keys)
        assertTrue("# the news" in removed)
        assertEquals(2, RulesEditor.read(removed)!!.rule.size)
    }

    @Test fun aliasProblems() {
        assertTrue(RulesEditor.aliasProblem(text, null, "hn", "https://x.example", registry) != null)
        assertTrue(RulesEditor.aliasProblem(text, null, "t", "https://x.example", registry) != null)
        assertTrue(RulesEditor.aliasProblem(text, null, "so", "https://x.example", registry) != null)
        assertTrue(RulesEditor.aliasProblem(text, null, "x", " ", registry) != null)
        assertNull(RulesEditor.aliasProblem(text, "hn", "hn", "https://x.example", registry))
        assertNull(RulesEditor.aliasProblem(text, null, "lobsters", "https://lobste.rs", registry))
    }

    @Test fun editsARuleInPlace() {
        val form = RulesEditor.Form.of(RulesEditor.read(text)!!.rule[0]).copy(open = "https://duckduckgo.com/?q={q|join:+}+site:stackoverflow.com", tests = listOf("so kotlin flow"))
        assertEquals("{q...}", form.words)
        val check = RulesEditor.check(text, 0, form, engineFor)
        assertTrue(check.ok, check.problems.toString())
        val out = check.text!!
        val rule = RulesEditor.read(out)!!.rule[0]
        assertEquals("q...", rule.args) // unchanged words keep args
        assertEquals("https://duckduckgo.com/?q=kotlin+flow+site:stackoverflow.com", rule.examples.single().open)
        assertTrue(out.startsWith("# My rules"))
        assertTrue("# Timers\n[[rule]]\ntrigger = \"tt\"" in out)
        assertEquals(RulesEditor.read(text)!!.rule[1], RulesEditor.read(out)!!.rule[1])
    }

    @Test fun addsANewRuleAndChecksTheTests() {
        val form = RulesEditor.Form(trigger = "mdn", open = "https://developer.mozilla.org/search?q={q|join:+}", tests = listOf("mdn fetch api"))
        assertEquals(listOf("q"), form.placeholders)
        val check = RulesEditor.check(text, null, form, engineFor)
        assertTrue(check.ok, check.problems.toString())
        assertEquals(Target.Open("https://developer.mozilla.org/search?q=fetch+api"), check.results.single().second?.target)
        assertEquals(3, RulesEditor.read(check.text!!)!!.rule.size)

        assertFalse(RulesEditor.check(text, null, form.copy(tests = emptyList()), engineFor).ok)
        assertFalse(RulesEditor.check(text, null, form.copy(tests = listOf("so x")), engineFor).ok)
        assertFalse(RulesEditor.check(text, null, form.copy(words = "{n:int}", tests = listOf("mdn abc")), engineFor).ok)
        assertFalse(RulesEditor.check(text, null, form.copy(words = "{q"), engineFor).ok)
    }

    @Test fun actionsBecomeExamples() {
        val form = RulesEditor.Form(trigger = "wake", kind = Actions.ALARM, words = RulesEditor.defaultWords(Actions.ALARM), tests = listOf("wake 6:30 gym"))
        val check = RulesEditor.check(text, null, form, engineFor)
        assertTrue(check.ok, check.problems.toString())
        val rule = RulesEditor.read(check.text!!)!!.rule.last()
        assertEquals(Example("wake 6:30 gym", action = "alarm", time = "06:30"), rule.examples.single())
        assertNull(rule.open)
    }

    @Test fun removesARule() {
        val out = RulesEditor.removeRule(text, 0)
        assertEquals(listOf("tt"), RulesEditor.read(out)!!.rule.map { it.trigger })
        assertEquals(2, RulesEditor.read(out)!!.alias.size)
        assertTrue("# Timers" in out)
    }

    @Test fun takesOverADefaultTrigger() {
        val pack = RuleSet.parse("[pack]\nname = \"p\"\n\n[[rule]]\ntrigger = \"w\"\nargs = \"q...\"\nopen = \"https://w.example/{q}\"\n\n[[rule]]\ntrigger = \"w\"\npattern = \"x\"\nopen = \"https://w.example/x\"")
        val out = RulesEditor.takeOver(text, listOf(pack), "w")
        assertEquals(listOf("so", "tt", "w", "w"), RulesEditor.read(out)!!.rule.map { it.trigger })
    }

    @Test fun refusesWhatItCannotEditLineByLine() {
        val inline = "alias = { hn = \"https://news.ycombinator.com\" }\n"
        assertFailsWith<RulesException> { RulesEditor.setAlias(inline, "hn", "hn", "https://x.example") }
        assertFailsWith<RulesException> { RulesEditor.removeRule(text, 5) }
    }

    @Test fun startsFromAnEmptyFile() {
        val out = RulesEditor.setAlias("", null, "hn", "https://news.ycombinator.com")
        assertEquals(mapOf("hn" to "https://news.ycombinator.com"), RulesEditor.read(out)!!.alias)
        val check = RulesEditor.check("", null, RulesEditor.Form(trigger = "x", open = "https://x.example/{q}", tests = listOf("x y")), engineFor)
        assertTrue(check.ok, check.problems.toString())
    }

    @Test fun escapesStrings() {
        assertEquals("\"a \\\"b\\\" \\\\ c\"", RulesEditor.str("a \"b\" \\ c"))
    }

    @Test fun testsFollowTheTrigger() {
        val f = RulesEditor.Form(tests = listOf("")).withTrigger("s").withTrigger("so")
        assertEquals(listOf("so "), f.tests)
        val renamed = f.copy(tests = listOf("so kotlin", "other x", "so")).withTrigger("st")
        assertEquals(listOf("st kotlin", "other x", "st "), renamed.tests)
    }

    @Test fun kindChangesTheWordsUnlessChanged() {
        val f = RulesEditor.Form()
        assertEquals("{duration}", f.withKind(Actions.TIMER).words)
        assertEquals("{x} y", f.copy(words = "{x} y").withKind(Actions.TIMER).words)
    }

    @Test fun linkFromAnExample() {
        val f = RulesEditor.Form(trigger = "so", tests = listOf("so kotlin flow"), open = "https://stackoverflow.com/search?q=kotlin+flow&tab=new")
        assertEquals(RulesEditor.LinkSuggestion("kotlin flow", "{q|join:+}", "https://stackoverflow.com/search?q={q|join:+}&tab=new"), f.linkFromExample())
        val one = f.copy(tests = listOf("so Kotlin"), open = "https://example.com/wiki/kotlin")
        assertEquals(RulesEditor.LinkSuggestion("Kotlin", "{q}", "https://example.com/wiki/{q}"), one.linkFromExample())
        val spaces = f.copy(open = "https://example.com/?s=kotlin%20flow")
        assertEquals("https://example.com/?s={q|join:%20}", spaces.linkFromExample()?.link)
        assertNull(f.copy(open = "https://example.com/{q}").linkFromExample())
        assertNull(f.copy(open = "https://example.com/").linkFromExample())
        // Two placeholders: each is found where it is.
        val two = RulesEditor.Form(trigger = "r", words = "{sub} {q...}", tests = listOf("r kotlin coroutines"), open = "https://reddit.com/r/kotlin/search?q=coroutines")
        val first = two.linkFromExample()!!
        assertEquals("https://reddit.com/r/kotlin/search?q={q}", first.link)
        assertEquals("https://reddit.com/r/{sub}/search?q={q}", two.copy(open = first.link).linkFromExample()?.link)
        // And the result is a rule that gives the same link back.
        val rule = f.copy(trigger = "sx", tests = listOf("sx kotlin flow"), open = f.linkFromExample()!!.link)
        val check = RulesEditor.check(text, null, rule, engineFor)
        assertEquals("https://stackoverflow.com/search?q=kotlin+flow&tab=new", (check.results.single().second?.target as Target.Open).uri)
    }

    @Test fun aliasLinksGetAScheme() {
        assertEquals("https://news.ycombinator.com", RulesEditor.aliasValue(" news.ycombinator.com "))
        assertEquals("app:com.example", RulesEditor.aliasValue("app:com.example"))
        val out = RulesEditor.setAlias(text, null, "ex", "example.org/x")
        assertEquals("https://example.org/x", RulesEditor.read(out)!!.alias["ex"])
    }
}
