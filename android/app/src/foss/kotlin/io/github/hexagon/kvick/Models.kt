package io.github.hexagon.kvick

import android.content.Context
import io.github.hexagon.kvick.core.LocalModel

/** The F-Droid build has no on-device model yet; Kvick works without one. */
object Models {
    const val NAME = "none in this build"
    const val HAS_MODEL = false

    @Suppress("UNUSED_PARAMETER") suspend fun status(context: Context) = ModelStatus.UNAVAILABLE

    @Suppress("UNUSED_PARAMETER") suspend fun check(context: Context) = ModelCheck(ModelStatus.UNAVAILABLE, "The F-Droid build has no model yet.")

    val download = kotlinx.coroutines.flow.MutableStateFlow<ModelDownload?>(null)

    fun startDownload() {}

    @Suppress("UNUSED_PARAMETER") fun model(context: Context): LocalModel = LocalModel { null }
}
