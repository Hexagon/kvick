package io.github.hexagon.kvick.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Android's regex engine (ICU) refuses a `}` or `]` that is not escaped outside a character class, where the JVM
 * takes it as a literal. Such a regex passes every JVM test and throws on the phone: in an `object`'s field, the
 * object cannot load at all (the rule editor closed the app that way). This reads the `Regex("…")` literals in the
 * source and fails on them.
 */
class RegexSyntaxTest {
    private val dirs = listOf("src/commonMain", "../android/app/src/main", "../desktop/src/main").map(::File)
    private val literal = Regex("Regex\\(\"((?:[^\"\\\\]|\\\\.)*)\"")

    @Test fun noBareClosingBrackets() {
        val bad = dirs.filter { it.isDirectory }.flatMap { d -> d.walk().filter { it.extension == "kt" }.toList() }.flatMap { f ->
            f.readLines().withIndex().flatMap { (i, line) ->
                literal.findAll(line).mapNotNull { m ->
                    val pattern = unescapeKotlin(m.groupValues[1])
                    bareClosing(pattern)?.let { "${f.name}:${i + 1}: '$it' in $pattern" }
                }.toList()
            }
        }
        assertTrue(bad.isEmpty(), "Escape these for Android:\n" + bad.joinToString("\n"))
    }

    @Test fun findsThem() {
        assertTrue(bareClosing("\\{[^}]*}") == '}')
        assertTrue(bareClosing("\\[x]") == ']')
        assertTrue(bareClosing("\\{[^}]*\\}") == null)
        assertTrue(bareClosing("[]a]\\d{1,4}[\\]]") == null)
    }

    /** The first `}` or `]` outside a character class that is not escaped and does not close a `{n,m}`. */
    private fun bareClosing(p: String): Char? {
        var i = 0
        var inClass = false
        var braceOpen = false
        while (i < p.length) {
            val c = p[i]
            when {
                c == '\\' -> i++
                inClass -> if (c == ']') inClass = false
                c == '[' -> {
                    inClass = true
                    if (p.getOrNull(i + 1) == '^') i++
                    if (p.getOrNull(i + 1) == ']') i++
                }
                c == '{' -> braceOpen = true
                c == '}' -> if (braceOpen) braceOpen = false else return c
                c == ']' -> return c
            }
            i++
        }
        return null
    }

    private fun unescapeKotlin(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                append(
                    when (val n = s[i + 1]) {
                        'n' -> '\n'
                        't' -> '\t'
                        else -> n
                    },
                )
                i += 2
            } else {
                append(s[i++])
            }
        }
    }
}
