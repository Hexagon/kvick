package io.github.hexagon.kvick.core

import kotlin.random.Random

/**
 * The placeholder in the input box: something the user could type, picked at random each time the box opens. It
 * comes from what they have typed before, their shortcuts, or an example from a pack, so it teaches a command rather
 * than show the same one every time.
 */
object Hint {
    /** Longer hints do not fit the box on a phone. */
    const val MAX_LENGTH = 24

    fun pick(packs: List<RulesFile>, user: RulesFile?, usage: Usage, random: Random = Random.Default): String? {
        val history = usage.entries.values.flatMap { it.inputs }
        val shortcuts = user?.alias?.keys.orEmpty().toList()
        // Examples with words after the trigger show more than the trigger alone.
        val examples = (packs + listOfNotNull(user)).flatMap { f -> f.rule.flatMap { r -> r.examples.map { it.input } } }
            .filter { it.trim().contains(' ') }
        val sources = listOf(history, shortcuts, examples)
            .map { s -> s.map { it.trim() }.filter { it.isNotEmpty() && it.length <= MAX_LENGTH }.distinct() }
            .filter { it.isNotEmpty() }
        return sources.randomOrNull(random)?.random(random)
    }
}
