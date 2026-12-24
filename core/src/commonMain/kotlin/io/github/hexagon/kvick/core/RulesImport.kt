package io.github.hexagon.kvick.core

/**
 * Import of a rules file into the user's rules.toml: a backup, someone else's file, or a pack from kvick-rules.
 *
 * [plan] lists what the file holds and what each part would do here; the user picks, and [apply] adds the picked
 * parts with [RulesEditor], so what they already have keeps its comments and order. Nothing is replaced unless the
 * user picks it. Export needs no code here: it is rules.toml as it is.
 */
object RulesImport {
    /** The largest file the apps read, in bytes. The largest pack is a few kB. */
    const val MAX_BYTES = 256 * 1024

    enum class Kind { SHORTCUT, COMMAND, DEFAULT }

    enum class Status {
        /** Nothing here has that name. */
        NEW,
        /** The default packs use the trigger; the imported one would win on this device. */
        REPLACES_DEFAULT,
        /** The user has something else by that name, which would be replaced. Not picked beforehand. */
        REPLACES_OWN,
        /** Already here: nothing to do. */
        SAME,
    }

    /**
     * One thing to import: a shortcut, a `[defaults]` value, or all the rules of a trigger (they belong together: a
     * trigger in the user's file replaces the packs' rules for it). [lines] is what it does, for the user to read.
     */
    data class Item(
        val kind: Kind,
        val name: String,
        val lines: List<String>,
        val status: Status,
        /** The strictest kind of link in it. [Links.Kind.OTHER] is not picked beforehand, and BLOCKED cannot be. */
        val link: Links.Kind = Links.Kind.KNOWN,
    ) {
        val blocked get() = link == Links.Kind.BLOCKED
        val key get() = "$kind:$name"
    }

    data class Plan(
        val items: List<Item>,
        /** Settings the file's rules need and that have no value here: to be set under `[defaults]`. */
        val unset: List<Setting>,
        internal val text: String,
        internal val file: RulesFile,
    ) {
        /** The [Item.key]s picked beforehand: everything that replaces nothing of the user's own and opens known links. */
        val suggested: Set<String>
            get() = items.filter { it.link == Links.Kind.KNOWN && (it.status == Status.NEW || it.status == Status.REPLACES_DEFAULT) }.map { it.key }.toSet()
    }

