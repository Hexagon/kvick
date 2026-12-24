package io.github.hexagon.kvick.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException

/** The repository index, as the apps save it: the repositories, and how the last fetch of each owner went. */
@Serializable
data class RepoIndex(
    /** When an owner was last fetched without an error; 0 if never. */
    val updated: Long = 0,
    val repos: List<IndexedRepo> = emptyList(),
    /** By owner, in lower case. Empty in an index saved by 0.1.4 or earlier, so every owner is due. */
    val owners: Map<String, OwnerFetch> = emptyMap(),
)

@Serializable
data class IndexedRepo(val owner: String, val name: String, val description: String? = null)

/** The last attempt to fetch an owner's repositories. */
@Serializable
data class OwnerFetch(
    val tried: Long,
    /** Not asked for again before this, unless the user saves the settings. */
    val next: Long,
    /** Null when it worked, otherwise the HTTP status, or [NO_ANSWER]. */
    val failure: Int? = null,
) {
    val notFound: Boolean get() = failure == 404
    val rateLimited: Boolean get() = failure == 403 || failure == 429

    companion object {
        /** No connection, a timeout or an answer that is not a list of repositories. */
        const val NO_ANSWER = 0
    }
}

/** An answer from GitHub. [retryAt] is when it accepts requests again (epoch ms), if it said so. */
class HttpAnswer(val status: Int, val body: String, val retryAt: Long? = null)

/**
 * Fetches the public repositories of the chosen owners from the GitHub API (no token: 60 requests an hour, shared by
 * everyone behind the same address). The only network use of Kvick, and only when the user has listed owners.
 *
 * One owner's failure does not touch the others: it keeps the repositories it had, and is tried again later.
 *
 * No `If-None-Match`: without a token GitHub counts a 304 as any other request, so it would not save any.
 *
 * [get] makes the request, and may throw when there is no answer.
 */
class GithubIndex(private val get: suspend (url: String) -> HttpAnswer) {
    @Serializable
    private data class ApiRepo(val name: String, val owner: ApiOwner, val description: String? = null, val archived: Boolean = false)

    @Serializable
    private data class ApiOwner(val login: String)

    private class Failed(val status: Int, val retryAt: Long? = null) : Exception()

    /** Fetches the owners that are due, or all of them with [force]; [old] itself if there are none. */
    suspend fun refresh(old: RepoIndex, owners: List<String>, now: Long, force: Boolean = false): RepoIndex {
        val names = clean(owners)
        val due = names.filter { force || isDue(old, it, now) }
        if (due.isEmpty()) return old

        val repos = old.repos.groupBy { it.owner.lowercase() }.toMutableMap()
        val state = old.owners.toMutableMap()
        var updated = old.updated
        var limit: Failed? = null
        for (name in due) {
            val key = name.lowercase()
            try {
                // Once GitHub has said stop, the rest of the owners wait as well.
                limit?.let { throw it }
                repos[key] = fetchOwner(name)
                state[key] = OwnerFetch(now, now + MAX_AGE_MS)
                updated = now
            } catch (e: Failed) {
                val failure = OwnerFetch(now, now + RETRY_MS, e.status)
                state[key] = when {
                    // Misspelled or deleted: asking every hour does not help.
                    failure.notFound -> failure.copy(next = now + MAX_AGE_MS)
                    failure.rateLimited -> {
                        limit = e
                        failure.copy(next = (e.retryAt ?: 0L).coerceIn(now + RETRY_MS, now + MAX_AGE_MS))
                    }
                    else -> failure
                }
            }
        }
        // Owners no longer in the settings are left out here.
        val keys = names.map { it.lowercase() }
        return RepoIndex(updated, keys.flatMap { repos[it].orEmpty() }, state.filterKeys { it in keys })
    }

    private suspend fun fetchOwner(owner: String): List<IndexedRepo> {
        if (!OWNER.matches(owner)) throw Failed(404)
        val out = mutableListOf<IndexedRepo>()
        for (page in 1..MAX_PAGES) {
            val batch = try {
                // /users/ works for organizations as well.
                val answer = get("https://api.github.com/users/$owner/repos?per_page=$PER_PAGE&type=owner&sort=pushed&page=$page")
                if (answer.status != 200) throw Failed(answer.status, answer.retryAt)
                json.decodeFromString<List<ApiRepo>>(answer.body)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Failed) {
                throw e
            } catch (_: Exception) {
                throw Failed(OwnerFetch.NO_ANSWER)
            }
            out += batch.filterNot { it.archived }.map { IndexedRepo(it.owner.login, it.name, it.description) }
            if (batch.size < PER_PAGE) break
        }
        return out
    }

    companion object {
        const val MAX_AGE_MS = 24L * 3600 * 1000
        const val RETRY_MS = 3600L * 1000
        private const val PER_PAGE = 100
        private const val MAX_PAGES = 10
        private val OWNER = Regex("[A-Za-z0-9_-]+")
        private val json = Json { ignoreUnknownKeys = true }

        private fun clean(owners: List<String>) =
            owners.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

        private fun isDue(index: RepoIndex, owner: String, now: Long): Boolean {
            val last = index.owners[owner.lowercase()] ?: return true
            // Before the last attempt: the clock has been set back.
            return now >= last.next || now < last.tried
        }

        /** When GitHub accepts requests again, from the headers of a refusal; null if they do not say. */
        fun retryAt(retryAfter: String?, remaining: String?, reset: String?, now: Long): Long? =
            retryAfter?.trim()?.toLongOrNull()?.let { now + it * 1000 }
                ?: reset?.trim()?.toLongOrNull()?.takeIf { remaining?.trim() == "0" }?.let { it * 1000 }
    }
}
