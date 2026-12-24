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
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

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
    /** Files that could not be read and were set aside as `<name>.bad`; the settings say so until the user has seen it. */
    val damaged: Set<String> = emptySet(),
)

/**
 * Everything Kvick keeps on the computer, in one folder: %APPDATA%\Kvick on Windows, ~/.config/kvick elsewhere.
 * The same files as on Android: settings.json, rules.toml (the same format, so it can be copied between devices),
 * usage.json and repo-index.json. Nothing here leaves the computer.
 */
class Store(val dir: File = defaultDir()) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    /** Files [read] could not read, until [settings] has them. Declared before everything that is read. */
    private val unreadable = mutableSetOf<String>()

    /** Why the last save failed, until one succeeds. */
    @Volatile var saveError: String? = null
        private set

    private val settingsFile = File(dir, "settings.json")
    val rulesFile = File(dir, "rules.toml")
    private val usageFile = File(dir, "usage.json")
    private val indexFile = File(dir, "repo-index.json")

    init {
        dir.mkdirs()
    }

    @Volatile var settings: Settings = read(settingsFile) { json.decodeFromString<Settings>(it) } ?: Settings()
        private set

    val indexOwners: List<String>
        get() = settings.values["github_index"].orEmpty().split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
            // Unset: the user's own repositories, so `gh h s` finds hexagon/spotweb without a second setting.
            .ifEmpty { listOfNotNull(settings.values["github_owner"]?.trim()?.takeIf { it.isNotEmpty() }) }

    @Volatile var index: RepoIndex = readIndex()
        private set
    @Volatile private var usage: Usage = read(usageFile, Usage::decode) ?: Usage()

    /** The problem with the user's rules.toml, if it does not parse; the defaults are used meanwhile. */
    @Volatile var rulesError: String? = null
        private set

    /** The default packs, bundled from rules/ (synced from Hexagon/kvick-rules), in file order. */
    val packs: List<RulesFile> by lazy {
        resource("packs/index.txt").lines().filter { it.endsWith(".toml") }.map { RuleSet.parse(resource("packs/$it")) }
    }

    val registry: Registry by lazy { Registry.parse(resource("triggers.toml")) }

    @Volatile private var engine: Kvick? = null

    init {
        if (unreadable.isNotEmpty()) saveSettings(settings.copy(damaged = settings.damaged + unreadable))
    }

    /** The user has seen that files were set aside; they stay. */
    fun dismissDamaged() = saveSettings(settings.copy(damaged = emptySet()))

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
        writeText(rulesFile, text)?.let { return it }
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
        bad(usageFile).delete()
        engine = null
    }

    /**
     * Reads a saved file. One that cannot be read is kept as `<name>.bad`, since the next save would write over it,
     * and noted in [Settings.damaged]; null then, and if there is no file.
     */
    private fun <T> read(f: File, decode: (String) -> T): T? = try {
        if (f.exists()) decode(f.readText()) else null
    } catch (_: Exception) {
        try {
            Files.move(f.toPath(), bad(f).toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {
            // It stays where it is, and the defaults are used.
        }
        unreadable += f.name
        null
    }

    /** The repository index is fetched again if it cannot be read, so it is not kept. */
    private fun readIndex(): RepoIndex =
        runCatching { json.decodeFromString<RepoIndex>(indexFile.readText()) }.getOrDefault(RepoIndex())

    private fun bad(f: File) = File(f.parentFile, f.name + ".bad")

    private inline fun <reified T> write(f: File, value: T) {
        writeText(f, json.encodeToString(value))
    }

    /**
     * Replaces the file in one step, once the new one is safely on disk: a crash or a full disk leaves the old file
     * whole. Returns the error if it could not be saved, which the settings also show ([saveError]).
     */
    @Synchronized
    private fun writeText(f: File, text: String): String? {
        // The file itself if this is a link to it, as rules.toml may be to a synced folder.
        // (Not canonicalFile, which does not follow links on Windows.)
        val real = runCatching { f.toPath().toRealPath().toFile() }.getOrDefault(f)
        val tmp = File(real.parentFile, real.name + ".tmp")
        return try {
            FileOutputStream(tmp).use {
                it.write(text.toByteArray())
                it.fd.sync()
            }
            Files.move(tmp.toPath(), real.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            saveError = null
            null
        } catch (e: IOException) {
            tmp.delete()
            "${f.name} could not be saved: ${e.message}".also { saveError = it }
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
