package io.github.hexagon.kvick.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LinkTest {
    @Test
    fun linksAreRecognized() {
        assertEquals("https://example.com", Kvick.url("example.com"))
        assertEquals("https://kvick.56k.guru/download", Kvick.url("kvick.56k.guru/download"))
        assertEquals("https://www.svt.se/nyheter?x=1#a", Kvick.url("www.svt.se/nyheter?x=1#a"))
        assertEquals("http://example.com", Kvick.url("http://example.com"))
        assertEquals("HTTPS://Example.com/A", Kvick.url("HTTPS://Example.com/A"))
        assertEquals("http://localhost:8080/x", Kvick.url("localhost:8080/x"))
        assertEquals("http://192.168.1.1", Kvick.url("192.168.1.1"))
    }

    @Test
    fun otherTextIsNotALink() {
        for (t in listOf("", "gh croner", "1.5", "v1.2", "e.g", "example", "a 7:30", "example.com foo", "999.1.1.1", "https://"))
            assertNull(Kvick.url(t), t)
    }

    @Test
    fun aTypedLinkComesFirst() {
        val top = Kvick(RuleSet.of("")).suggest("github.com/hexagon", 0).first()
        assertEquals(Target.Open("https://github.com/hexagon"), top.target)
        assertEquals("Open github.com/hexagon", top.title)
        assertEquals(Candidate.Source.COMMAND, top.source)
    }
}
