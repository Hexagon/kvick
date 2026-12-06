package io.github.hexagon.kvick

enum class ModelStatus { READY, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

/**
 * A status and, when the model cannot be used, why: what the platform said, shown in the settings. [details] is the
 * full error with its stack trace and the AICore version, for the user to copy into a bug report. It stays on the
 * phone unless they paste it somewhere.
 */
/**
 * The model's download, as AICore reports it: bytes so far and in all (0 until AICore says), and the error if it
 * failed. Kept for the whole process, so leaving the settings does not lose it.
 */
data class ModelDownload(val done: Long = 0, val total: Long = 0, val error: String? = null, val running: Boolean = true)

data class ModelCheck(val status: ModelStatus, val reason: String? = null, val details: String? = null)
