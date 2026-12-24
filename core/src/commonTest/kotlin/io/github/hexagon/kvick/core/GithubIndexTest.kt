package io.github.hexagon.kvick.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GithubIndexTest {
    private val hour = 3600_000L
    private val now = 1_000 * hour
    private val asked = mutableListOf<String>()

    private fun repos(owner: String, vararg names: String) =
        HttpAnswer(200, names.joinToString(",", "[", "]") { """{"name":"$it","owner":{"login":"$owner"},"extra":1}""" })

    /** An index whose requests are answered by [answer], given the owner. */
    private fun index(answer: (String) -> HttpAnswer) = GithubIndex { url ->
        val owner = url.substringAfter("/users/").substringBefore("/")
        asked += owner
        answer(owner)
    }

    private fun RepoIndex.names() = repos.map { "${it.owner}/${it.name}" }

    @Test
    fun aFailingOwnerLeavesTheOthersAndKeepsItsOwn() = runTest {
        val old = RepoIndex(1, listOf(IndexedRepo("Gone", "kept"), IndexedRepo("Hexagon", "old")))
        val i = index { if (it == "gone") HttpAnswer(404, "") else repos("Hexagon", "croner") }
            .refresh(old, listOf("gone", "hexagon"), now)
        assertEquals(listOf("Gone/kept", "Hexagon/croner"), i.names())
        assertEquals(now, i.updated)
        assertTrue(i.owners.getValue("gone").notFound)
        assertNull(i.owners.getValue("hexagon").failure)
    }

    @Test
    fun aFailureWaitsAnHourAndASuccessADay() = runTest {
        val gh = index { if (it == "a") throw IllegalStateException("offline") else repos(it, "r") }
        val first = gh.refresh(RepoIndex(), listOf("a", "b"), now)
        assertEquals(OwnerFetch.NO_ANSWER, first.owners.getValue("a").failure)
        asked.clear()
        assertSame(first, gh.refresh(first, listOf("a", "b"), now + hour - 1))
        assertEquals(emptyList(), asked)
        val second = gh.refresh(first, listOf("a", "b"), now + hour)
        assertEquals(listOf("a"), asked)
        assertEquals(now, second.updated, "nothing was fetched the second time")
        asked.clear()
        gh.refresh(second, listOf("a", "b"), now + 24 * hour)
        assertEquals(listOf("a", "b"), asked)
    }

    @Test
    fun aRateLimitStopsTheRestUntilItsReset() = runTest {
        val old = RepoIndex(1, listOf(IndexedRepo("a", "x"), IndexedRepo("b", "y")))
        val i = index { HttpAnswer(403, "", now + 3 * hour) }.refresh(old, listOf("a", "b"), now)
        assertEquals(listOf("a"), asked)
        assertEquals(listOf("a/x", "b/y"), i.names())
        assertEquals(1, i.updated)
        i.owners.values.forEach {
            assertTrue(it.rateLimited)
            assertEquals(now + 3 * hour, it.next)
        }
    }

    @Test
    fun savingTheSettingsAsksAtOnceAndDropsRemovedOwners() = runTest {
        val gh = index { repos(it, "r") }
        val first = gh.refresh(RepoIndex(), listOf("a", "b"), now)
        asked.clear()
        val second = gh.refresh(first, listOf("B", "c"), now + 1, force = true)
        assertEquals(listOf("B", "c"), asked)
        assertEquals(setOf("b", "c"), second.owners.keys)
        assertEquals(listOf("B/r", "c/r"), second.names())
    }

    @Test
    fun aNewOwnerAndAClockSetBackAreDue() = runTest {
        val gh = index { repos(it, "r") }
        val first = gh.refresh(RepoIndex(), listOf("a"), now)
        asked.clear()
        gh.refresh(first, listOf("a", "b"), now + 1)
        assertEquals(listOf("b"), asked)
        asked.clear()
        gh.refresh(first, listOf("a"), now - 1)
        assertEquals(listOf("a"), asked)
    }

    @Test
    fun allPagesOrNothing() = runTest {
        val page = Array(100) { "r$it" }
        var calls = 0
        val ok = GithubIndex { url -> calls++; if (url.endsWith("&page=1")) repos("a", *page) else repos("a", "last") }
            .refresh(RepoIndex(), listOf("a"), now)
        assertEquals(101, ok.repos.size)
        assertEquals(2, calls)
        val broken = GithubIndex { url -> if (url.endsWith("&page=1")) repos("a", "one", *page.drop(1).toTypedArray()) else HttpAnswer(502, "") }
            .refresh(ok, listOf("a"), now, force = true)
        assertEquals(ok.repos, broken.repos)
        assertEquals(502, broken.owners.getValue("a").failure)
    }

    @Test
    fun badNamesAreNotSentAndArchivedReposAreLeftOut() = runTest {
        val i = index { HttpAnswer(200, """[{"name":"r","owner":{"login":"a"},"archived":true}]""") }
            .refresh(RepoIndex(), listOf("a/b", "a", " "), now)
        assertEquals(listOf("a"), asked)
        assertEquals(emptyList(), i.repos)
        assertTrue(i.owners.getValue("a/b").notFound)
    }

    @Test
    fun anIndexFromAnEarlierVersionIsReadAndRefreshed() = runTest {
        val old = Json.decodeFromString<RepoIndex>("""{"updated":${now - 1},"repos":[{"owner":"a","name":"x"}]}""")
        val i = index { HttpAnswer(500, "") }.refresh(old, listOf("a"), now)
        assertEquals(listOf("a"), asked)
        assertEquals(listOf("a/x"), i.names())
    }

    @Test
    fun retryHeaders() {
        assertEquals(now + 60_000, GithubIndex.retryAt("60", "0", "9", now))
        assertEquals(9_000, GithubIndex.retryAt(null, "0", "9", now))
        assertNull(GithubIndex.retryAt(null, "12", "9", now))
        assertNull(GithubIndex.retryAt(null, null, null, now))
    }
}
