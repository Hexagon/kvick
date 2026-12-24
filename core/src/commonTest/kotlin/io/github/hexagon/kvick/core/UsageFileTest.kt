package io.github.hexagon.kvick.core

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** usage.json: the history must survive new versions of Kvick. */
class UsageFileTest {
    private fun entry(target: String) = """{"target":$target,"title":"t","subtitle":"s","times":[1,2],"inputs":["gh croner"]}"""

    /** Every target, as 0.1.4 and earlier saved it. Do not change: users have files like this. */
    @Test fun readsAHistorySavedBy014() {
        val p = "io.github.hexagon.kvick.core.Target"
        val saved = mapOf(
            """{"type":"$p.Open","uri":"https://github.com/hexagon/croner"}""" to Target.Open("https://github.com/hexagon/croner"),
            """{"type":"$p.Timer","seconds":600}""" to Target.Timer(600),
            """{"type":"$p.Alarm","hour":7,"minute":30,"label":null}""" to Target.Alarm(7, 30),
            """{"type":"$p.Settings","page":"wifi"}""" to Target.Settings("wifi"),
            """{"type":"$p.App","id":"com.sonelli.juicessh"}""" to Target.App("com.sonelli.juicessh"),
            """{"type":"$p.AddAlias","name":"j","value":"app:x","label":"X"}""" to Target.AddAlias("j", "app:x", "X"),
            """{"type":"$p.Configure","pack":"github"}""" to Target.Configure("github"),
            """{"type":"$p.Copy","text":"4"}""" to Target.Copy("4"),
            """{"type":"$p.Notice","message":"no"}""" to Target.Notice("no"),
        )
        val text = saved.entries.joinToString(",", """{"entries":{""", "}}") { (json, t) -> "\"${t.key}\":${entry(json)}" }
        val usage = Usage.decode(text)
        assertEquals(saved.values.associateBy { it.key }, usage.entries.mapValues { it.value.target })
        assertEquals(Usage.Entry(Target.Timer(600), "t", "s", listOf(1, 2), listOf("gh croner")), usage.entries["timer:600"])
        assertEquals(usage, Usage.decode(Json.encodeToString(usage)), "and again once saved by this version")
    }

    /** The names in the file, which must not follow the classes when they are renamed or moved. */
    @Test fun targetsHaveFixedNames() {
        val targets = listOf(
            Target.Open("u"), Target.Timer(1), Target.Alarm(1, 2), Target.Settings("p"), Target.App("i"),
            Target.AddAlias("n", "v", "l"), Target.Configure("p"), Target.Copy("t"), Target.Notice("m"),
        )
        val types = targets.map { Regex("\"type\":\"(.*?)\"").find(Json.encodeToString<Target>(it))!!.groupValues[1] }
        assertEquals(listOf("open", "timer", "alarm", "settings", "app", "add-alias", "configure", "copy", "notice"), types)
    }

    @Test fun anUnreadableEntryIsLeftOut() {
        val text = """{"entries":{
            "a":${entry("""{"type":"open","uri":"https://a.example"}""")},
            "b":${entry("""{"type":"from-a-later-version","x":1}""")},
            "c":${entry("""{"type":"timer"}""")},
            "d":5,
            "e":{"target":"x"}}}"""
        assertEquals(setOf("a"), Usage.decode(text).entries.keys)
        assertTrue(Usage.decode("""{"entries":{}}""").entries.isEmpty())
    }

    @Test fun aDamagedFileIsAnError() {
        for (text in listOf("", "x", "[]", "{}", """{"entries":5}""", """{"entries":{"a":{"targ""")) {
            assertFailsWith<IllegalArgumentException>(text) { Usage.decode(text) }
        }
    }
}
