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
}
