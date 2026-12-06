package io.github.hexagon.kvick.core

/**
 * A rule's pattern, matched against the words after the trigger.
 *
 * `{name}` is one word, `{name...}` the rest (one or more words), `{name:int}` a number, `{duration}` a duration
 * such as `10m` or `1h30`, and `{time}` a time of day such as `7`, `7:30`, `0730` or `7pm`. Other text is literal; spaces in it match any whitespace.
 */
class Pattern(val source: String) {
    private val names = mutableListOf<Placeholder>()
    private val regex: Regex

    /** Higher is more specific: literal text and typed placeholders, so `{repo...} pr` beats `{repo...}`. */
    val specificity: Int

    init {
        val sb = StringBuilder("^")
        var literal = 0
        var typed = 0
        var i = 0
        while (i < source.length) {
            val c = source[i]
            if (c == '{') {
                val end = source.indexOf('}', i)
                if (end < 0) throw RulesException("Unclosed '{' in pattern '$source'")
                val p = Placeholder.parse(source.substring(i + 1, end), source)
                names += p
                sb.append(p.regex)
                if (p.type != Placeholder.Type.WORD) typed++
                i = end + 1
            } else if (c.isWhitespace()) {
                while (i < source.length && source[i].isWhitespace()) i++
                sb.append("\\s+")
            } else {
                sb.append(Regex.escape(c.toString()))
                literal++
                i++
            }
        }
        sb.append("$")
        regex = Regex(sb.toString(), RegexOption.IGNORE_CASE)
        specificity = literal * 10 + typed * 5
        if (names.map { it.name }.toSet().size != names.size) {
            throw RulesException("Repeated placeholder in pattern '$source'")
        }
    }

    val placeholders: List<Placeholder> get() = names

    /** The captured values (each a list of words), or null if [args] does not match. */
    fun match(args: String): Map<String, List<String>>? {
        val m = regex.matchEntire(args.trim()) ?: return null
        return names.mapIndexed { idx, p ->
            val raw = m.groupValues[idx + 1]
            p.name to raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        }.toMap()
    }

    companion object {
        fun fromArgs(args: String): Pattern =
            Pattern(args.trim().split(Regex("\\s+")).joinToString(" ") { "{$it}" })
    }
}

data class Placeholder(val name: String, val type: Type) {
    enum class Type { WORD, REST, INT, DURATION, TIME, PHONE }

    val regex: String
        get() = when (type) {
            Type.WORD -> "(\\S+)"
            Type.REST -> "(.+?)"
            Type.INT -> "(\\d+)"
            Type.DURATION -> "(${Duration.REGEX})"
            Type.TIME -> "(${ClockTime.REGEX})"
            Type.PHONE -> "($PHONE_REGEX)"
        }

    companion object {
        private val NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")

        /** A phone number as one word: `0701234567`, `+46701234567`, `070-123 45 67` written `070-1234567`. */
        const val PHONE_REGEX = "\\+?[0-9][0-9-]{1,18}[0-9]"

        fun parse(spec: String, pattern: String): Placeholder {
            val s = spec.trim()
            val (name, type) = when {
                s.endsWith("...") -> s.removeSuffix("...") to Type.REST
                s.endsWith(":int") -> s.removeSuffix(":int") to Type.INT
                s.endsWith(":duration") -> s.removeSuffix(":duration") to Type.DURATION
                s == "duration" -> s to Type.DURATION
                s.endsWith(":time") -> s.removeSuffix(":time") to Type.TIME
                s == "time" -> s to Type.TIME
                s.endsWith(":phone") -> s.removeSuffix(":phone") to Type.PHONE
                else -> s to Type.WORD
            }
            if (!NAME.matches(name)) throw RulesException("Bad placeholder '{$spec}' in pattern '$pattern'")
            return Placeholder(name, type)
        }
    }
}

object Duration {
    /** `90` (minutes), `90s`, `10m`, `1h`, `1h30`, `1h30m`, `2m30s`. */
    const val REGEX = "\\d+(?:[hms]\\d*)*[hms]?"

    fun seconds(text: String): Long? {
        val t = text.trim().lowercase()
        if (!Regex(REGEX).matches(t)) return null
        if (t.all { it.isDigit() }) return t.toLong() * 60
        var total = 0L
        var num = StringBuilder()
        var lastUnit = ' '
        for (c in t) {
            if (c.isDigit()) {
                num.append(c)
            } else {
                val n = num.toString().toLongOrNull() ?: return null
                total += n * unit(c)
                lastUnit = c
                num = StringBuilder()
            }
        }
        if (num.isNotEmpty()) {
            // A trailing number takes the next smaller unit: 1h30 is 1h30m, 2m30 is 2m30s.
            val n = num.toString().toLong()
            total += n * when (lastUnit) { 'h' -> 60L; 'm' -> 1L; else -> 60L }
        }
        return total.takeIf { it > 0 }
    }

    private fun unit(c: Char) = when (c) { 'h' -> 3600L; 'm' -> 60L; else -> 1L }

    fun format(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return buildList {
            if (h > 0) add("${h}h")
            if (m > 0) add("${m}m")
            if (s > 0) add("${s}s")
        }.joinToString(" ")
    }
}

/** A time of day: `7`, `07`, `7:30`, `7.30`, `0730`, `19:45`, `7am`, `7:30pm`. */
object ClockTime {
    const val REGEX = "(?:\\d{1,2}(?:[:.]\\d{2})?(?:am|pm)?|\\d{4})"

    /** Hour and minute, or null if it is not a valid time. */
    fun parse(text: String): Pair<Int, Int>? {
        val t = text.trim().lowercase()
        if (!Regex(REGEX).matches(t)) return null
        val suffix = when { t.endsWith("am") -> "am"; t.endsWith("pm") -> "pm"; else -> "" }
        val digits = t.removeSuffix(suffix)
        val (h, m) = when {
            ':' in digits || '.' in digits -> digits.split(':', '.').let { it[0].toInt() to it[1].toInt() }
            digits.length == 4 -> digits.take(2).toInt() to digits.drop(2).toInt()
            else -> digits.toInt() to 0
        }
        val hour = when (suffix) {
            "am" -> if (h == 12) 0 else h
            "pm" -> if (h == 12) 12 else h + 12
            else -> h
        }
        if (suffix.isNotEmpty() && h !in 1..12) return null
        if (hour !in 0..23 || m !in 0..59) return null
        return hour to m
    }

    fun format(hour: Int, minute: Int) = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
}

