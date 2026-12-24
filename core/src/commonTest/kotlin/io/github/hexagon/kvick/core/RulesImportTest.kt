package io.github.hexagon.kvick.core

import io.github.hexagon.kvick.core.RulesImport.Status
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RulesImportTest {
    private val own = """
        |# My rules
        |[defaults]
        |wikipedia_lang = "sv" # Swedish
        |
        |[alias]
        |# the news
        |hn = "https://news.ycombinator.com"
        |x = "https://x.example"
        |
        |# Stack Overflow
        |[[rule]]
        |trigger = "so"
        |args = "q..."
        |open = "https://stackoverflow.com/search?q={q|join:+}"
        |""".trimMargin()

    private val pack = RuleSet.parse(
        """
        |[pack]
        |name = "p"
        |
        |[[setting]]
        |key = "github_owner"
        |title = "Owner"
        |required = true
        |
        |[[rule]]
        |trigger = "w"
        |args = "q..."
        |open = "https://w.example/{q}"
        |
        |[[rule]]
        |trigger = "m"
        |args = "q..."
        |open = "https://m.example/{q}"
        |""".trimMargin(),
    )

    private val theirs = """
        |# Someone's rules
        |[defaults]
        |github_owner = "denoland"
        |wikipedia_lang = "de"
        |[alias]
        |HN = "news.ycombinator.com"
        |lob = "https://lobste.rs"
        |so = "https://stackoverflow.com"
        |deno = "deno.com"
        |[[rule]]
        |trigger = "w"
        |args = "q..."
        |open = "https://other.example/{q}"
        |[[rule]]
        |trigger = "x"
        |pattern = "{a} {b}"
        |open = "https://x.example/{a}/{b}"
        |[[rule]]
        |trigger = "x"
        |args = "a"
        |open = "https://x.example/{a}"
        |[[rule]]
        |trigger = "m"
        |args = "q..."
        |open = "https://m.example/{q}"
        |""".trimMargin()

    private fun plan(imported: String, text: String = own, disabled: Set<String> = emptySet(), values: Map<String, String> = emptyMap()) =
        RulesImport.plan(text, imported, listOf(pack), disabled, values)

    private fun RulesImport.Plan.status(key: String) = items.single { it.key == key }.status

    @Test fun saysWhatEachPartWouldDo() {
        val p = plan(theirs, values = mapOf("github_owner" to "hexagon"))
        assertEquals(Status.SAME, p.status("SHORTCUT:hn"))
        assertEquals(Status.NEW, p.status("SHORTCUT:lob"))
        assertEquals(Status.REPLACES_OWN, p.status("SHORTCUT:so"), "so is a command here")
        assertEquals(Status.REPLACES_DEFAULT, p.status("COMMAND:w"))
        assertEquals(Status.REPLACES_OWN, p.status("COMMAND:x"), "x is a shortcut here")
        assertEquals(Status.SAME, p.status("COMMAND:m"), "the default already does this")
        assertEquals(Status.REPLACES_OWN, p.status("DEFAULT:github_owner"), "set in the app")
        assertEquals(Status.REPLACES_OWN, p.status("DEFAULT:wikipedia_lang"))
        assertEquals(setOf("SHORTCUT:lob", "SHORTCUT:deno", "COMMAND:w"), p.suggested)
        assertEquals(listOf("x {a} {b} → https://x.example/{a}/{b}", "x {a} → https://x.example/{a}"), p.items.single { it.key == "COMMAND:x" }.lines)
        assertEquals(Status.NEW, plan(theirs, disabled = setOf("p")).status("COMMAND:m"), "its pack is off")
    }

    @Test fun addsThePickedAndKeepsTheRest() {
        val p = plan(theirs)
        val out = RulesImport.apply(own, p, p.suggested - "DEFAULT:github_owner", untouched = false)
        val file = RulesEditor.read(out)!!
        assertEquals(listOf("lob", "deno", "hn", "x"), file.alias.keys.toList())
        assertEquals("https://deno.com", file.alias["deno"])
        assertEquals(listOf("so", "w"), file.rule.map { it.trigger })
        assertEquals(mapOf("wikipedia_lang" to "sv"), file.defaults)
        listOf("# My rules", "# Swedish", "# the news", "# Stack Overflow").forEach { assertTrue(it in out, it) }
    }

    @Test fun replacesWhatIsPicked() {
        val p = plan(theirs)
        val out = RulesImport.apply(own, p, p.items.map { it.key }.toSet(), untouched = false)
        val file = RulesEditor.read(out)!!
        assertEquals(setOf("lob", "so", "deno", "hn"), file.alias.keys)
        assertEquals(listOf("w", "x", "x"), file.rule.map { it.trigger })
        assertEquals(mapOf("github_owner" to "denoland", "wikipedia_lang" to "de"), file.defaults)
        assertTrue(plan(theirs, out).items.all { it.status == Status.SAME }, "a second import has nothing to do")
    }

    @Test fun nothingPickedChangesNothing() =
        assertEquals(own, RulesImport.apply(own, plan(theirs), emptySet(), untouched = false))

    @Test fun anExportComesBackUnchanged() {
        val p = plan(own, text = "")
        assertEquals(own, RulesImport.apply("", p, p.suggested, untouched = true))
        val windows = plan("\uFEFF" + own.replace("\n", "\r\n"), text = "")
        assertEquals(own, RulesImport.apply("", windows, windows.suggested, untouched = true))
        // Without the short cut it is the same rules.
        assertEquals(RulesEditor.read(own), RulesEditor.read(RulesImport.apply("", p, p.suggested, untouched = false)))
    }

    @Test fun aNameThatIsBothInTheFileKeepsBoth() {
        val both = "[alias]\nso = \"https://a.example\"\n" + own.substringAfter("# Stack Overflow\n")
        val p = plan(both)
        assertEquals(Status.SAME, p.status("COMMAND:so"))
        assertEquals(Status.NEW, p.status("SHORTCUT:so"))
        val file = RulesEditor.read(RulesImport.apply(own, p, p.suggested, untouched = false))!!
        assertEquals(listOf("so"), file.rule.map { it.trigger })
        assertEquals("https://a.example", file.alias["so"])
    }

    @Test fun importsAPack() {
        val text = """
            |[pack]
            |name = "jira"
            |[[setting]]
            |key = "jira_site"
            |title = "Your site"
            |required = true
            |[[setting]]
            |key = "jira_view"
            |title = "View"
            |default = "browse"
            |[[setting]]
            |key = "github_owner"
            |title = "Owner"
            |required = true
            |[[rule]]
            |trigger = "j"
            |args = "id"
            |open = "https://{jira_site}/{jira_view}/{id}"
            |examples = [{ input = "j A-1", open = "https://x.example/browse/A-1" }]
            |""".trimMargin()
        val p = plan(text)
        assertEquals(listOf("jira_site"), p.unset.map { it.key }, "github_owner is a default pack's setting")
        val out = RulesImport.apply("", p, p.suggested, untouched = true)
        val file = RulesEditor.read(out)!!
        assertEquals(null, file.pack)
        assertEquals(mapOf("jira_view" to "browse"), file.defaults)
        assertEquals("j A-1", file.rule.single().examples.single().input)
    }

    @Test fun refusesWhatIsNotRules() {
        assertFailsWith<RulesException> { plan("<html>no</html>") }
        assertFailsWith<RulesException> { plan("[[rule]]\ntrigger = \"a\"\n") }
        assertFailsWith<RulesException> { plan(theirs, text = "[alias") }
        assertEquals(emptyList(), plan(" \n").items)
    }

    @Test fun linksThatAreNotWebLinksAreNotPicked() {
        val text = """
            |[defaults]
            |search_url = "file:///{q}"
            |[alias]
            |web = "https://a.example"
            |app = "app:com.example"
            |sp = "spotify:home"
            |doc = "file:///x"
            |[[rule]]
            |trigger = "r"
            |args = "a"
            |open = "https://r.example/{a}"
            |[[rule]]
            |trigger = "r"
            |pattern = "{a} {b}"
            |open = "file:///{a}/{b}"
            |[[rule]]
            |trigger = "v"
            |args = "a"
            |open = "{a}"
            |""".trimMargin()
        val p = plan(text, text = "")
        assertEquals(setOf("SHORTCUT:web", "SHORTCUT:app"), p.suggested)
        assertEquals(setOf("SHORTCUT:doc", "COMMAND:r", "DEFAULT:search_url"), p.items.filter { it.blocked }.map { it.key }.toSet())
        // Picked anyway, also into an untouched file: the blocked ones stay out.
        val file = RulesEditor.read(RulesImport.apply("", p, p.items.map { it.key }.toSet(), untouched = true))!!
        assertEquals(setOf("web", "app", "sp"), file.alias.keys)
        assertEquals(listOf("v"), file.rule.map { it.trigger })
        assertEquals(emptyMap(), file.defaults)
    }
}
