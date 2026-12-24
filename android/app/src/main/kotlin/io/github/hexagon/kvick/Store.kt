package io.github.hexagon.kvick

import android.content.Context
import android.content.Intent
import io.github.hexagon.kvick.core.Hint
import io.github.hexagon.kvick.core.GithubIndex
import io.github.hexagon.kvick.core.GithubRepoResolver
import io.github.hexagon.kvick.core.InstalledApp
import io.github.hexagon.kvick.core.Shortcut
import io.github.hexagon.kvick.core.Kvick
import io.github.hexagon.kvick.core.Registry
import io.github.hexagon.kvick.core.Repo
import io.github.hexagon.kvick.core.RepoIndex
import io.github.hexagon.kvick.core.RuleSet
import io.github.hexagon.kvick.core.RulesException
import io.github.hexagon.kvick.core.RulesFile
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
    /** Before pack settings (0.1.0-beta.2 and earlier); moved into [values] as github_owner. */
    val githubOwner: String = "",
    /** Before pack settings; moved into [values] as github_index. */
    val indexOwners: List<String> = emptyList(),
    /** The values of the packs' settings (`[[setting]]`), by key; used as defaults by the rules. */
    val values: Map<String, String> = emptyMap(),
    /** Packs the user turned off. Their triggers stay reserved; the user's own rules may still use them. */
    val disabledPacks: Set<String> = emptySet(),
    val onboarded: Boolean = false,
    /** Use the on-device model when results are too close to call, and to suggest rules. */
    val useModel: Boolean = true,
    /** Files that could not be read and were set aside as `<name>.bad`; the settings say so until the user has seen it. */
    val damaged: Set<String> = emptySet(),
)

/**
 * Everything Kvick keeps on the device, in the app's private files: settings, the user's rules.toml, the usage
 * history and the repository index. Nothing here leaves the device.
 *
 * The engine is built once per process and kept, so opening Kvick again is instant.
 */
class Store private constructor(private val context: Context) {
    private val dir = context.filesDir
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Files [read] could not read, until [settings] has them. Declared before everything that is read. */
    private val unreadable = mutableSetOf<String>()

    /** Why the last save failed, until one succeeds. */
    @Volatile var saveError: String? = null
        private set

    private val settingsFile = File(dir, "settings.json")
    private val rulesFile = File(dir, "rules.toml")
    private val usageFile = File(dir, "usage.json")
    private val indexFile = File(dir, "repo-index.json")

    /**
     * A random secret of this installation, never backed up. Kvick puts it in intents to its own exported activities
     * that do more than open them, so they can tell those from another app's.
     */
    val token: String by lazy {
        val file = File(context.noBackupFilesDir, "token")
        runCatching { file.readText() }.getOrNull()?.takeIf { it.length == TOKEN_LENGTH }
            ?: ByteArray(TOKEN_LENGTH / 2).also { java.security.SecureRandom().nextBytes(it) }
                .joinToString("") { "%02x".format(it) }
                .also { runCatching { file.writeText(it) } }
    }

    var settings: Settings = migrate(read(settingsFile) { json.decodeFromString<Settings>(it) } ?: Settings())
        private set

    /** Settings from before pack settings: GitHub's two fields become the github pack's values. */
    private fun migrate(s: Settings): Settings {
        if (s.githubOwner.isBlank() && s.indexOwners.isEmpty()) return s
        val moved = buildMap {
            if (s.githubOwner.isNotBlank()) put("github_owner", s.githubOwner.trim())
            if (s.indexOwners.isNotEmpty()) put("github_index", s.indexOwners.joinToString(", "))
        }
        return s.copy(githubOwner = "", indexOwners = emptyList(), values = moved + s.values)
    }

    /** The owners whose repositories are indexed (the github pack's setting). */
    val indexOwners: List<String>
        get() = settings.values["github_index"].orEmpty().split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
            // Unset: the user's own repositories, so `gh h s` finds hexagon/spotweb without a second setting.
            .ifEmpty { listOfNotNull(settings.values["github_owner"]?.trim()?.takeIf { it.isNotEmpty() }) }

