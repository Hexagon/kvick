package io.github.hexagon.kvick

import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Setup and settings: the ways to open Kvick, GitHub, the user's rules and the history. */
class SettingsActivity : ComponentActivity() {
    /** Whether Kvick is the assistant; checked again on return from the system's settings. */
    private val assistant = mutableStateOf(false)

    override fun onResume() {
        super.onResume()
        assistant.value = isAssistant()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val store = Store.get(this)
        if (!store.settings.onboarded) store.saveSettings(store.settings.copy(onboarded = true))
        setContent {
            KvickTheme {
                Surface(Modifier.fillMaxSize()) {
                    SettingsScreen(
                        store = store,
                        assistant = assistant.value,
                        openAssistantSettings = ::openAssistantSettings,
                        addTile = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ::addTile else null,
                        draft = intent.getStringExtra(EXTRA_RULES_DRAFT),
                        initialPack = intent.getStringExtra(EXTRA_PACK),
                        tryIt = { startActivity(Intent(this, LaunchActivity::class.java).setAction(ACTION_TRY)); finish() },
                    )
                }
            }
        }
    }

    private fun isAssistant(): Boolean = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)

    /** The assistant role cannot be requested by an app; the user picks it in the system's settings. */
    private fun openAssistantSettings() {
        val tries = listOf(
            Intent(AndroidSettings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(AndroidSettings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(AndroidSettings.ACTION_SETTINGS),
        )
        tries.firstOrNull { it.resolveActivity(packageManager) != null }?.let(::startActivity)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun addTile() {
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, KvickTileService::class.java),
            getString(R.string.app_name),
            Icon.createWithResource(this, R.drawable.ic_tile),
            mainExecutor,
        ) {}
    }

    companion object {
        const val ACTION_TRY = "io.github.hexagon.kvick.TRY"

        /** The user's rules.toml with a draft added ("Make a rule" without a model): shown, saved only on Save. */
        const val EXTRA_RULES_DRAFT = "io.github.hexagon.kvick.RULES_DRAFT"

        /** Opens the settings at this pack ("Set up gh" in the input box). */
        const val EXTRA_PACK = "io.github.hexagon.kvick.PACK"
    }
}

/** The pages of the settings. The main page lists them; each opens like a page in the phone's own settings. */
private object Page {
    const val OPEN = "open"
    const val PACKS = "packs"
    const val PACK = "pack:"
    const val RULES = "rules"
    const val MODEL = "model"
    const val PRIVACY = "privacy"
    const val ABOUT = "about"
}

@Composable
private fun SettingsScreen(
    store: Store,
    assistant: Boolean,
    openAssistantSettings: () -> Unit,
    addTile: (() -> Unit)?,
    draft: String?,
    initialPack: String?,
    tryIt: () -> Unit,
) {
    val context = LocalContext.current
    val start = when {
        draft != null -> Page.RULES
        initialPack != null -> Page.PACK + initialPack
        else -> null
    }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(start) }
    var modelCheck by remember { mutableStateOf<ModelCheck?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) { modelCheck = Models.check(context) }

    Column(
        Modifier
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val current = page
        if (current == null) {
            MainPage(store, assistant, modelCheck, openAssistantSettings, tryIt) { page = it }
            return@Column
        }
        // A pack opened from the input box ("Set up gh") goes back to the input box's caller, not the list.
        val back: () -> Unit = {
            page = if (current.startsWith(Page.PACK)) Page.PACKS else null
        }
        androidx.activity.compose.BackHandler(onBack = back)
        when {
            current.startsWith(Page.PACK) -> {
                val pack = store.packs.firstOrNull { it.pack?.name == current.removePrefix(Page.PACK) }
                if (pack != null) PackScreen(store, pack, back) else page = Page.PACKS
            }
            current == Page.OPEN -> OpenPage(assistant, openAssistantSettings, addTile, tryIt, back)
            current == Page.PACKS -> {
                PageHeader(stringResource(R.string.packs_title), back)
                Text(stringResource(R.string.packs_text), style = MaterialTheme.typography.bodySmall)
                PackList(store.packs, store.settings.disabledPacks) { page = Page.PACK + it }
            }
            current == Page.RULES -> RulesPage(store, draft, back)
            current == Page.MODEL -> ModelPage(store, modelCheck, { modelCheck = it }, back)
            current == Page.PRIVACY -> PrivacyPage(store, back)
            current == Page.ABOUT -> AboutPage(back)
            else -> page = null
        }
    }
}

