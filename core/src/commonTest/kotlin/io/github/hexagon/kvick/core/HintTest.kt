package io.github.hexagon.kvick.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HintTest {
    private val pack = RuleSet.parse(
        """
        [[rule]]
        trigger = "so"
        pattern = "{q...}"
        open = "https://stackoverflow.com/search?q={q|join:+}"
        examples = [{ input = "so kotlin flow", open = "https://stackoverflow.com/search?q=kotlin+flow" }]

        [[rule]]
        trigger = "x"
        open = "https://x.com/"
        examples = [{ input = "x", open = "https://x.com/" }]

        [[rule]]
        trigger = "w"
        pattern = "{q...}"
        open = "https://example.com/{q}"
        examples = [{ input = "w a very long example that does not fit", open = "https://example.com/a" }]
        """.trimIndent(),
    )

    @Test fun fromPackExamplesWithWords() {
        repeat(20) { assertEquals("so kotlin flow", Hint.pick(listOf(pack), null, Usage(), Random(it))) }
    }

    @Test fun fromShortcutsAndHistoryToo() {
        val user = RulesFile(alias = mapOf("hn" to "https://news.ycombinator.com"))
        val seen = (0 until 60).mapNotNull { Hint.pick(listOf(pack), user, Usage(), Random(it)) }.toSet()
        assertTrue("hn" in seen && "so kotlin flow" in seen, seen.toString())
    }

    @Test fun nothingToPick() = assertNull(Hint.pick(emptyList(), null, Usage()))
}
