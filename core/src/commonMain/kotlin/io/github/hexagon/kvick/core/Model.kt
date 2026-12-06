package io.github.hexagon.kvick.core

import kotlinx.serialization.Serializable

/** One rules file, as written in TOML: the user's rules.toml or a pack from kvick-rules. */
@Serializable
data class RulesFile(
    val pack: Pack? = null,
    val defaults: Map<String, String> = emptyMap(),
    val alias: Map<String, String> = emptyMap(),
    val rule: List<Rule> = emptyList(),
)

@Serializable
data class Pack(
    val name: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
)

@Serializable
data class Rule(
    val trigger: String,
    /** Shorthand for a pattern of placeholders only: `"repo..."` is `"{repo...}"`. */
    val args: String? = null,
    val pattern: String? = null,
    /** A resolver that turns the first rest placeholder into candidates, such as `github_repo`. */
    val resolve: String? = null,
    val open: String? = null,
    val action: String? = null,
    val description: String? = null,
    val examples: List<Example> = emptyList(),
)

@Serializable
data class Example(
    val input: String,
    val open: String? = null,
    val action: String? = null,
    val seconds: Long? = null,
)

/** What running a candidate does. */
@Serializable
sealed interface Target {
    /** Stable identity, for ranking by use. */
    val key: String

    @Serializable
    data class Open(val uri: String) : Target {
        override val key get() = uri
    }

    @Serializable
    data class Timer(val seconds: Long) : Target {
        override val key get() = "timer:$seconds"
    }
}

data class Candidate(
    val title: String,
    val subtitle: String,
    val target: Target,
    val score: Double,
    val source: Source = Source.RULE,
) {
    enum class Source { ALIAS, RULE, HISTORY, SEARCH }
}