@Composable
private fun MainPage(
    store: Store,
    assistant: Boolean,
    modelCheck: ModelCheck?,
    openAssistantSettings: () -> Unit,
    tryIt: () -> Unit,
    open: (String) -> Unit,
) {
    val context = LocalContext.current
    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.tagline), color = MaterialTheme.colorScheme.onSurfaceVariant)

    // The one thing that matters on first run: a way to open Kvick. Shown until the assistant gesture is set.
    if (!assistant) {
        androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.setup_text), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = openAssistantSettings) { Text(stringResource(R.string.assistant_button_short)) }
                    OutlinedButton(onClick = { open(Page.OPEN) }) { Text(stringResource(R.string.setup_other)) }
                }
            }
        }
    }
    Button(onClick = tryIt) { Text(stringResource(R.string.try_button)) }

    val packs = store.packs.mapNotNull { it.pack?.name }
    val on = packs.count { it !in store.settings.disabledPacks }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Column {
        HorizontalDivider()
        SettingsRow(
            stringResource(R.string.open_title),
            stringResource(if (assistant) R.string.open_summary_on else R.string.open_summary_off),
        ) { open(Page.OPEN) }
        SettingsRow(stringResource(R.string.packs_title), stringResource(R.string.packs_summary, packs.size, on)) { open(Page.PACKS) }
        SettingsRow(stringResource(R.string.rules_title), stringResource(R.string.rules_summary)) { open(Page.RULES) }
        SettingsRow(stringResource(R.string.model_title), modelSummary(store, modelCheck)) { open(Page.MODEL) }
        SettingsRow(stringResource(R.string.privacy_title), stringResource(R.string.privacy_summary)) { open(Page.PRIVACY) }
        SettingsRow(stringResource(R.string.about_title), "Kvick $version") { open(Page.ABOUT) }
    }
}

@Composable
private fun modelSummary(store: Store, check: ModelCheck?): String = when {
    !Models.HAS_MODEL -> stringResource(R.string.model_summary_none)
    check == null -> "…"
    !store.settings.useModel -> stringResource(R.string.model_summary_off)
    else -> when (check.status) {
        ModelStatus.READY -> stringResource(R.string.model_ready)
        ModelStatus.DOWNLOADABLE -> stringResource(R.string.model_summary_downloadable)
        ModelStatus.DOWNLOADING -> stringResource(R.string.model_downloading)
        ModelStatus.UNAVAILABLE -> stringResource(R.string.model_summary_unavailable)
    }
}

/** One row of the main page: a title, what is set now, and a chevron. */
@Composable
private fun SettingsRow(title: String, summary: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

/** The top of a page: back to where it was opened from, and its title. */
@Composable
internal fun PageHeader(title: String, onBack: () -> Unit) {
    TextButton(onClick = onBack, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Text("‹ " + stringResource(R.string.back))
    }
    Text(title, style = MaterialTheme.typography.headlineSmall)
}

@Composable
private fun OpenPage(
    assistant: Boolean,
    openAssistantSettings: () -> Unit,
    addTile: (() -> Unit)?,
    tryIt: () -> Unit,
    back: () -> Unit,
) {
    val context = LocalContext.current
    PageHeader(stringResource(R.string.open_title), back)
    Text(stringResource(R.string.open_choose))
    Section(stringResource(R.string.open_gesture_title))
    Text(stringResource(if (assistant) R.string.assistant_on else R.string.assistant_off), style = MaterialTheme.typography.bodySmall)
    if (!assistant) Button(onClick = openAssistantSettings) { Text(stringResource(R.string.assistant_button)) }

    Section(stringResource(R.string.open_bar_title))
    Text(stringResource(R.string.open_bar_text), style = MaterialTheme.typography.bodySmall)
    var widgetManual by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { widgetManual = !SearchWidget.requestPin(context) }) { Text(stringResource(R.string.widget_button)) }
    if (widgetManual) Text(stringResource(R.string.widget_manual), style = MaterialTheme.typography.bodySmall)

    if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
        Section(stringResource(R.string.open_samsung_title))
        Text(stringResource(R.string.samsung_hint), style = MaterialTheme.typography.bodySmall)
    }

    Section(stringResource(R.string.open_extras_title))
    if (addTile != null) OutlinedButton(onClick = addTile) { Text(stringResource(R.string.tile_button)) }
    else Text(stringResource(R.string.tile_manual), style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.select_hint), style = MaterialTheme.typography.bodySmall)
    Button(onClick = tryIt) { Text(stringResource(R.string.try_button)) }
}

@Composable
private fun RulesPage(store: Store, draft: String?, back: () -> Unit) {
    val uri = LocalUriHandler.current
    var rules by remember { mutableStateOf(draft ?: store.readRules()) }
    val draftNote = stringResource(R.string.rules_draft)
    var rulesState by remember { mutableStateOf(if (draft != null) draftNote else null) }
    PageHeader(stringResource(R.string.rules_title), back)
    Text(stringResource(R.string.rules_text), style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { rulesState = store.saveRules(rules) ?: "✓" }) { Text(stringResource(R.string.rules_save)) }
        OutlinedButton(onClick = { uri.openUri("https://kvick.56k.guru/rules/") }) { Text(stringResource(R.string.rules_help)) }
    }
    rulesState?.let { Text(it, color = if (it == "✓") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
    OutlinedTextField(
        rules,
        { rules = it; rulesState = null },
        modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp),
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
    )
}

