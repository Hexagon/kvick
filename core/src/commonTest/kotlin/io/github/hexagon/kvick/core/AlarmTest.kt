package io.github.hexagon.kvick.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AlarmTest {
    private val k = Kvick(
        RuleSet.of(
            """
            [[rule]]
            trigger = "a"
            pattern = "{time}"
            action = "alarm"

            [[rule]]
            trigger = "a"
            pattern = "{time} {label...}"
            action = "alarm"
            """.trimIndent(),
        ),
    )

    @Test fun times() {
        assertEquals(7 to 0, ClockTime.parse("7"))
        assertEquals(7 to 30, ClockTime.parse("7:30"))
        assertEquals(7 to 30, ClockTime.parse("7.30"))
        assertEquals(7 to 30, ClockTime.parse("0730"))
        assertEquals(19 to 45, ClockTime.parse("19:45"))
        assertEquals(19 to 0, ClockTime.parse("7pm"))
        assertEquals(0 to 15, ClockTime.parse("12:15am"))
        assertNull(ClockTime.parse("25"))
        assertNull(ClockTime.parse("7:61"))
        assertNull(ClockTime.parse("13pm"))
    }

    @Test fun rules() {
        assertEquals(Target.Alarm(6, 45), k.top("a 6:45", 0)?.target)
        assertEquals(Target.Alarm(6, 45, "gym bag"), k.top("a 6:45 gym bag", 0)?.target)
        assertEquals(Candidate.Source.SEARCH, k.top("a 99", 0)?.source)
    }
}
