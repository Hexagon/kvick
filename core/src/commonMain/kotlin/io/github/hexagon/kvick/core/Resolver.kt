package io.github.hexagon.kvick.core

/** Turns the words of a placeholder into ranked values, such as `croner py` → `hexagon/croner-py`. */
fun interface Resolver {
    fun resolve(words: List<String>, defaults: Map<String, String>): List<Resolved>
}

data class Resolved(val value: String, val score: Double, val label: String = value)

/** A repository known to the index. */
data class Repo(val owner: String, val name: String, val description: String? = null) {
    val fullName get() = "$owner/$name"
}

/**
 * `github_repo`: matches the words against an index of repositories (from the owners the user follows), word by
 * word as prefixes of the name's parts, so `cr p` finds `croner-py`. Also offers `<github_owner>/<words joined
 * with ->`, which is right whenever the index is empty or stale. `owner/name` typed in full is taken as it is.
 */
class GithubRepoResolver(private val index: () -> List<Repo>) : Resolver {
    override fun resolve(words: List<String>, defaults: Map<String, String>): List<Resolved> {
        val joined = words.joinToString("-")
        if (words.size == 1 && words[0].count { it == '/' } == 1) {
            return listOf(Resolved(words[0], 1.0))
        }
        val owner = defaults["github_owner"]
        val out = mutableListOf<Resolved>()
        for (repo in index()) {
            // `croner py` against the name, or `hexagon croner` (and so `h c`) against owner and name.
            val byName = Fuzzy.score(words, repo.name)
            val byOwner = if (words.size > 1) Fuzzy.score(words, "${repo.owner}-${repo.name}") - 0.02 else 0.0
            val s = maxOf(byName, byOwner)
            if (s > 0) {
                val ownerBonus = if (owner != null && repo.owner.equals(owner, ignoreCase = true)) 0.05 else 0.0
                out += Resolved(repo.fullName, s + ownerBonus, repo.fullName)
            }
        }
        // `gh h spotweb`: a first word that abbreviates the owner is the owner, not part of the name.
        val ownerWord = owner != null && words.size >= 2 && owner.lowercase().startsWith(words[0].lowercase())
        if (owner != null && out.none { it.value.equals("$owner/$joined", ignoreCase = true) }) {
            // A guess: lower than a real match in the index, so `cr` prefers `croner` over `hexagon/cr`; lower still
            // when the first word is the owner's (`h s` is hexagon/s…, hardly hexagon/h-s).
            out += Resolved("$owner/$joined", if (ownerWord) 0.3 else 0.5)
        }
        if (words.size >= 2) {
            // `gh denoland deno`: the first word as the owner (`h` as the user's own).
            val first = if (ownerWord) owner!! else words[0]
            val guess = "$first/${words.drop(1).joinToString("-")}"
            if (out.none { it.value.equals(guess, ignoreCase = true) }) out += Resolved(guess, 0.45)
        }
        return out.sortedByDescending { it.score }
    }
}

object Fuzzy {
    private val SPLIT = Regex("[-_./\\s]+")

    /**
     * How well [words] match [name], from 0 (no match) to 1 (exact). Each word must be a prefix of a part of the
     * name, in order; parts may be skipped at a cost.
     */
    fun score(words: List<String>, name: String): Double {
        if (words.isEmpty()) return 0.0
        val parts = name.lowercase().split(SPLIT).filter { it.isNotEmpty() }
        val ws = words.map { it.lowercase() }
        if (ws.joinToString("-") == parts.joinToString("-")) return 1.0
        var p = 0
        var matchedChars = 0
        var skipped = 0
        for (w in ws) {
            while (p < parts.size && !parts[p].startsWith(w)) {
                p++
                skipped++
            }
            if (p == parts.size) return 0.0
            matchedChars += w.length
            p++
        }
        val unmatchedTail = parts.size - p
        val coverage = matchedChars.toDouble() / parts.sumOf { it.length }
        return (0.4 + 0.5 * coverage - 0.1 * skipped - 0.05 * unmatchedTail).coerceIn(0.05, 0.95)
    }

    /** Words of [input] as prefixes of the words of [text], in order. */
    fun prefixWords(input: String, text: String): Boolean = score(
        input.trim().split(SPLIT).filter { it.isNotEmpty() },
        text,
    ) > 0
}
