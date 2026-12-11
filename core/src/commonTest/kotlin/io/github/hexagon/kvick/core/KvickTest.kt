package io.github.hexagon.kvick.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KvickTest {
    private val rules = """
        [defaults]
        github_owner = "hexagon"

        [alias]
        cr = "https://github.com/hexagon/croner"

        [[rule]]
        trigger = "gh"
        args = "repo..."
        resolve = "github_repo"
        open = "https://github.com/{repo}"

        [[rule]]
        trigger = "gh"
        pattern = "{repo...} #{n:int}"
        resolve = "github_repo"
        open = "https://github.com/{repo}/issues/{n}"

        [[rule]]
        trigger = "q"
        args = "q..."
        open = "https://example.com/?q={q|join:+}"

        [[rule]]
        trigger = "t"
        pattern = "{duration}"
        action = "timer"
    """.trimIndent()

    private val index = listOf(
        Repo("hexagon", "croner"), Repo("hexagon", "croner-py"), Repo("hexagon", "croner-rust"),
        Repo("hexagon", "ombryt"), Repo("hexagon", "kvick"), Repo("hexagon", "kvick-rules"),
    )

    private fun engine(idx: List<Repo> = index) =
        Kvick(RuleSet.of(rules), mapOf("github_repo" to GithubRepoResolver { idx }))

    private fun Kvick.topUri(input: String, now: Long = 0) = (top(input, now)?.target as? Target.Open)?.uri

    @Test fun alias() = assertEquals("https://github.com/hexagon/croner", engine().topUri("cr"))

    @Test fun repoFromIndex() {
        assertEquals("https://github.com/hexagon/croner", engine().topUri("gh croner"))
        assertEquals("https://github.com/hexagon/croner-py", engine().topUri("gh croner py"))
        assertEquals("https://github.com/hexagon/croner-py", engine().topUri("gh cr p"))
        assertEquals("https://github.com/hexagon/kvick-rules", engine().topUri("gh kvick rules"))
    }

    @Test fun repoWithoutIndexIsGuessed() =
        assertEquals("https://github.com/hexagon/croner-py", engine(emptyList()).topUri("gh croner py"))

    @Test fun fullName() = assertEquals("https://github.com/denoland/deno", engine().topUri("gh denoland/deno"))

    @Test fun moreSpecificPatternWins() =
        assertEquals("https://github.com/hexagon/croner/issues/42", engine().topUri("gh croner #42"))

    @Test fun encodesWords() =
        assertEquals("https://example.com/?q=r%C3%A4ksm%C3%B6rg%C3%A5s+%26+co", engine().topUri("q räksmörgås & co"))

    @Test fun timer() {
        val t = engine().top("t 1h30", 0)?.target
        assertEquals(Target.Timer(5400), t)
    }

    @Test fun durations() {
        assertEquals(600, Duration.seconds("10m"))
        assertEquals(600, Duration.seconds("10"))
        assertEquals(90, Duration.seconds("90s"))
        assertEquals(150, Duration.seconds("2m30"))
        assertEquals(5400, Duration.seconds("1h30m"))
        assertNull(Duration.seconds("abc"))
    }

    @Test fun webSearchIsLast() {
        val all = engine().suggest("something unknown", 0)
        assertTrue(all.last().title.startsWith("Search the web"))
        assertEquals("https://www.google.com/search?q=something+unknown", (all.last().target as Target.Open).uri)
    }

    @Test fun learnsFromUse() {
        var k = engine()
        val now = 1_000_000L
        // The user types "gh cro" and picks croner-rust, several times.
        val rust = k.suggest("gh cro", now).first { it.title == "hexagon/croner-rust" }
        repeat(3) { k = k.record("gh cro", rust, now) }
        assertEquals("https://github.com/hexagon/croner-rust", k.topUri("gh cro", now))
        // And it is found from history by a prefix of what was typed.
        assertEquals("https://github.com/hexagon/croner-rust", k.topUri("gh c", now))
    }

    @Test fun ownerAndName() {
        assertEquals("https://github.com/hexagon/croner", engine().topUri("gh hexagon croner"))
        assertEquals("https://github.com/hexagon/croner", engine().topUri("gh h c"))
    }

    @Test fun spaceInsteadOfSlash() {
        val k = engine()
        // A first word with `-` is an owner, and so is one that contains the name.
        assertEquals("https://github.com/cross-org/image", k.topUri("gh cross-org image"))
        assertEquals("https://github.com/denoland/deno", k.topUri("gh denoland deno"))
        assertEquals("https://github.com/rust-lang/rust", k.topUri("gh rust lang rust"))
        // A known owner wins over the default owner's guess, also when the index does not have the repository.
        assertEquals("https://github.com/hexagon/new-thing", k.topUri("gh hexagon new thing"))
        val withIndexOwners = Kvick(
            RuleSet.of(rules.replace("github_owner = \"hexagon\"", "github_owner = \"hexagon\"\ngithub_index = \"hexagon, nodejs\"")),
            mapOf("github_repo" to GithubRepoResolver { index }),
        )
        assertEquals("https://github.com/nodejs/undici", withIndexOwners.topUri("gh nodejs undici"))
        // `<github_owner>/<all words>` in the index wins, and every split is offered.
        val idx = index + Repo("hexagon", "cross-org-image")
        assertEquals("https://github.com/hexagon/cross-org-image", engine(idx).topUri("gh cross-org image"))
        assertTrue(engine(idx).suggest("gh cross-org image", 0).any { it.title == "cross-org/image" })
        // Words of one name stay one name.
        assertEquals("https://github.com/hexagon/kvick-rules", engine(emptyList()).topUri("gh kvick rules"))
        assertEquals("https://github.com/hexagon/croner", k.topUri("gh h c"))
    }

    @Test fun abbreviatesWhatWasTypedBefore() {
        // Not in the index: picked once as the second result, then `gh d d` is enough.
        var k = engine(emptyList())
        val now = 1_000_000L
        val deno = k.suggest("gh denoland deno", now).first { it.title == "denoland/deno" }
        k = k.record("gh denoland deno", deno, now)
        assertEquals("https://github.com/denoland/deno", k.topUri("gh denoland deno", now))
        assertEquals("https://github.com/denoland/deno", k.topUri("gh d d", now))
        assertEquals("https://github.com/denoland/deno", k.topUri("gh den", now))
    }

    @Test fun lastInputOfTheEmptyBoxTopRow() {
        var k = engine()
        val kvick = k.suggest("gh kvick", 0).first()
        k = k.record("gh kvick", kvick, 0).record("gh  Kvick ", kvick, 1)
        val top = k.suggest("", 1).first()
        assertEquals("https://github.com/hexagon/kvick", (top.target as Target.Open).uri)
        assertEquals("gh kvick", k.lastInput(top))
        // Not from the history: no input to show.
        assertNull(k.lastInput(k.suggest("gh croner", 1).first { it.source == Candidate.Source.RULE }))
    }

    @Test fun githubLinksDifferingOnlyInCaseAreOneRow() {
        // Picked as the default owner's guess, then the index spells the owner Hexagon: one row, not two.
        var k = engine(emptyList())
        val guess = k.suggest("gh hexagon croner", 0).first { it.title == "hexagon/croner" }
        k = k.record("gh hexagon croner", guess, 0)
        val withIndex = Kvick(RuleSet.of(rules), mapOf("github_repo" to GithubRepoResolver { listOf(Repo("Hexagon", "croner")) }), k.usage)
        for (input in listOf("gh h c", "gh croner")) {
            val rows = withIndex.suggest(input, 0).mapNotNull { (it.target as? Target.Open)?.uri?.lowercase() }
            assertEquals(1, rows.count { it == "https://github.com/hexagon/croner" }, "$input: $rows")
        }
    }

    @Test fun abbreviatesTheTriggerToo() {
        var k = engine(emptyList())
        val now = 1_000_000L
        val croner = k.suggest("gh hexagon croner", now).first { it.title == "hexagon/croner" }
        val core = k.suggest("gh honeywell core", now).first { it.title == "honeywell/core" }
        k = k.record("gh hexagon croner", croner, now).record("gh honeywell core", core, now).record("gh honeywell core", core, now)
        // Both match `g h c` word by word: the most used first.
        val ghc = k.suggest("g h c", now).map { (it.target as? Target.Open)?.uri }
        assertEquals(listOf("https://github.com/honeywell/core", "https://github.com/hexagon/croner"), ghc.take(2))
        // A better match wins over use: `cr` starts croner, not core.
        assertEquals("https://github.com/hexagon/croner", k.topUri("g h cr", now))
        // Only what the user ran: no match, no history row.
        assertTrue(k.suggest("g x c", now).none { it.source == Candidate.Source.HISTORY })
    }

    @Test fun matchLevels() {
        assertEquals(1.0, Usage.match("gh hexagon croner", "gh hexagon croner"))
        assertEquals(0.8, Usage.match("gh h c", "gh hexagon croner"))
        assertEquals(0.6, Usage.match("gh hex", "gh hexagon croner"))
        assertEquals(0.5, Usage.match("gh h c", "gh hexagon croner issues"))
        assertEquals(0.4, Usage.match("g h c", "gh hexagon croner"))
        assertEquals(0.3, Usage.match("g h", "gh hexagon croner"))
        assertEquals(0.0, Usage.match("g x c", "gh hexagon croner"))
        assertEquals(0.0, Usage.match("gh c h", "gh hexagon croner"))
    }

    @Test fun userTriggerReplacesPackTrigger() {
        val pack = "[[rule]]\ntrigger = \"gh\"\nargs = \"r\"\nopen = \"https://github.com/{r}\"\n" +
            "[[rule]]\ntrigger = \"npm\"\nargs = \"p\"\nopen = \"https://www.npmjs.com/package/{p}\"\n"
        val user = "[[rule]]\ntrigger = \"gh\"\nargs = \"r\"\nopen = \"https://git.example.com/{r}\"\n"
        val k = Kvick(RuleSet.layered(listOf(pack), user))
        assertEquals("https://git.example.com/x", k.topUri("gh x"))
        assertEquals(1, k.suggest("gh x", 0).count { it.title.contains("github.com") || it.title.contains("example.com") })
        assertEquals("https://www.npmjs.com/package/croner", k.topUri("npm croner"))
    }

    @Test fun emptyInputShowsRecent() {
        var k = engine()
        val c = k.top("gh ombryt", 0)!!
        k = k.record("gh ombryt", c, 0)
        assertEquals(c.target, k.suggest("", 0).first().target)
    }

    @Test fun badRules() {
        assertFailsWith<RulesException> { RuleSet.parse("[[rule]]\ntrigger = \"x\"\n") }
        assertFailsWith<RulesException> { RuleSet.parse("[[rule]]\ntrigger = \"x\"\npattern = \"{a\"\nopen = \"u\"\n") }
        assertFailsWith<RulesException> { RuleSet.parse("[[rule]]\ntrigger = \"x\"\naction = \"explode\"\n") }
        assertFailsWith<RulesException> { RuleSet.parse("not toml at all = = =") }
    }

    @Test fun fuzzy() {
        assertEquals(1.0, Fuzzy.score(listOf("croner", "py"), "croner-py"))
        assertTrue(Fuzzy.score(listOf("cr", "p"), "croner-py") > Fuzzy.score(listOf("cr"), "croner-py") - 0.5)
        assertEquals(0.0, Fuzzy.score(listOf("py", "croner"), "croner-py"))
    }

    @Test fun ownerAbbreviatedFirst() {
        val idx = index + listOf(Repo("hexagon", "spotweb"), Repo("hexagon", "sessions"), Repo("hexagon", "seeker"))
        val hs = engine(idx).suggest("gh h s", 0).map { (it.target as? Target.Open)?.uri }
        assertTrue(hs.indexOf("https://github.com/hexagon/h-s") > 2 || "https://github.com/hexagon/h-s" !in hs, "the guess is below the index: $hs")
        assertTrue("https://github.com/h/s" !in hs, "h is the owner: $hs")
        assertEquals("https://github.com/hexagon/spotweb", engine(idx).topUri("gh h sp"))
        // Without an index: the first word as the user's own owner.
        assertEquals("https://github.com/hexagon/spotweb", engine(emptyList()).topUri("gh h spotweb"))
    }

    @Test fun usedMatchComesFirst() {
        val many = (1..8).map { Repo("hexagon", "s$it") } + Repo("hexagon", "spotweb")
        var e = engine(many)
        assertTrue(e.suggest("gh h s", 0).none { (it.target as? Target.Open)?.uri == "https://github.com/hexagon/spotweb" }, "cut before use")
        val spot = e.suggest("gh spotweb", 0).first()
        e = e.record("gh spotweb", spot, 0)
        assertEquals("https://github.com/hexagon/spotweb", e.topUri("gh h s", 1000))
        assertEquals("https://github.com/hexagon/spotweb", e.topUri("gh s", 1000))
    }
}