@Composable
private fun ModelPage(store: Store, modelCheck: ModelCheck?, setCheck: (ModelCheck?) -> Unit, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    PageHeader(stringResource(R.string.model_title), back)
    Text(stringResource(R.string.model_text), style = MaterialTheme.typography.bodySmall)
    val modelStatus = modelCheck?.status
    var useModel by remember { mutableStateOf(store.settings.useModel) }
    if (Models.HAS_MODEL) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Switch(useModel, {
                useModel = it
                store.saveSettings(store.settings.copy(useModel = it))
            })
            Text(stringResource(R.string.model_use), modifier = Modifier.padding(start = 12.dp))
        }
    }
    Text(
        "${Models.NAME}: " + when (modelStatus) {
            ModelStatus.READY -> stringResource(R.string.model_ready)
            ModelStatus.DOWNLOADABLE -> stringResource(R.string.model_downloadable)
            ModelStatus.DOWNLOADING -> stringResource(R.string.model_downloading)
            ModelStatus.UNAVAILABLE -> stringResource(R.string.model_unavailable)
            null -> "…"
        },
        style = MaterialTheme.typography.bodyMedium,
    )
    if (modelStatus == ModelStatus.UNAVAILABLE) {
        modelCheck?.reason?.let { Text(stringResource(R.string.model_reason, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (Models.HAS_MODEL) {
            Text(stringResource(R.string.model_fix), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    setCheck(null)
                    scope.launch { setCheck(Models.check(context)) }
                }) { Text(stringResource(R.string.model_check_again)) }
                OutlinedButton(onClick = { uri.openUri("https://play.google.com/store/apps/details?id=com.google.android.aicore") }) {
                    Text(stringResource(R.string.model_aicore))
                }
            }
            modelCheck?.details?.let { details ->
                var copied by remember { mutableStateOf(false) }
                OutlinedButton(onClick = {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Kvick model error", details))
                    copied = true
                }) { Text(stringResource(if (copied) R.string.model_copied else R.string.model_copy_details)) }
            }
        }
    }
    val download by Models.download.collectAsState()
    // A download AICore is already running (started here before, or by another app): follow it for its progress.
    androidx.compose.runtime.LaunchedEffect(modelStatus) { if (modelStatus == ModelStatus.DOWNLOADING) Models.startDownload() }
    // When it ends, check again: READY, or the reason it is not.
    androidx.compose.runtime.LaunchedEffect(download?.running) {
        if (download?.running == false) setCheck(Models.check(context))
    }
    if (modelStatus == ModelStatus.DOWNLOADABLE && download?.running != true) {
        OutlinedButton(onClick = { Models.startDownload() }) { Text(stringResource(R.string.model_download)) }
    }
    download?.let { d ->
        if (d.running) {
            if (d.total > 0) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { (d.done.toFloat() / d.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.model_progress, mb(d.done), mb(d.total)), style = MaterialTheme.typography.bodySmall)
            } else {
                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.model_waiting), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.model_download_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        d.error?.let {
            Text(stringResource(R.string.model_download_failed, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { Models.startDownload() }) { Text(stringResource(R.string.model_download_retry)) }
        }
    }
    OutlinedButton(onClick = { uri.openUri("https://kvick.56k.guru/on-device-ai/") }) { Text(stringResource(R.string.model_more)) }
}

private fun mb(bytes: Long) = "${bytes / 1_000_000} MB"

@Composable
private fun PrivacyPage(store: Store, back: () -> Unit) {
    val uri = LocalUriHandler.current
    var cleared by remember { mutableIntStateOf(0) }
    PageHeader(stringResource(R.string.privacy_title), back)
    Text(stringResource(R.string.privacy_text), style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = { store.clearHistory(); cleared++ }) {
        Text(stringResource(if (cleared > 0) R.string.history_cleared else R.string.history_clear))
    }
    Text(stringResource(R.string.history_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedButton(onClick = { uri.openUri("https://kvick.56k.guru/privacy/") }) { Text(stringResource(R.string.privacy_policy)) }
}

@Composable
private fun AboutPage(back: () -> Unit) {
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    PageHeader(stringResource(R.string.about_title), back)
    Text("Kvick $version", style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.about_text), style = MaterialTheme.typography.bodySmall)
    Column {
        HorizontalDivider()
        SettingsRow(stringResource(R.string.about_site), "kvick.56k.guru") { uri.openUri("https://kvick.56k.guru") }
        SettingsRow(stringResource(R.string.about_whats_new), "github.com/Hexagon/kvick/releases") { uri.openUri("https://github.com/Hexagon/kvick/releases") }
        SettingsRow(stringResource(R.string.about_report), "github.com/Hexagon/kvick/issues") { uri.openUri("https://github.com/Hexagon/kvick/issues") }
        SettingsRow(stringResource(R.string.about_source), stringResource(R.string.about_license)) { uri.openUri("https://github.com/Hexagon/kvick") }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

internal fun indexSummary(i: RepoIndex): String =
    if (i.updated == 0L) "No repositories indexed yet."
    else "${i.repos.size} repositories, updated ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(i.updated))}."
