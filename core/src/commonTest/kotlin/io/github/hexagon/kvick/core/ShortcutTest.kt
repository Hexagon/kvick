package io.github.hexagon.kvick.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShortcutTest {
    private val apps = listOf(
        InstalledApp("JuiceSSH", "com.sonelli.juicessh"),
        InstalledApp("Termius", "com.server.auditor.ssh.client"),
        InstalledApp("Google Maps", "com.google.android.apps.maps"),
    )
    private val registry = Registry(mapOf("t" to RegisteredTrigger("everyday", "Timer", "2026-12-06")))
    private fun engine(user: String = "") =
        Kvick(RuleSet(emptyList(), listOfNotNull(user.takeIf { it.isNotBlank() }?.let { RuleSet.parse(it) })), apps = { apps }, registry = registry)

    @Test fun addsAnAppByName() {
        val top = engine().suggest("add juicessh as j", 0).first()
        assertEquals(Target.AddAlias("j", "app:com.sonelli.juicessh", "JuiceSSH"), top.target)
        assertEquals(Candidate.Source.COMMAND, top.source)
    }

    @Test fun swedishAndWordsRunTogether() {
        assertEquals(Target.AddAlias("j", "app:com.sonelli.juicessh", "JuiceSSH"), engine().suggest("lägg till juice ssh som j", 0).first().target)
    }

    @Test fun addsALink() {
        val t = engine().suggest("add news.ycombinator.com as hn", 0).first().target
        assertEquals(Target.AddAlias("hn", "https://news.ycombinator.com", "news.ycombinator.com"), t)
    }

    @Test fun refusesADefaultTriggerAndTakenNames() {
        assertTrue(engine().suggest("add juicessh as t", 0).first().target is Target.Notice)
        assertTrue(engine("[alias]\nj = \"https://x.example\"").suggest("add juicessh as j", 0).first().target is Target.Notice)
    }

    @Test fun notWhenTheUserMadeAddATrigger() {
        val e = engine("[[rule]]\ntrigger = \"add\"\nargs = \"q...\"\nopen = \"https://x.example/{q}\"")
        assertTrue(e.suggest("add juicessh as j", 0).none { it.source == Candidate.Source.COMMAND })
    }

    @Test fun aliasToAnAppAndAppSearch() {
        val e = engine("[alias]\nj = \"app:com.sonelli.juicessh\"")
        assertEquals(Target.App("com.sonelli.juicessh"), e.top("j", 0)?.target)
        assertEquals(Target.App("com.sonelli.juicessh"), engine().top("juice", 0)?.target)
        assertEquals(Target.App("com.google.android.apps.maps"), engine().top("g maps", 0)?.target)
    }

    @Test fun aliasGoesIntoTheAliasTable() {
        val text = Shortcut.addAlias(Store_TEMPLATE, "j", "app:com.sonelli.juicessh", "Added by Kvick")
        val parsed = RuleSet.parse(text)
        assertEquals("app:com.sonelli.juicessh", parsed.alias["j"])
        val fresh = Shortcut.addAlias("[[rule]]\ntrigger = \"so\"\nargs = \"q...\"\nopen = \"https://x.example/{q}\"", "j", "https://a.example")
        assertEquals("https://a.example", RuleSet.parse(fresh).alias["j"])
    }

    @Test fun modelOnlyRewritesIntoTheGrammar() = runTest {
        assertEquals("add JuiceSSH as j", Assist.rewriteShortcut({ "add JuiceSSH as j" }, "make j open my ssh app", apps))
        assertEquals("add JuiceSSH as j", Assist.rewriteShortcut({ "```\nadd JuiceSSH as j.\n```" }, "x", apps))
        assertNull(Assist.rewriteShortcut({ "no" }, "so compose state", apps))
        assertNull(Assist.rewriteShortcut({ null }, "x", apps))
    }

    @Test fun modelNamesAreMappedToThePhonesNames() = runTest {
        val phone = listOf(InstalledApp("Play Store", "com.android.vending"), InstalledApp("Play Games", "g"), InstalledApp("Maps", "m"))
        assertEquals("add Play Store as play", Assist.rewriteShortcut({ "add Google Play Store as play" }, "x", phone))
        assertEquals("Maps", Assist.closestApp("Maps", phone))
        assertEquals("Signal", Assist.closestApp("Signal", phone))
        val many = (1..200).map { InstalledApp("App $it", "a$it") } + InstalledApp("Zebra Store", "z")
        assertEquals("Zebra Store", Assist.promptApps("add the store as st", many).first())
    }

    @Test fun draftParsesAndAvoidsTakenTriggers() {
        val rules = engine().rules
        val d = RuleSet.parse(Shortcut.draft("so compose state", Store_TEMPLATE, rules, registry))
        assertEquals("so", d.rule.single().trigger)
        assertEquals("t2", RuleSet.parse(Shortcut.draft("t whatever", "", rules, registry)).rule.single().trigger)
        assertEquals("https://", RuleSet.parse(Shortcut.draft("juice", Store_TEMPLATE, rules, registry)).alias["juice"])
    }

    private val Store_TEMPLATE = "# Your own rules.\n\n[alias]\n# cr = \"https://github.com/hexagon/croner\"\n"
}
