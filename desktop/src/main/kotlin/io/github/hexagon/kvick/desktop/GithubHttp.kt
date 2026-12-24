package io.github.hexagon.kvick.desktop

import io.github.hexagon.kvick.core.GithubIndex
import io.github.hexagon.kvick.core.HttpAnswer
import java.net.HttpURLConnection
import java.net.URL

/** The request behind [GithubIndex]. Blocks: call it off the main thread. */
internal fun githubGet(url: String): HttpAnswer {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "Kvick")
        connectTimeout = 10_000
        readTimeout = 15_000
    }
    try {
        val status = conn.responseCode
        if (status == 200) return HttpAnswer(status, conn.inputStream.bufferedReader().readText())
        val retryAt = GithubIndex.retryAt(
            conn.getHeaderField("Retry-After"),
            conn.getHeaderField("X-RateLimit-Remaining"),
            conn.getHeaderField("X-RateLimit-Reset"),
            System.currentTimeMillis(),
        )
        return HttpAnswer(status, "", retryAt)
    } finally {
        conn.disconnect()
    }
}
