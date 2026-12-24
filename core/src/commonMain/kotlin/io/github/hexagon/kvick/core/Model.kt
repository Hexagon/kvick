package io.github.hexagon.kvick.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One rules file, as written in TOML: the user's rules.toml or a pack from kvick-rules. */
@Serializable
data class RulesFile(
    val pack: Pack? = null,
    val defaults: Map<String, String> = emptyMap(),
    val alias: Map<String, String> = emptyMap(),
    val rule: List<Rule> = emptyList(),
    /** Settings a pack offers the user, shown in the app's settings under the pack. */
    val setting: List<Setting> = emptyList(),
)

/**
 * A pack's setting: a value the user sets in the app (under the pack in the settings), used in `open` as
 * `{key}` like any default. Its [default] applies until the user sets it; empty means unset.
 */
@Serializable
data class Setting(
    val key: String,
    val title: String,
    val description: String = "",
    /** `text`, `list` (comma separated) or `choice` (one of [options]). */
    val type: String = TEXT,
    val default: String = "",
    val options: List<String> = emptyList(),
    val placeholder: String = "",
    /** Needed by the pack's rules: until it is set, its triggers offer a row that opens the setting. */
    val required: Boolean = false,
) {
    companion object {
        const val TEXT = "text"
        const val LIST = "list"
        const val CHOICE = "choice"
        val types = setOf(TEXT, LIST, CHOICE)
    }
}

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
    /** For `action = "alarm"`: the time as `HH:MM`. */
    val time: String? = null,
    /** For `action = "settings"`: the page, as in [SettingsPages]; empty for the main settings. */
    val page: String? = null,
)

/** What running a candidate does. */
@Serializable
sealed interface Target {
    /** Stable identity, for ranking by use. */
    val key: String

    @Serializable
    @SerialName("open")
    data class Open(val uri: String) : Target {
        override val key get() = uri
    }

    @Serializable
    @SerialName("timer")
    data class Timer(val seconds: Long) : Target {
        override val key get() = "timer:$seconds"
    }

    /** Sets an alarm on the device's clock app, at [hour]:[minute], with an optional [label]. */
    @Serializable
    @SerialName("alarm")
    data class Alarm(val hour: Int, val minute: Int, val label: String? = null) : Target {
        override val key get() = "alarm:${ClockTime.format(hour, minute)}"
    }

    /** Opens a page of the device's settings: an id from [SettingsPages], `""` or `app:<id>`. */
    @Serializable
    @SerialName("settings")
    data class Settings(val page: String) : Target {
        override val key get() = "settings:$page"
    }

    /** Starts an installed app; [id] is its package on Android. */
    @Serializable
    @SerialName("app")
    data class App(val id: String) : Target {
        override val key get() = "${Shortcut.APP_SCHEME}$id"
    }

    /** Adds `name = value` to the user's aliases (`add juicessh as j`). Never recorded as a use. */
    @Serializable
    @SerialName("add-alias")
    data class AddAlias(val name: String, val value: String, val label: String) : Target {
        override val key get() = "add-alias:$name=$value"
    }

    /** Opens the settings of a pack, for a setting its rules need ([Setting.required]). */
    @Serializable
    @SerialName("configure")
    data class Configure(val pack: String) : Target {
        override val key get() = "configure:$pack"
    }

    /** An answer shown in the list ([Answer]): running it copies [text] to the clipboard. Never recorded as a use. */
    @Serializable
    @SerialName("copy")
    data class Copy(val text: String) : Target {
        override val key get() = "copy:$text"
    }

    /** Runs nothing: tells the user why (a shortcut that cannot be added, for example). */
    @Serializable
    @SerialName("notice")
    data class Notice(val message: String) : Target {
        override val key get() = "notice:$message"
    }
}

data class Candidate(
    val title: String,
    val subtitle: String,
    val target: Target,
    val score: Double,
    val source: Source = Source.RULE,
) {
    /** In order from most to least specific: a result found both ways keeps the first. */
    enum class Source { COMMAND, ALIAS, RULE, APP, HISTORY, SEARCH }
}
