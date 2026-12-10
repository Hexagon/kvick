package io.github.hexagon.kvick.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssistTest {
    private val packs = listOf(
        RuleSet.parse(
            """
            [[rule]]
            trigger = "gh"
            args = "repo..."
            resolve = "github_repo"
            open = "https://github.com/{repo}"
            examples = [{ input = "gh x", open = "https://github.com/hexagon/x" }]
            """.trimIndent(),
        ),
    )
    private val rules = RuleSet(packs, listOf(RulesFile(defaults = mapOf("github_owner" to "hexagon"))))
    private val registry = Registry(mapOf("gh" to RegisteredTrigger("github", "GitHub", "2026-12-06")))
    private val repos = listOf(Repo("hexagon", "croner-py"), Repo("hexagon", "croner-rust"))
    private val engine = Kvick(rules, mapOf("github_repo" to GithubRepoResolver { repos }))

    private fun model(answer: String?) = LocalModel { answer }

    @Test fun uncertainWhenClose() {
        val c = engine.suggest("gh croner", 0)
        assertTrue(Assist.isUncertain(c, "gh croner", Usage()))
    }

    @Test fun notUncertainWhenChosenBefore() {
        val c = engine.suggest("gh croner", 0)
        val usage = Usage().record("gh croner", c[1], 0)
        assertFalse(Assist.isUncertain(Kvick(rules, mapOf("github_repo" to GithubRepoResolver { repos }), usage).suggest("gh croner", 0), "gh croner", usage))
    }

    @Test fun choosesOnlyAmongCandidates() = runTest {
        val c = engine.suggest("gh croner", 0)
        assertEquals(c[1], Assist.choose(model("2"), "gh croner", c))
        assertNull(Assist.choose(model("42"), "gh croner", c))
        assertNull(Assist.choose(model("I think https://evil.example"), "gh croner", c))
        assertNull(Assist.choose(model(null), "gh croner", c))
    }

    @Test fun acceptsAGoodRule() = runTest {
        val answer = """
            ```toml
            [[rule]]
            trigger = "so"
            args = "q..."
            open = "https://stackoverflow.com/search?q={q|join:+}"
            description = "Search Stack Overflow"
            examples = [{ input = "so kotlin flow", open = "https://stackoverflow.com/search?q=kotlin+flow" }]
            ```
        """.trimIndent()
        val r = Assist.proposeRule(model(answer), "so compose state", rules, registry)
        assertTrue(r.ok, r.problems.joinToString())
        assertEquals(Target.Open("https://stackoverflow.com/search?q=compose+state"), r.preview?.target)
    }

    @Test fun writesTheRuleFromTheModelsLink() = runTest {
        suspend fun opens(answer: String, input: String = "crates croner") =
            Assist.proposeRule(model(answer), input, rules, registry).also { assertTrue(it.ok, it.problems.joinToString()) }.preview?.target
        val crate = Target.Open("https://crates.io/crates/croner")
        // A rule with the example in args, as the model once wrote, still gives the link it meant.
        assertEquals(crate, opens("[[rule]]\ntrigger = \"crates\"\nargs = \"croner\"\nopen = \"https://crates.io/crates/{name}\""))
        assertEquals(crate, opens("https://crates.io/crates/{q}"))
        assertEquals(crate, opens("Sure: https://crates.io/crates/croner."))
        assertEquals(Target.Open("https://play.google.com/store/search?q=tiny+maps"), opens("https://play.google.com/store/search?q={q}", "play tiny maps"))
        assertEquals(Target.Open("https://en.wikipedia.org/wiki/Ada_Lovelace"), opens("https://en.wikipedia.org/wiki/Ada_Lovelace", "wp Ada Lovelace"))
        val none = Assist.proposeRule(model("I don't know"), "crates croner", rules, registry)
        assertFalse(none.ok)
        assertTrue(Assist.ruleFromLink("crates croner", "https://crates.io/crates/{q}")!!.contains("args = \"q...\""))
    }

    @Test fun rejectsBadRules() {
        fun problems(toml: String, input: String = "so x") = RuleCheck.check(toml, input, rules, registry).problems
        val ok = "[[rule]]\ntrigger = \"so\"\nargs = \"q...\"\nopen = \"https://s.example/{q}\"\n" +
            "examples = [{ input = \"so x\", open = \"https://s.example/x\" }]\n"
        assertEquals(emptyList(), problems(ok))
        assertTrue(problems(ok.replace("\"so", "\"gh").replace("so x", "gh x"), "gh x").any { "default trigger" in it })
        assertTrue(problems(ok.replace("https://s.example", "intent://s.example")).any { "https://" in it })
        assertTrue(problems(ok.replace("https://s.example/x\" }", "https://wrong/x\" }")).any { "Example" in it })
        assertTrue(problems(ok, "other x").any { "first word" in it })
        assertTrue(problems("not toml = = =").any { "Not a valid rule" in it })
        assertTrue(problems(ok + "[alias]\nx = \"https://a\"\n").any { "Only a rule" in it })
    }

    private val everyday = Kvick(
        RuleSet(
            listOf(
                RuleSet.parse(
                    """
                    [[rule]]
                    trigger = "a"
                    pattern = "{time}"
                    action = "alarm"
                    description = "Set an alarm"
                    examples = [{ input = "a 7:30", action = "alarm", time = "07:30" }]

                    [[rule]]
                    trigger = "t"
                    pattern = "{duration}"
                    action = "timer"
                    description = "Start a timer"
                    examples = [{ input = "t 10m", action = "timer", seconds = 600 }]
                    """.trimIndent(),
                ),
            ),
            listOf(RulesFile(alias = mapOf("cr" to "https://github.com/hexagon/croner"))),
        ),
    )

    @Test fun rewritesARequestAsACommand() = runTest {
        val rw = Assist.rewriteCommand(model("a 6:30"), "väck mig halv sju", everyday, 0)
        assertEquals("a 6:30", rw?.command)
        assertEquals(Target.Alarm(6, 30), rw?.result?.target)
        assertEquals("t 10m", Assist.rewriteCommand(model("`t 10m`\nThis starts a timer."), "timer tio minuter", everyday, 0)?.command)
        assertEquals("15% of 80", Assist.rewriteCommand(model("15% of 80"), "vad är 15 procent av 80", everyday, 0)?.command)
    }

    @Test fun rejectsWhatIsNotACommand() = runTest {
        assertNull(Assist.rewriteCommand(model("no"), "what is the weather", everyday, 0))
        assertNull(Assist.rewriteCommand(model("weather today"), "what is the weather", everyday, 0), "not a trigger")
        assertNull(Assist.rewriteCommand(model("a soon"), "wake me up soon", everyday, 0), "no real result")
        assertNull(Assist.rewriteCommand(model("a 6:30"), "alarm", everyday, 0), "one word is not asked")
        assertNull(Assist.rewriteCommand(model(null), "väck mig halv sju", everyday, 0))
    }

    @Test fun commandPromptIsShort() {
        val prompt = Assist.commandPrompt("timer tio minuter", everyday.rules)
        assertTrue("t 10m: Start a timer" in prompt)
        assertTrue("cr: opens github.com/hexagon/croner" in prompt)
        assertTrue(prompt.length < 2500, "about 600 tokens at most: ${prompt.length}")
        val lines = Assist.promptCommands("timer tio minuter", everyday.rules)
        assertEquals("t 10m: Start a timer", lines.first(), "the commands that share a word come first")
    }
}
