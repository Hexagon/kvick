package io.github.hexagon.kvick.desktop

import io.github.hexagon.kvick.core.Candidate
import io.github.hexagon.kvick.core.GithubIndex
import io.github.hexagon.kvick.core.GithubRepoResolver
import io.github.hexagon.kvick.core.Hint
import io.github.hexagon.kvick.core.InstalledApp
import io.github.hexagon.kvick.core.Kvick
import io.github.hexagon.kvick.core.Registry
import io.github.hexagon.kvick.core.Repo
import io.github.hexagon.kvick.core.RepoIndex
import io.github.hexagon.kvick.core.RuleSet
import io.github.hexagon.kvick.core.RulesException
import io.github.hexagon.kvick.core.RulesFile
import io.github.hexagon.kvick.core.Shortcut
import io.github.hexagon.kvick.core.Usage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class Settings(
    /** The global shortcut that opens the input box, as [Hotkey.format] writes it. */
    val hotkey: String = Hotkey.DEFAULT.format(),
    /** The values of the packs' settings (`[[setting]]`), by key; used as defaults by the rules. */
    val values: Map<String, String> = emptyMap(),
    /** Packs the user turned off. Their triggers stay reserved; the user's own rules may still use them. */
    val disabledPacks: Set<String> = emptySet(),
    /** False until the settings have been shown once, on the first start. */
    val onboarded: Boolean = false,
)

/**
 * Everything Kvick keeps on the computer, in one folder: %APPDATA%\Kvick on Windows, ~/.config/kvick elsewhere.
 * The same files as on Android: settings.json, rules.toml (the same format, so it can be copied between devices),
 * usage.json and repo-index.json. Nothing here leaves the computer.
 */
