package io.github.hexagon.kvick.core

/**
 * Fills `{name}` in a rule's `open` with captured words or defaults.
 *
 * Words are joined with `-` unless a filter says otherwise: `{q|join:+}`, `{q|join: }`. Each word is
 * percent-encoded, except `/` in values that came from a resolver (an `owner/repo`).
 */
object Template {
    private val PLACEHOLDER = Regex("\\{([A-Za-z_][A-Za-z0-9_]*)(?:\\|join:([^}]*))?\\}")

    fun fill(template: String, values: Map<String, List<String>>, raw: Set<String> = emptySet()): String =
        PLACEHOLDER.replace(template) { m ->
            val name = m.groupValues[1]
            val sep = if (m.groups[2] != null) m.groupValues[2] else "-"
            val words = values[name] ?: throw RulesException("Unknown placeholder '{$name}' in '$template'")
            words.joinToString(sep) { if (name in raw) it else encode(it) }
        }

    fun names(template: String): List<String> = PLACEHOLDER.findAll(template).map { it.groupValues[1] }.toList()

    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    fun encode(s: String): String = buildString {
        for (b in s.encodeToByteArray()) {
            val c = (b.toInt() and 0xff)
            if (c < 128 && UNRESERVED.indexOf(c.toChar()) >= 0) {
                append(c.toChar())
            } else {
                append('%')
                append("0123456789ABCDEF"[c shr 4])
                append("0123456789ABCDEF"[c and 15])
            }
        }
    }
}
