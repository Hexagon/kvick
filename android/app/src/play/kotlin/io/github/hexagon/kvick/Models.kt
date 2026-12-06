package io.github.hexagon.kvick

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import io.github.hexagon.kvick.core.LocalModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Gemini Nano through ML Kit's Prompt API, on phones that have it (AICore). Runs on the device; the prompt and the
 * answer do not leave it. Kvick never downloads the model itself: if the phone offers it, the user starts the
 * download from Kvick's settings.
 */
object Models {
    const val NAME = "Gemini Nano (on-device, ML Kit)"
    const val HAS_MODEL = true

    private var client: GenerativeModel? = null

    private fun client(): GenerativeModel = client ?: Generation.getClient().also { client = it }

    suspend fun status(context: Context): ModelStatus = check(context).status

    /** The status, and why it is unavailable: ML Kit's status code, or the error AICore gave. */
    suspend fun check(context: Context): ModelCheck {
        var step = "Generation.getClient"
        return try {
            val c = client()
            step = "checkStatus"
            status(c.checkStatus(), context)
        } catch (e: Exception) {
            client = null
            val cause = generateSequence<Throwable>(e) { it.cause }.last()
            val at = cause.stackTrace.firstOrNull()?.let { " at ${it.className.substringAfterLast('.')}.${it.methodName}" }.orEmpty()
            ModelCheck(
                ModelStatus.UNAVAILABLE,
                "${cause::class.simpleName}: ${cause.message ?: e.message ?: "no message"} (in $step$at)",
                "${device(context)}\nStep: $step\n\n${e.stackTraceToString()}",
            )
        }
    }

    private fun status(s: Int, context: Context): ModelCheck = when (s) {
        FeatureStatus.AVAILABLE -> ModelCheck(ModelStatus.READY)
        FeatureStatus.DOWNLOADABLE -> ModelCheck(ModelStatus.DOWNLOADABLE)
        FeatureStatus.DOWNLOADING -> ModelCheck(ModelStatus.DOWNLOADING)
        else -> ModelCheck(
            ModelStatus.UNAVAILABLE,
            "ML Kit status $s (unavailable on this device or AICore version)",
            "${device(context)}\nML Kit status $s",
        )
    }

    /** Kvick's and AICore's versions and the phone: what decides what ML Kit can do. */
    private fun device(context: Context): String {
        fun version(pkg: String) = try {
            context.packageManager.getPackageInfo(pkg, 0).versionName ?: "?"
        } catch (_: PackageManager.NameNotFoundException) {
            "not installed"
        }
        return "Kvick ${version(context.packageName)}, AICore ${version("com.google.android.aicore")}, " +
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
    }

    /** The download Kvick started or follows; null before one. */
    val download = MutableStateFlow<ModelDownload?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /**
     * Starts the download in AICore, or follows one that is running, with its progress in [download]. Runs for the
     * process, not the screen: AICore goes on in the background either way, and the progress is there on return.
     */
    @Synchronized
    fun startDownload() {
        if (job?.isActive == true) return
        download.value = ModelDownload()
        job = scope.launch {
            try {
                client().download().collect { s ->
                    download.value = when (s) {
                        is DownloadStatus.DownloadStarted -> ModelDownload(total = s.bytesToDownload)
                        is DownloadStatus.DownloadProgress -> (download.value ?: ModelDownload()).copy(done = s.totalBytesDownloaded)
                        is DownloadStatus.DownloadCompleted -> (download.value ?: ModelDownload()).copy(running = false)
                        is DownloadStatus.DownloadFailed -> ModelDownload(error = "${s.e.errorCode}: ${s.e.message}", running = false)
                        else -> download.value
                    }
                }
                download.value = (download.value ?: ModelDownload()).copy(running = false)
            } catch (e: Exception) {
                client = null
                val cause = generateSequence<Throwable>(e) { it.cause }.last()
                download.value = ModelDownload(error = "${cause::class.simpleName}: ${cause.message ?: "no message"}", running = false)
            }
        }
    }

    fun model(context: Context): LocalModel = LocalModel { prompt ->
        try {
            val request = generateContentRequest(TextPart(prompt)) { temperature = 0f }
            client().generateContent(request).candidates.firstOrNull()?.text
        } catch (_: Exception) {
            null
        }
    }
}