class PackSettingTest {
    private val pack = """
        [pack]
        name = "everyday"

        [[setting]]
        key = "wikipedia_lang"
        title = "Wikipedia language"
        default = "en"

        [[rule]]
        trigger = "w"
        args = "q..."
        open = "https://{wikipedia_lang}.wikipedia.org/w/index.php?search={q|join:+}"
    """.trimIndent()

    @Test fun defaultThenUserValue() {
        val k = Kvick(RuleSet(listOf(RuleSet.parse(pack))))
        kotlin.test.assertEquals(Target.Open("https://en.wikipedia.org/w/index.php?search=x"), k.top("w x", 0)?.target)
        val user = RulesFile(defaults = mapOf("wikipedia_lang" to "sv"))
        val k2 = Kvick(RuleSet(listOf(RuleSet.parse(pack)), listOf(user)))
        kotlin.test.assertEquals(Target.Open("https://sv.wikipedia.org/w/index.php?search=x"), k2.top("w x", 0)?.target)
    }

    @Test fun badSettings() {
        kotlin.test.assertFailsWith<RulesException> { RuleSet.parse("[[setting]]\nkey = \"Bad Key\"\ntitle = \"x\"") }
        kotlin.test.assertFailsWith<RulesException> { RuleSet.parse("[[setting]]\nkey = \"a\"\ntitle = \"x\"\ntype = \"choice\"") }
    }
}

class RequiredSettingTest {
    private val pack = RuleSet.parse(
        """
        [pack]
        name = "github"

        [[setting]]
        key = "github_owner"
        title = "Your GitHub user"
        required = true

        [[rule]]
        trigger = "gh"
        args = "repo..."
        open = "https://github.com/{github_owner}/{repo}"
        """.trimIndent(),
    )

    @Test fun offersSetupUntilSet() {
        val unset = Kvick(RuleSet(listOf(pack)))
        assertTrue(unset.suggest("gh croner", 0).any { it.target == Target.Configure("github") })
        assertTrue(unset.suggest("yt x", 0).none { it.target is Target.Configure })
        val set = Kvick(RuleSet(listOf(pack), listOf(RulesFile(defaults = mapOf("github_owner" to "hexagon")))))
        assertTrue(set.suggest("gh croner", 0).none { it.target is Target.Configure })
        assertEquals(Target.Open("https://github.com/hexagon/croner"), set.top("gh croner", 0)?.target)
    }
}