    /**
     * What importing [imported] into the user's rules [text] would do. [packs] are all default packs, [disabled] the
     * names of those turned off, and [values] the pack settings the user has set in the app. Throws
     * [RulesException] when either file does not parse.
     */
    fun plan(text: String, imported: String, packs: List<RulesFile>, disabled: Set<String>, values: Map<String, String>): Plan {
        val own = RulesEditor.read(text) ?: throw RulesException("Your rules.toml has an error. Fix it under Advanced first.")
        val clean = imported.removePrefix("\uFEFF").replace("\r\n", "\n")
        val file = if (clean.isBlank()) RulesFile() else RuleSet.parse(clean)

        val ownRules = own.rule.groupBy { it.trigger.lowercase() }
        val ownAliases = own.alias.entries.associate { it.key.lowercase() to it.value }
        val packRules = packs.filter { it.pack?.name !in disabled }.flatMap { it.rule }.groupBy { it.trigger.lowercase() }
        val fileRules = file.rule.groupBy { it.trigger.lowercase() }
        val fileAliases = file.alias.entries.associate { it.key.lowercase() to it.value }

        val aliases = fileAliases.map { (name, value) ->
            val mine = ownAliases[name]
            val status = when {
                mine != null && (mine == value || mine == RulesEditor.aliasValue(value)) -> Status.SAME
                mine != null || (name in ownRules && name !in fileRules) -> Status.REPLACES_OWN
                name in packRules -> Status.REPLACES_DEFAULT
                else -> Status.NEW
            }
            val target = RulesEditor.aliasValue(value)
            Item(Kind.SHORTCUT, name, listOf(target), status, if (target.startsWith(Shortcut.APP_SCHEME)) Links.Kind.KNOWN else Links.kind(target))
        }
        val commands = fileRules.map { (trigger, rules) ->
            val mine = ownRules[trigger]
            val status = when {
                mine == rules -> Status.SAME
                mine != null || (trigger in ownAliases && trigger !in fileAliases) -> Status.REPLACES_OWN
                packRules[trigger] == rules -> Status.SAME
                trigger in packRules -> Status.REPLACES_DEFAULT
                else -> Status.NEW
            }
            Item(Kind.COMMAND, trigger, rules.map { "${it.trigger} ${RulesEditor.wordsOf(it)}".trim() + " → " + (it.open ?: it.action) }, status, rules.mapNotNull { it.open }.maxOfOrNull(Links::templateKind) ?: Links.Kind.KNOWN)
        }

        val set = values.filterValues { it.isNotBlank() } + own.defaults
        val known = packs.flatMap { p -> p.setting.map { it.key } }.toSet()
        // A pack of the user's own has no page in the settings: its settings' values go into [defaults].
        val settings = file.setting.filter { it.key !in known && it.key !in set && file.defaults[it.key].isNullOrBlank() }
        val defaults = (settings.associate { it.key to it.default } + file.defaults).filterValues { it.isNotBlank() }.map { (key, value) ->
            val status = when (set[key]) {
                null -> Status.NEW
                value -> Status.SAME
                else -> Status.REPLACES_OWN
            }
            Item(Kind.DEFAULT, key, listOf(value), status, if (key == "search_url") Links.templateKind(value) else Links.Kind.KNOWN)
        }
        return Plan(aliases + commands + defaults, settings.filter { it.required && it.default.isBlank() }, clean, file)
    }

    /**
     * The user's rules [text] with the items of [plan] whose key is in [picked], never a blocked one. When the user has nothing of their
     * own yet ([untouched]) and picks everything, it is the imported file as it is, with its comments, so an
     * exported file comes back unchanged on a new device.
     */
    fun apply(text: String, plan: Plan, picked: Set<String>, untouched: Boolean): String {
        val file = plan.file
        val items = plan.items.filter { it.status != Status.SAME }
        val chosen = items.filter { it.key in picked && !it.blocked }
        if (chosen.isEmpty()) return text
        if (untouched && chosen.size == items.size && file.pack == null && file.setting.isEmpty()) return plan.text

        val aliases = chosen.filter { it.kind == Kind.SHORTCUT }.map { it.name }
        val triggers = chosen.filter { it.kind == Kind.COMMAND }.map { it.name }.toSet()
        val fileTriggers = file.rule.map { it.trigger.lowercase() }.toSet()
        val fileAliases = file.alias.keys.map { it.lowercase() }.toSet()

        // First what they replace: by the same name, whether it is a shortcut or a command here.
        var out = text
        val own = RulesEditor.read(text) ?: throw RulesException("Your rules.toml has an error.")
        val dropRules = triggers + aliases.filter { it !in fileTriggers }
        own.rule.indices.reversed().filter { own.rule[it].trigger.lowercase() in dropRules }.forEach { out = RulesEditor.removeRule(out, it) }
        val dropAliases = aliases + triggers.filter { it !in fileAliases }
        own.alias.keys.filter { it.lowercase() in dropAliases }.forEach { out = RulesEditor.removeAlias(out, it) }

        // A new shortcut goes first in [alias], so the last is added first to keep the file's order.
        aliases.reversed().forEach { name ->
            out = RulesEditor.setAlias(out, null, name, file.alias.entries.last { it.key.lowercase() == name }.value)
        }
        file.rule.filter { it.trigger.lowercase() in triggers }.forEach { out = RulesEditor.setRule(out, null, it) }
        chosen.filter { it.kind == Kind.DEFAULT }.forEach { out = RulesEditor.setDefault(out, it.name, it.lines.single()) }
        return out
    }
}
