package io.github.hexagon.kvick.core

class CompiledRule(val rule: Rule) {
    val pattern: Pattern = when {
        rule.pattern != null && rule.args != null ->
            throw RulesException("Rule '${rule.trigger}' has both args and pattern")
        rule.pattern != null -> Pattern(rule.pattern)
        rule.args != null -> Pattern.fromArgs(rule.args)
        else -> Pattern("")
    }

    /** The placeholder a resolver fills in: the first rest placeholder, or else the first one. */
    val resolved: Placeholder? = if (rule.resolve == null) null else
        pattern.placeholders.firstOrNull { it.type == Placeholder.Type.REST } ?: pattern.placeholders.firstOrNull()

    init {
        if (rule.resolve != null && resolved == null) {
            throw RulesException("Rule '${rule.trigger}' resolves but has no placeholder")
        }
    }
}
