package io.github.hexagon.kvick.core

import net.peanuuutz.tomlkt.Toml

/**
 * The rules in use, in two layers.
 *
 * - [packs]: the default rules, from Hexagon/kvick-rules. Their triggers are reserved there and keep their meaning.
 * - [user]: the user's own rules.toml on this device. A trigger defined here replaces the default rules for that
 *   trigger entirely, so each device can make the first word mean what it wants. Defaults and aliases from the user
 *   win over the packs'.
 */
class RuleSet(packs: List<RulesFile>, user: List<RulesFile> = emptyList()) {
    private val files = packs + user

    /** The layers, to build a copy with one more user file. */
    val packsAndUser: Pair<List<RulesFile>, List<RulesFile>> = packs to user
    /** Pack settings' defaults, then each file's [defaults] in order: the user's values and rules.toml win. */
    val defaults: Map<String, String> = files.fold(emptyMap()) { acc, f ->
        acc + f.setting.filter { it.default.isNotBlank() }.associate { it.key to it.default } + f.defaults
    }
    val aliases: Map<String, String> = files.fold(emptyMap()) { acc, f -> acc + f.alias.mapKeys { it.key.lowercase() } }

    /** Required pack settings that have no value yet, by trigger: (pack name, setting). */
    val unsetRequired: Map<String, List<Pair<String, Setting>>> = packs.flatMap { f ->
        val name = f.pack?.name ?: return@flatMap emptyList()
        val missing = f.setting.filter { it.required && defaults[it.key].isNullOrBlank() }
        f.rule.map { it.trigger.lowercase() }.distinct().map { t -> t to missing.map { name to it } }
    }.filter { it.second.isNotEmpty() }.toMap()

    /** Triggers the user's own rules take over from the packs. */
    val overridden: Set<String> = user.flatMap { f -> f.rule.map { it.trigger.lowercase() } }.toSet()

    val rules: List<CompiledRule> =
        user.flatMap { f -> f.rule.map { CompiledRule(it) } } +
            packs.flatMap { f -> f.rule.filter { it.trigger.lowercase() !in overridden }.map { CompiledRule(it) } }

    companion object {
        private val toml = Toml { ignoreUnknownKeys = false }

        /** Parses TOML; throws [RulesException] with a readable message on errors. */
        fun parse(text: String): RulesFile = try {
            toml.decodeFromString(RulesFile.serializer(), text).also { validate(it) }
        } catch (e: RulesException) {
            throw e
        } catch (e: Exception) {
            throw RulesException(e.message ?: "Invalid rules file")
        }

        fun of(vararg texts: String) = RuleSet(texts.map { parse(it) })

        fun layered(packs: List<String>, user: String?) =
            RuleSet(packs.map { parse(it) }, listOfNotNull(user?.let { parse(it) }))

        private val SETTING_KEY = Regex("^[a-z][a-z0-9_]*$")

        private fun validate(file: RulesFile) {
            for (st in file.setting) {
                if (!SETTING_KEY.matches(st.key)) throw RulesException("Setting key '${st.key}' must be lowercase letters, digits and _")
                if (st.type !in Setting.types) throw RulesException("Setting '${st.key}': unknown type '${st.type}'")
                if (st.type == Setting.CHOICE && st.options.isEmpty()) throw RulesException("Setting '${st.key}' is a choice without options")
            }
            if (file.setting.map { it.key }.toSet().size != file.setting.size) throw RulesException("A setting key is repeated")
            for (r in file.rule) {
                if (r.trigger.isBlank() || r.trigger.any { it.isWhitespace() }) {
                    throw RulesException("Rule trigger must be one word: '${r.trigger}'")
                }
                if ((r.open == null) == (r.action == null)) {
                    throw RulesException("Rule '${r.trigger}' needs exactly one of open or action")
                }
                if (r.action != null && r.action !in Actions.known) {
                    throw RulesException("Rule '${r.trigger}': unknown action '${r.action}'")
                }
                CompiledRule(r) // compiles the pattern, throwing on errors
            }
        }
    }
}

class RulesException(message: String) : Exception(message)

object Actions {
    const val TIMER = "timer"
    const val SETTINGS = "settings"
    const val ALARM = "alarm"
    val known = setOf(TIMER, SETTINGS, ALARM)
}
