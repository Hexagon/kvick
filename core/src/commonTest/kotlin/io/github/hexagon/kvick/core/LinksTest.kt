package io.github.hexagon.kvick.core

import io.github.hexagon.kvick.core.Links.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinksTest {
    private val blocked = listOf(
        "file:///tmp/x", "FILE:/tmp/x", "javascript:x", "intent:x", "content://x/y", "data:text/plain,x", "url:https://x",
        "C:\\x", "c:/x", "\\\\host\\x", "//host/x", "/tmp/x", "example", "", " https://example.com", "https://a\nb",
    )

    @Test fun kinds() {
        for (u in listOf("https://example.com", "HTTP://example.com", "geo:0,0?q=x", "tel:112", "sms:1?body=a b", "mailto:a@example.com"))
            assertEquals(Kind.KNOWN, Links.kind(u), u)
        for (u in listOf("spotify:search:x", "obsidian://open", "ms-settings:display")) assertEquals(Kind.OTHER, Links.kind(u), u)
        for (u in blocked) assertEquals(Kind.BLOCKED, Links.kind(u), u)
    }

    @Test fun templates() {
        assertEquals(Kind.KNOWN, Links.templateKind("https://{host}/{q|join:+}"))
        assertEquals(Kind.OTHER, Links.templateKind("{link}"))
        assertEquals(Kind.OTHER, Links.templateKind("{a}le:///x"))
        assertEquals(Kind.BLOCKED, Links.templateKind("file:///{q}"))
        assertEquals(Kind.BLOCKED, Links.templateKind("example.com/{q}"))
        assertEquals(Kind.BLOCKED, Links.templateKind("\\\\host\\{q}"))
    }

    @Test fun theEngineOffersNoBlockedLink() {
        for (u in blocked.filter { it.isNotBlank() && '\n' !in it }) {
            val value = u.trim().replace("\\", "\\\\")
            if (Links.kind(u.trim()) != Kind.BLOCKED) continue
            val engine = Kvick(RuleSet.of("[alias]\nzz = \"$value\"\n[[rule]]\ntrigger = \"yy\"\nargs = \"q\"\nopen = \"$value{q}\"\n"))
            for (input in listOf("zz", "yy a")) {
                val all = engine.suggest(input, 0)
                assertTrue(all.none { it.target is Target.Open && it.source != Candidate.Source.SEARCH }, "$input $u")
                assertEquals(Target.Notice(Links.BLOCKED_MESSAGE), all.first().target, "$input $u")
            }
        }
    }

    @Test fun aSchemeFromAValueIsCheckedToo() {
        val engine = Kvick(RuleSet.of("[defaults]\np = \"file\"\n[[rule]]\ntrigger = \"x\"\nargs = \"q\"\nopen = \"{p}:///{q}\"\n"))
        assertEquals(Target.Notice(Links.BLOCKED_MESSAGE), engine.top("x a", 0)?.target)
    }

    @Test fun earlierUsesAndTheWebSearchAreCheckedToo() {
        val old = Usage().record("doc", Candidate("doc", "", Target.Open("file:///x"), 1.0), 0)
        val engine = Kvick(RuleSet.of("[defaults]\nsearch_url = \"file:///{q}\"\n"), usage = old)
        assertEquals(emptyList(), engine.suggest("", 0))
        assertEquals(listOf<Target>(Target.Open("https://www.google.com/search?q=doc")), engine.suggest("doc", 0).map { it.target })
    }

    @Test fun ownSchemesAndBareHostsWork() {
        val engine = Kvick(RuleSet.of("[alias]\nsp = \"spotify:home\"\nhn = \"news.ycombinator.com\"\n"))
        assertEquals(Target.Open("spotify:home"), engine.top("sp", 0)?.target)
        assertEquals(Target.Open("https://news.ycombinator.com"), engine.top("hn", 0)?.target)
    }
}
