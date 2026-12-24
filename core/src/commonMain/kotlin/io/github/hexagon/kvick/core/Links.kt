package io.github.hexagon.kvick.core

/**
 * Which links Kvick opens. One policy for typed, written and imported rules, on every platform: the engine offers no
 * blocked link, the import shows and does not take them, and the platforms' runners refuse them as the last line.
 */
object Links {
    /** In order from most to least trusted: the strictest of several is the last. */
    enum class Kind {
        /** Web links, maps, calls and messages. */
        KNOWN,

        /** Another app's own scheme, such as `spotify:`. Fine in the user's own rules; not picked in an import. */
        OTHER,

        /** Files, scripts, and what is not a link at all. Never opened. */
        BLOCKED,
    }

    const val BLOCKED_MESSAGE = "Kvick can’t open this. A link starts with https:// or an app’s own scheme, such as spotify:"

    private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]+):") // two characters or more: `C:` is a drive
    private val SCHEME_START = Regex("^([A-Za-z][A-Za-z0-9+.-]*)?$")
    private val KNOWN = setOf("https", "http", "geo", "tel", "sms", "mailto")
    private val BLOCKED = setOf(
        "file", "content", "data", "javascript", "vbscript", "intent", "android-app", "jar",
        // Windows: these lead back to files, scripts or a search on another computer.
        "shell", "url", "search", "search-ms", "ms-msdt", "ms-officecmd", "mk",
    )

    /** The scheme of [uri] in lower case, or null if it has none. */
    fun scheme(uri: String): String? = SCHEME.find(uri)?.groupValues?.get(1)?.lowercase()

    fun kind(uri: String): Kind {
        if (uri.any { it.isISOControl() }) return Kind.BLOCKED
        return when (scheme(uri)) {
            null, in BLOCKED -> Kind.BLOCKED
            in KNOWN -> Kind.KNOWN
            else -> Kind.OTHER
        }
    }

    /**
     * The kind of a rule's `open`, before it is filled in. When a placeholder decides the scheme it cannot be known
     * here, so it is [Kind.OTHER]; the filled link is checked again when the rule is used.
     */
    fun templateKind(open: String): Kind {
        val scheme = open.substringBefore(':')
        if ('{' !in scheme) return kind(open)
        return if (SCHEME_START.matches(scheme.substringBefore('{'))) Kind.OTHER else Kind.BLOCKED
    }
}
