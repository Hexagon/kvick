package io.github.hexagon.kvick

enum class ModelStatus { READY, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

/**
 * A status and, when the model cannot be used, why: what the platform said, shown in the settings. [details] is the
 * full error with its stack trace and the AICore version, for the user to copy into a bug report. It stays on the
 * phone unless they paste it somewhere.
 */
data class ModelCheck(val status: ModelStatus, val reason: String? = null, val details: String? = null)
