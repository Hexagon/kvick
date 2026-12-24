package io.github.hexagon.kvick.desktop

import io.github.hexagon.kvick.core.OwnerFetch
import io.github.hexagon.kvick.core.RepoIndex
import io.github.hexagon.kvick.core.RulesImport
import io.github.hexagon.kvick.core.SettingsPages
import io.github.hexagon.kvick.core.Target
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopTest {
    @Test
    fun hotkeysParseAndFormat() {
        assertEquals("Ctrl+Alt+K", Hotkey.parse("ctrl + alt + k")?.format())
        assertEquals("Alt+Win+Space", Hotkey.parse("Win+Alt+space")?.format())
        assertEquals("Ctrl+F12", Hotkey.parse("Ctrl+F12")?.format())
        assertNull(Hotkey.parse("K"), "a key alone would take a typed letter")
        assertNull(Hotkey.parse("Shift+K"), "Shift alone is typing")
        assertNull(Hotkey.parse("Ctrl+Alt+Ö"))
        assertNull(Hotkey.parse("Ctrl+Hyper+K"))
        assertEquals(0x4B, Hotkey.DEFAULT.virtualKey)
        assertEquals(0x2 or 0x1 or 0x4000, Hotkey.DEFAULT.modifiers)
        assertEquals(0x7B, Hotkey.parse("Alt+F12")!!.virtualKey)
        assertEquals(0x20, Hotkey.parse("Alt+Space")!!.virtualKey)
    }

    @Test
    fun hotkeyFromKeyPress() {
        assertEquals("Ctrl+Alt+K", Hotkey.fromKeyPress(0x4B, ctrl = true, alt = true, shift = false, win = false)?.format())
        assertEquals("Win+F1", Hotkey.fromKeyPress(0x70, ctrl = false, alt = false, shift = false, win = true)?.format())
        assertNull(Hotkey.fromKeyPress(0x4B, ctrl = false, alt = false, shift = true, win = false))
        assertNull(Hotkey.fromKeyPress(0x11, ctrl = true, alt = false, shift = false, win = false), "Ctrl itself is not a key")
    }

    @Test
    fun everySettingsPageHasAWindowsPage() {
        val missing = SettingsPages.all.filter { Runner.windowsSettings(it.id) == null }.map { it.id } - setOf("nfc")
        assertEquals(emptyList(), missing)
        assertEquals("ms-settings:network-mobilehotspot", Runner.windowsSettings("hotspot"))
        assertEquals("ms-settings:", Runner.windowsSettings(SettingsPages.MAIN))
    }

    @Test
    fun startAppsAreParsed() {
        val out = "Notepad\tMicrosoft.WindowsNotepad_8wekyb3d8bbwe!App\r\nUninstall Foo\tfoo-uninstall\r\nKvick\tKvick\r\n" +
            "Visual Studio Code\tMicrosoft.VisualStudioCode\r\n\r\nbroken line\r\n"
        val apps = Apps.parseStartApps(out)
        assertEquals(listOf("Notepad", "Visual Studio Code"), apps.map { it.label })
    }

    @Test
    fun theIndexSummarySaysWhatFailed() {
        assertEquals("No repositories indexed yet.", indexSummary(RepoIndex()))
        val lines = indexSummary(
            RepoIndex(1, emptyList(), mapOf(
                "ok" to OwnerFetch(1, 2),
                "typo" to OwnerFetch(1, 2, 404),
                "a" to OwnerFetch(1, 2, 403),
                "b" to OwnerFetch(1, 2, 403),
                "down" to OwnerFetch(1, 2, 502),
            )),
        ).lines()
        assertEquals(4, lines.size, "the limit is said once, and nothing about the owner that works")
        assertEquals("typo: not found on GitHub. Check the spelling.", lines[2])
    }

    @Test
    fun durations() {
        assertEquals("10 min", Runner.duration(600))
        assertEquals("1 h 30 min", Runner.duration(5400))
        assertEquals("45 s", Runner.duration(45))
    }

    @Test
    fun storeLoadsThePacksAndAnswers() {
        val store = Store(Files.createTempDirectory("kvick").toFile())
        assertTrue(store.packs.size >= 5, "the packs from rules/ are on the classpath")
        val top = store.engine().top("w aurora", 0)
        assertNotNull(top)
        assertTrue((top.target as Target.Open).uri.contains("wikipedia.org"))
        assertNull(store.saveRules("[alias]\nn = \"https://example.com\"\n"))
        assertEquals("https://example.com", (store.engine().top("n", 0)!!.target as Target.Open).uri)
        assertNotNull(store.saveRules("[[rule]]\ntrigger = "), "a broken file is refused")
    }

    @Test
    fun rulesMoveBetweenStores() {
        val rules = "# Mine\n[alias]\nn = \"https://example.com\"\n"
        val file = Files.createTempFile("kvick", ".toml").toFile().apply { writeText(rules) }
        val store = Store(Files.createTempDirectory("kvick").toFile())
        assertTrue(store.rulesUntouched)
        val plan = RulesImport.plan(store.readRules(), readRulesFile(file)!!, store.packs, emptySet(), emptyMap())
        assertNull(store.saveRules(RulesImport.apply(store.readRules(), plan, plan.suggested, store.rulesUntouched)))
        assertEquals(rules, store.readRules())
        assertFalse(store.rulesUntouched)

        file.writeBytes(byteArrayOf(0x50, 0x4B, 0xFF.toByte(), 0xFE.toByte()))
        assertNull(readRulesFile(file), "not text")
        file.writeBytes(ByteArray(RulesImport.MAX_BYTES + 1) { 0x20 })
        assertNull(readRulesFile(file), "too large")
    }

    @Test
    fun filesSavedBy014AreRead() {
        val dir = Files.createTempDirectory("kvick").toFile()
        dir.resolve("settings.json").writeText(
            """{"hotkey":"Alt+Win+K","values":{"github_owner":"hexagon"},"disabledPacks":["maps"],"onboarded":true}""",
        )
        dir.resolve("usage.json").writeText(
            """{"entries":{"https://a.example":{"target":{"type":"io.github.hexagon.kvick.core.Target.Open","uri":"https://a.example"},
                "title":"A","subtitle":"a.example","times":[1],"inputs":["zz a"]}}}""",
        )
        val store = Store(dir)
        assertEquals(Settings("Alt+Win+K", mapOf("github_owner" to "hexagon"), setOf("maps"), true), store.settings)
        assertEquals(Target.Open("https://a.example"), store.engine().top("zz a", 2)?.target)
        assertEquals(setOf("settings.json", "usage.json"), dir.list()!!.toSet())
    }

    @Test
    fun aDamagedFileIsKeptAndSaid() {
        val dir = Files.createTempDirectory("kvick").toFile()
        dir.resolve("settings.json").writeText("{\"hotkey\":\"Alt")
        dir.resolve("usage.json").writeText("")
        assertEquals(setOf("settings.json", "usage.json"), Store(dir).settings.damaged)
        assertEquals("{\"hotkey\":\"Alt", dir.resolve("settings.json.bad").readText())

        val store = Store(dir)
        assertEquals(setOf("settings.json", "usage.json"), store.settings.damaged, "still said after a restart")
        store.dismissDamaged()
        assertEquals(emptySet(), Store(dir).settings.damaged)
        assertTrue(dir.resolve("settings.json.bad").exists())
        store.clearHistory()
        assertFalse(dir.resolve("usage.json.bad").exists(), "clearing the history clears all of it")
    }

    @Test
    fun aSaveThatFailsLeavesTheOldFile() {
        val dir = Files.createTempDirectory("kvick").toFile()
        val store = Store(dir)
        val rules = "[alias]\nn = \"https://example.com\"\n"
        assertNull(store.saveRules(rules))
        dir.resolve("rules.toml.tmp").mkdir() // The new file cannot be written.
        assertNotNull(store.saveRules("[alias]\nm = \"https://example.com\"\n"))
        assertNotNull(store.saveError)
        assertEquals(rules, store.readRules())
        assertNull(store.saveRules("[alias]\nm = \"https://example.com\"\n"), "it works again")
        assertNull(store.saveError)
    }

    @Test
    fun rulesMayBeALink() {
        val real = Files.createTempDirectory("synced").resolve("rules.toml")
        real.toFile().writeText("")
        val dir = Files.createTempDirectory("kvick")
        // Windows lets only some users create links.
        if (runCatching { Files.createSymbolicLink(dir.resolve("rules.toml"), real) }.isFailure) return
        val rules = "[alias]\nn = \"https://example.com\"\n"
        assertNull(Store(dir.toFile()).saveRules(rules))
        assertTrue(Files.isSymbolicLink(dir.resolve("rules.toml")))
        assertEquals(rules, real.toFile().readText())
    }

    @Test
    fun filesAreNotOpened() {
        for (uri in listOf("file:///tmp/x", "\\\\host\\x", "C:\\x", "/tmp/x", "x")) assertFalse(Runner.open(uri), uri)
    }
}
