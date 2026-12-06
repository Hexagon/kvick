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

    private val client by lazy { Generation.getClient() }

    suspend fun status(context: Context): ModelStatus = try {
        when (client.checkStatus()) {
            FeatureStatus.AVAILABLE -> ModelStatus.READY
            FeatureStatus.DOWNLOADABLE -> ModelStatus.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> ModelStatus.DOWNLOADING
            else -> ModelStatus.UNAVAILABLE
        }
    } catch (_: Exception) {
        ModelStatus.UNAVAILABLE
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
