package io.github.hexagon.kvick.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.math.exp

/**
 * What the user ran, and when: ranks results by how often and how recently they were chosen (frecency), and
 * remembers what was typed for each, so the same few characters find it next time.
 */
@Serializable
data class Usage(val entries: Map<String, Entry> = emptyMap()) {
    @Serializable
    data class Entry(
        val target: Target,
        val title: String,
        val subtitle: String,
        val times: List<Long> = emptyList(),
        val inputs: List<String> = emptyList(),
    )

    fun record(input: String, candidate: Candidate, now: Long): Usage {
        val key = candidate.target.key
        val old = entries[key]
        val norm = normalize(input)
        val entry = Entry(
            target = candidate.target,
            title = candidate.title,
            subtitle = candidate.subtitle,
            times = ((old?.times ?: emptyList()) + now).takeLast(MAX_TIMES),
            inputs = (listOf(norm) + (old?.inputs ?: emptyList()).filter { it != norm }).take(MAX_INPUTS),
        )
        val all = entries + (key to entry)
        val kept = if (all.size <= MAX_ENTRIES) all else
            all.entries.sortedByDescending { frecency(it.value, now) }.take(MAX_ENTRIES).associate { it.key to it.value }
        return Usage(kept)
    }

    fun forget(key: String) = Usage(entries - key)

    /** Sum over uses of e^(-age/τ): about 1 per recent use, fading over weeks. */
    fun frecency(key: String, now: Long): Double = entries[key]?.let { frecency(it, now) } ?: 0.0

    /**
     * How well [input] matches what was typed for this key before: 1 for the same input; 0.8 when it is the same
     * first word and each later word starts the matching earlier word (`gh h c` after `gh hexagon croner`); 0.6 when
     * it is the start of an earlier input; 0.5 when it abbreviates the first words of a longer one; 0.4 and 0.3 when
     * the first word, the trigger, is abbreviated too (`g h c`). Equal matches are then ordered by frecency.
     */
    fun inputMatch(key: String, input: String): Double {
        val norm = normalize(input)
        if (norm.isEmpty()) return 0.0
        val inputs = entries[key]?.inputs ?: return 0.0
        return inputs.maxOfOrNull { match(norm, it) } ?: 0.0
    }

    companion object {
        const val MAX_TIMES = 30
        const val MAX_INPUTS = 8
        const val MAX_ENTRIES = 500
        private const val TAU_MS = 14.0 * 24 * 3600 * 1000

        /** Up to 0.1.4 a target's type was saved as its class name: this prefix and one of [OLD_TYPES]. */
        private const val OLD_PREFIX = "io.github.hexagon.kvick.core.Target."
        private val OLD_TYPES = mapOf(
            "Open" to "open", "Timer" to "timer", "Alarm" to "alarm", "Settings" to "settings", "App" to "app",
            "AddAlias" to "add-alias", "Configure" to "configure", "Copy" to "copy", "Notice" to "notice",
        )
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Reads a saved history, also one from an earlier version. An entry that cannot be read is left out, so it
         * does not take the others with it; throws an [IllegalArgumentException] if [text] is not a history at all.
         */
        fun decode(text: String): Usage {
            val entries = json.parseToJsonElement(text).jsonObject["entries"]?.jsonObject
                ?: throw IllegalArgumentException("No entries")
            return Usage(
                entries.mapNotNull { (key, e) ->
                    try {
                        key to json.decodeFromJsonElement<Entry>(withCurrentType(e))
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }.toMap(),
            )
        }

        private fun withCurrentType(entry: JsonElement): JsonElement {
            if (entry !is JsonObject) return entry
            val target = entry["target"] as? JsonObject ?: return entry
            val type = (target["type"] as? JsonPrimitive)?.content ?: return entry
            val current = OLD_TYPES[type.removePrefix(OLD_PREFIX)].takeIf { type.startsWith(OLD_PREFIX) } ?: return entry
            return JsonObject(entry + ("target" to JsonObject(target + ("type" to JsonPrimitive(current)))))
        }

        fun match(input: String, earlier: String): Double {
            if (input == earlier) return 1.0
            val a = input.split(' ')
            val b = earlier.split(' ')
            // Word by word, each typed word the start of the earlier one; the first word too (`g h c`).
            val words = a.size <= b.size && a.indices.all { b[it].startsWith(a[it]) }
            val sameTrigger = a[0] == b[0]
            return when {
                words && sameTrigger && a.size == b.size -> 0.8
                earlier.startsWith(input) -> 0.6
                words && sameTrigger -> 0.5
                words && a.size == b.size -> 0.4
                words -> 0.3
                else -> 0.0
            }
        }

        fun normalize(input: String) = input.trim().lowercase().replace(Regex("\\s+"), " ")

        private fun frecency(e: Entry, now: Long) = e.times.sumOf { exp(-(now - it).coerceAtLeast(0) / TAU_MS) }
    }
}
