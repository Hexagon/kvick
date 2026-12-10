package io.github.hexagon.kvick.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnswerTest {
    private fun answer(input: String): String? =
        Answer.candidates(input).maxByOrNull { it.score }?.let { (it.target as Target.Copy).text }

    @Test fun arithmetic() {
        assertEquals("28.75", answer("23*1.25"))
        assertEquals("28.75", answer("= 23*1.25"))
        assertEquals("14", answer("2 + 3 * 4"))
        assertEquals("20", answer("(2 + 3) * 4"))
        assertEquals("1024", answer("2^10"))
        assertEquals("-1", answer("2 - 3"))
        assertEquals("0.3333333333", answer("1/3"))
        assertEquals("3.333333333", answer("10/3"))
        assertEquals("12", answer("3x4"))
        assertEquals("3.75", answer("1,5 * 2,5"))
        assertEquals("0.3", answer("0.1 + 0.2"))
    }

    @Test fun percent() {
        assertEquals("12", answer("15% of 80"))
        assertEquals("220", answer("200 + 10%"))
        assertEquals("180", answer("200 - 10%"))
        assertEquals("30", answer("200 * 15%"))
    }

    @Test fun functionsAndConstants() {
        assertEquals("1.414213562", answer("sqrt(2)"))
        assertEquals("6.283185307", answer("= 2*pi"))
        assertEquals("3", answer("= log(1000)"))
    }

    @Test fun notMath() {
        assertNull(answer("42"))
        assertNull(answer("gh croner"))
        assertNull(answer("0701-234567"))
        assertNull(answer("+46 70 123 45 67"))
        assertNull(answer("2026-12-10"))
        assertNull(answer("kvick-2"))
        assertNull(answer("t 12m"))
        assertNull(answer("1/0"))
        assertNull(answer("= foo"))
    }

    @Test fun units() {
        assertEquals("22.22222222 °C", answer("72f c"))
        assertEquals("212 °F", answer("100 c to f"))
        assertEquals("3.106855961 mi", answer("5 km to mi"))
        assertEquals("62.13711922 mph", answer("100 kmh mph"))
        assertEquals("2.204622622 lb", answer("1 kg in lb"))
        assertEquals("29.57352956 ml", answer("1 fl oz ml"))
        assertEquals("0.3962580785 gal", answer("1,5 liter"))
        assertEquals("0.9536743164 MiB", answer("1 mb mib"))
        assertEquals("150 min", answer("2.5 h min"))
    }

    @Test fun unitAloneShowsItsCounterpart() {
        assertEquals("100.4 °F", answer("38 c"))
        assertEquals("1.892705892 l", answer("0.5 gal"))
        assertEquals("16.40419948 ft", answer("5 m"))
        assertTrue(Answer.candidates("5 m").all { it.score < 80 }, "below a rule's match")
        assertNull(answer("5 min"))
        assertNull(answer("10k"))
    }

    @Test fun incompatibleUnits() = assertNull(answer("5 km to kg"))

    @Test fun inTheEngine() {
        val engine = Kvick(RuleSet.of(""))
        val top = engine.top("12*12", 0)
        assertEquals(Target.Copy("144"), top?.target)
        val c = top!!
        assertTrue(engine.record("12*12", c, 0).usage.entries.isEmpty(), "answers are not history")
    }

    @Test fun format() {
        assertEquals("0", Answer.format(0.0))
        assertEquals("1000000", Answer.format(1e6))
        assertEquals("1e-12", Answer.format(1e-12))
        assertEquals("1.5e20", Answer.format(1.5e20))
    }
}
