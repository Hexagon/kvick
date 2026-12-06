package io.github.hexagon.kvick.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhoneTest {
    private val k = Kvick(
        RuleSet.of(
            """
            [[rule]]
            trigger = "sms"
            pattern = "{number:phone} {message...}"
            open = "sms:{number}?body={message|join:%20}"
            """.trimIndent(),
        ),
    )

    private fun opens(input: String) = k.suggest(input, 0).map { it.target }.filterIsInstance<Target.Open>().map { it.uri }

    @Test
    fun numbersMatch() {
        assertEquals("sms:0701234567?body=on%20my%20way", opens("sms 0701234567 on my way").first())
        assertEquals("sms:070-1234567?body=hej", opens("sms 070-1234567 hej").first())
        assertEquals("sms:%2B46701234567?body=%C3%A5%C3%A4", opens("sms +46701234567 åä").first())
    }

    @Test
    fun wordsAreNotNumbers() {
        assertTrue(opens("sms hello there").none { it.startsWith("sms:") })
        assertTrue(opens("sms 7 hi").none { it.startsWith("sms:") })
        assertTrue(opens("sms 07-- hi").none { it.startsWith("sms:") })
    }
}