    /** Saves the values of a pack's settings; blank removes a value, so the pack's default applies. */
    fun saveValues(changed: Map<String, String>) {
        val next = settings.values.toMutableMap()
        changed.forEach { (k, v) -> if (v.isBlank()) next.remove(k) else next[k] = v.trim() }
        saveSettings(settings.copy(values = next))
    }
    @Volatile var index: RepoIndex = readIndex()
        private set
    private var usage: Usage = read(usageFile, Usage::decode) ?: Usage()

    /** The problem with the user's rules.toml, if it does not parse; the defaults are used meanwhile. */
    var rulesError: String? = null
        private set

    /** The default packs, in file order: their rules, triggers and settings. */
    val packs: List<RulesFile> by lazy {
        val names = context.assets.list("packs").orEmpty().filter { it.endsWith(".toml") }.sorted()
        names.map { RuleSet.parse(context.assets.open("packs/$it").bufferedReader().readText()) }
    }

    val registry: Registry by lazy {
        Registry.parse(context.assets.open("triggers.toml").bufferedReader().readText())
    }

    @Volatile private var engine: Kvick? = null

    init {
        if (unreadable.isNotEmpty()) saveSettings(settings.copy(damaged = settings.damaged + unreadable))
    }

    /** The user has seen that files were set aside; they stay. */
    fun dismissDamaged() = saveSettings(settings.copy(damaged = emptySet()))

    /** The apps with a launcher icon, read in the background by [loadApps]; empty until then. */
    @Volatile var apps: List<InstalledApp> = emptyList()
        private set

    /** Lists the launchable apps (the manifest's <queries> allows exactly these). Call off the main thread. */
    fun loadApps() {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val found = pm.queryIntentActivities(main, 0)
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .filter { it.id != context.packageName }
            .distinctBy { it.id }
            .sortedBy { it.label.lowercase() }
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

    /** A command to show in the empty input box: from the history, the shortcuts or the packs' examples. */
    fun hint(): String? = runCatching {
        val user = readRules().takeIf { it.isNotBlank() }?.let { RuleSet.parse(it) }
        Hint.pick(packs.filter { it.pack?.name !in settings.disabledPacks }, user, usage)
    }.getOrNull()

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

    /** Adds a rule the user accepted (after RuleCheck) to the end of their rules.toml. */
    fun appendRule(toml: String): String? {
        val current = readRules().trimEnd()
        return saveRules("$current\n\n# Added by Kvick from the command line, ${java.time.LocalDate.now()}\n${toml.trim()}\n")
    }

    /** Adds a shortcut (`add juicessh as j`) to the [alias] table of the user's rules.toml. */
    fun addAlias(name: String, value: String): String? =
        saveRules(Shortcut.addAlias(readRules(), name, value, "Added from the command line, ${java.time.LocalDate.now()}"))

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

    /** Records a run, so the engine learns from it. Writes a small file: call it off the main thread. */
    fun record(engine: Kvick, input: String, candidate: io.github.hexagon.kvick.core.Candidate, now: Long) {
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
        // The home screen bar may show a command from the history.
        SearchWidget.refresh(context)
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
        val tmp = File(f.parentFile, f.name + ".tmp")
        return try {
            FileOutputStream(tmp).use {
                it.write(text.toByteArray())
                it.fd.sync()
            }
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            saveError = null
            null
        } catch (e: IOException) {
            tmp.delete()
            "${f.name} could not be saved: ${e.message}".also { saveError = it }
        }
    }

    companion object {
        private const val TOKEN_LENGTH = 64

        // Holds the application context only, which lives as long as the process.
        @android.annotation.SuppressLint("StaticFieldLeak")
        @Volatile private var instance: Store? = null

        fun get(context: Context): Store =
            instance ?: synchronized(this) { instance ?: Store(context.applicationContext).also { instance = it } }

        val TEMPLATE = """
            |# Your own rules. They win over the default packs: a trigger defined here replaces the default rules
            |# for that trigger on this device. Syntax: https://kvick.56k.guru/rules/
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