class Store(val dir: File = defaultDir()) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    private val settingsFile = File(dir, "settings.json")
    val rulesFile = File(dir, "rules.toml")
    private val usageFile = File(dir, "usage.json")
    private val indexFile = File(dir, "repo-index.json")

    init {
        dir.mkdirs()
    }

    @Volatile var settings: Settings = read(settingsFile) ?: Settings()
        private set

    val indexOwners: List<String>
        get() = settings.values["github_index"].orEmpty().split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
            // Unset: the user's own repositories, so `gh h s` finds hexagon/spotweb without a second setting.
            .ifEmpty { listOfNotNull(settings.values["github_owner"]?.trim()?.takeIf { it.isNotEmpty() }) }

    @Volatile var index: RepoIndex = read(indexFile) ?: RepoIndex()
        private set
    @Volatile private var usage: Usage = read(usageFile) ?: Usage()

    /** The problem with the user's rules.toml, if it does not parse; the defaults are used meanwhile. */
    @Volatile var rulesError: String? = null
        private set

    /** The default packs, bundled from rules/ (synced from Hexagon/kvick-rules), in file order. */
    val packs: List<RulesFile> by lazy {
        resource("packs/index.txt").lines().filter { it.endsWith(".toml") }.map { RuleSet.parse(resource("packs/$it")) }
    }

    val registry: Registry by lazy { Registry.parse(resource("triggers.toml")) }

    @Volatile private var engine: Kvick? = null

    /** The installed apps, read in the background by [loadApps]; empty until then. */
    @Volatile var apps: List<InstalledApp> = emptyList()
        private set
    @Volatile private var appsLoaded = 0L

    /** Lists the installed apps again if the list is older than [maxAgeMs]. Slow (a second or so): call it off the UI thread. */
    fun loadApps(maxAgeMs: Long = 10 * 60_000) {
        if (System.currentTimeMillis() - appsLoaded < maxAgeMs) return
        val found = Apps.list()
        appsLoaded = System.currentTimeMillis()
        if (found != apps) {
            apps = found
            engine = null
        }
    }

    fun engine(): Kvick = engine ?: build().also { engine = it }

    private fun build(): Kvick {
        val user = try {
            rulesError = null
            readRules().takeIf { it.isNotBlank() }?.let { RuleSet.parse(it) }
        } catch (e: RulesException) {
            rulesError = e.message
            null
        }
        return engine(user, usage)
    }

    /** The engine with [rulesText] as the user's rules, without history: to try a rule in the editor. */
    fun engineFor(rulesText: String): Kvick =
        engine(rulesText.takeIf { it.isNotBlank() }?.let { RuleSet.parse(it) }, Usage())

    private fun engine(user: RulesFile?, usage: Usage): Kvick {
        val fromSettings = RulesFile(defaults = settings.values.filterValues { it.isNotBlank() })
        val repos = index.repos.map { Repo(it.owner, it.name, it.description) }
        return Kvick(
            RuleSet(packs.filter { it.pack?.name !in settings.disabledPacks }, listOfNotNull(fromSettings, user)),
            mapOf("github_repo" to GithubRepoResolver { repos }),
            usage,
            { apps },
            registry,
        )
    }

    /** The placeholder in the input box: a command from the history, the shortcuts or the packs' examples. */
    fun hint(): String? = runCatching {
        val user = readRules().takeIf { it.isNotBlank() }?.let { RuleSet.parse(it) }
        Hint.pick(packs.filter { it.pack?.name !in settings.disabledPacks }, user, usage)
    }.getOrNull()

    /** Whether the user has written nothing of their own yet: an import may then be the file as it is. */
    val rulesUntouched: Boolean get() = readRules().trim().let { it.isEmpty() || it == TEMPLATE.trim() }

    fun readRules(): String = if (rulesFile.exists()) rulesFile.readText() else TEMPLATE

    /** Saves the user's rules if they parse; returns the error otherwise. */
    fun saveRules(text: String): String? {
        try {
            if (text.isNotBlank()) RuleSet.parse(text)
        } catch (e: RulesException) {
            return e.message
        }
        rulesFile.writeText(text)
        engine = null
        return null
    }

    /** Adds a shortcut (`add notepad as n`) to the [alias] table of the user's rules.toml. */
    fun addAlias(name: String, value: String): String? =
        saveRules(Shortcut.addAlias(readRules(), name, value, "Added from the command line, ${java.time.LocalDate.now()}"))

    fun saveValues(changed: Map<String, String>) {
        val next = settings.values.toMutableMap()
        changed.forEach { (k, v) -> if (v.isBlank()) next.remove(k) else next[k] = v.trim() }
        saveSettings(settings.copy(values = next))
    }

    fun setPackEnabled(name: String, on: Boolean) =
        saveSettings(settings.copy(disabledPacks = if (on) settings.disabledPacks - name else settings.disabledPacks + name))

    fun saveSettings(s: Settings) {
        settings = s
        write(settingsFile, s)
        engine = null
    }

    private val github = GithubIndex { githubGet(it) }
    private val indexLock = Mutex()

    /**
     * Fetches the repositories of the owners that are due (a day after a success, an hour after most failures), or of
     * all of them with [force]. One refresh at a time. Call it off the main thread.
     */
    suspend fun refreshIndex(force: Boolean = false): RepoIndex = indexLock.withLock {
        val next = github.refresh(index, indexOwners, System.currentTimeMillis(), force)
        if (next != index) {
            index = next
            write(indexFile, next)
            engine = null
        }
        next
    }

    /** Records a run, so the engine learns from it. */
    fun record(engine: Kvick, input: String, candidate: Candidate, now: Long) {
        val next = engine.record(input, candidate, now)
        this.engine = next
        usage = next.usage
        write(usageFile, usage)
    }

    fun clearHistory() {
        usage = Usage()
        write(usageFile, usage)
        engine = null
    }

    private inline fun <reified T> read(f: File): T? = try {
        if (f.exists()) json.decodeFromString<T>(f.readText()) else null
    } catch (_: Exception) {
        null
    }

    private inline fun <reified T> write(f: File, value: T) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(json.encodeToString(value))
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    companion object {
        val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

        fun defaultDir(): File {
            System.getenv("KVICK_HOME")?.takeIf { it.isNotBlank() }?.let { return File(it) }
            if (isWindows) return File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Kvick")
            val config = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "${System.getProperty("user.home")}/.config"
            return File(config, "kvick")
        }

        fun resource(path: String): String =
            Store::class.java.classLoader.getResourceAsStream(path)?.bufferedReader()?.use { it.readText() }
                ?: error("Missing resource $path")

        val version: String by lazy { runCatching { resource("kvick-version.txt").trim() }.getOrDefault("dev") }

        val TEMPLATE = """
            |# Your own rules. They win over the default packs: a trigger defined here replaces the default rules
            |# for that trigger on this computer. The same file works on Android. Syntax: https://kvick.56k.guru/rules/
            |
            |[alias]
            |# cr = "https://github.com/hexagon/croner"
            |
            |# [[rule]]
            |# trigger = "so"
            |# args = "q..."
            |# open = "https://stackoverflow.com/search?q={q|join:+}"
            |""".trimMargin()
    }
}
