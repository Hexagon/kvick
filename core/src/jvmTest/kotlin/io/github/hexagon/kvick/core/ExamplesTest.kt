package io.github.hexagon.kvick.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Runs the examples of every pack: the copy in rules/packs/ (synced from Hexagon/kvick-rules by
 * scripts/sync-rules.sh), or a kvick-rules checkout when KVICK_RULES_DIR points at its packs/ (its CI does that).
 * Examples run as a device would with `github_owner = "hexagon"` set by the user.
 */
class ExamplesTest {
    private val index = listOf(Repo("hexagon", "croner"), Repo("hexagon", "croner-py"), Repo("hexagon", "ombryt"))

    private val user = RulesFile(defaults = mapOf("github_owner" to "hexagon"))

    @Test fun packs() {
        val dir = System.getenv("KVICK_RULES_DIR")?.takeIf { it.isNotEmpty() }?.let(::File) ?: File("../rules/packs")
        val packs = dir.listFiles { f -> f.extension == "toml" }.orEmpty()
        assertTrue(packs.isNotEmpty(), "No packs in $dir")
        packs.sorted().forEach(::check)
    }

    /** The rewrite prompt with every pack on: short enough to be read quickly on a phone (about 4 characters a token). */
    @Test fun commandPromptWithAllPacks() {
        val dir = System.getenv("KVICK_RULES_DIR")?.takeIf { it.isNotEmpty() }?.let(::File) ?: File("../rules/packs")
        val all = RuleSet(dir.listFiles { f -> f.extension == "toml" }.orEmpty().map { RuleSet.parse(it.readText()) }, listOf(user))
        val prompt = Assist.commandPrompt("väck mig halv sju i morgon", all)
        println(prompt)
        assertTrue(prompt.length < 3000, "${prompt.length} characters")
    }

    private fun check(file: File) {
        val parsed = try { RuleSet.parse(file.readText()) } catch (e: RulesException) { fail("${file.name}: ${e.message}") }
        val k = Kvick(RuleSet(listOf(parsed), listOf(user)), mapOf("github_repo" to GithubRepoResolver { index }))
        var count = 0
        for (rule in parsed.rule) {
            assertTrue(rule.examples.isNotEmpty(), "${file.name}: rule '${rule.trigger}' has no examples")
            for (ex in rule.examples) {
                val top = k.top(ex.input, 0)?.target
                val expected: Target = when {
                    ex.open != null -> Target.Open(ex.open)
                    ex.action == Actions.TIMER -> Target.Timer(ex.seconds ?: fail("${file.name}: timer example without seconds"))
                    ex.action == Actions.SETTINGS -> Target.Settings(ex.page ?: "")
                    ex.action == Actions.ALARM -> (top as? Target.Alarm)?.let { if (ClockTime.format(it.hour, it.minute) == ex.time) it else null }
                        ?: fail("${file.name}: '${ex.input}' gives $top, not an alarm at ${ex.time}")
                    else -> fail("${file.name}: example '${ex.input}' expects nothing")
                }
                assertEquals(expected, top, "${file.name}: '${ex.input}'")
                count++
            }
        }
        println("${file.name}: $count examples")
    }
}
