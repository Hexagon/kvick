package io.github.hexagon.kvick

enum class ModelStatus { READY, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

/** A status and, when the model cannot be used, why: what the platform said, shown in the settings. */
data class ModelCheck(val status: ModelStatus, val reason: String? = null)
