package io.github.hexagon.kvick.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches the public repositories of the chosen owners from the GitHub API (no token: 60 requests an hour, enough
 * for a daily refresh). The only network use of Kvick, and only when the user has listed owners.
 */
object GithubIndex {
    const val MAX_AGE_MS = 24L * 3600 * 1000

    @Serializable
    private data class ApiRepo(val name: String, val owner: ApiOwner, val description: String? = null, val archived: Boolean = false)

    @Serializable
    private data class ApiOwner(val login: String)

    private val json = Json { ignoreUnknownKeys = true }

    fun fetch(owners: List<String>): RepoIndex {
        val repos = owners.map { it.trim() }.filter { it.isNotEmpty() }.distinct().flatMap(::fetchOwner)
        return RepoIndex(System.currentTimeMillis(), repos)
    }

    private fun fetchOwner(owner: String): List<IndexedRepo> {
        val out = mutableListOf<IndexedRepo>()
        var page = 1
        while (page <= 10) {
            // /users/ works for organizations as well.
            val url = URL("https://api.github.com/users/$owner/repos?per_page=100&type=owner&sort=pushed&page=$page")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Kvick")
                connectTimeout = 10_000
                readTimeout = 15_000
            }
            try {
                if (conn.responseCode != 200) throw IllegalStateException("GitHub answered ${conn.responseCode} for $owner")
                val batch = json.decodeFromString<List<ApiRepo>>(conn.inputStream.bufferedReader().readText())
                out += batch.filterNot { it.archived }.map { IndexedRepo(it.owner.login, it.name, it.description) }
                if (batch.size < 100) break
            } finally {
                conn.disconnect()
            }
            page++
        }
        return out
    }
}
