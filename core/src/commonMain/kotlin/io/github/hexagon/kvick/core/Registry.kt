package io.github.hexagon.kvick.core

import kotlinx.serialization.Serializable
import net.peanuuutz.tomlkt.Toml

/** triggers.toml from Hexagon/kvick-rules: the default triggers, reserved for good. */
@Serializable
data class Registry(val triggers: Map<String, RegisteredTrigger> = emptyMap()) {
    fun isReserved(trigger: String) = trigger.lowercase() in triggers

    companion object {
        fun parse(text: String): Registry = Toml { ignoreUnknownKeys = true }.decodeFromString(serializer(), text)
    }
}

@Serializable
data class RegisteredTrigger(
    val pack: String,
    val meaning: String,
    val since: String,
    val retired: Boolean = false,
)
