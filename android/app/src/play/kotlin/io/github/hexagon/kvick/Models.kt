package io.github.hexagon.kvick

import android.content.Context
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import io.github.hexagon.kvick.core.LocalModel

/**
 * Gemini Nano through ML Kit's Prompt API, on phones that have it (AICore). Runs on the device; the prompt and the
 * answer do not leave it. Kvick never downloads the model itself: if the phone offers it, the user starts the
 * download from Kvick's settings.
 */
object Models {
    const val NAME = "Gemini Nano (on-device, ML Kit)"
    const val HAS_MODEL = true

    private val client by lazy { Generation.getClient() }

    suspend fun status(context: Context): ModelStatus = check(context).status

    /** The status, and why it is unavailable: ML Kit's status code, or the error AICore gave. */
    suspend fun check(@Suppress("UNUSED_PARAMETER") context: Context): ModelCheck = try {
        when (val s = client.checkStatus()) {
            FeatureStatus.AVAILABLE -> ModelCheck(ModelStatus.READY)
            FeatureStatus.DOWNLOADABLE -> ModelCheck(ModelStatus.DOWNLOADABLE)
            FeatureStatus.DOWNLOADING -> ModelCheck(ModelStatus.DOWNLOADING)
            else -> ModelCheck(ModelStatus.UNAVAILABLE, "ML Kit status $s (unavailable on this device or AICore version)")
        }
    } catch (e: Exception) {
        val cause = generateSequence<Throwable>(e) { it.cause }.last()
        ModelCheck(ModelStatus.UNAVAILABLE, "${cause::class.simpleName}: ${cause.message ?: e.message}")
    }

    suspend fun download(context: Context) {
        try { client.download().collect { } } catch (_: Exception) { }
    }

    fun model(context: Context): LocalModel = LocalModel { prompt ->
        try {
            val request = generateContentRequest(TextPart(prompt)) { temperature = 0f }
            client.generateContent(request).candidates.firstOrNull()?.text
        } catch (_: Exception) {
            null
        }
    }
}
