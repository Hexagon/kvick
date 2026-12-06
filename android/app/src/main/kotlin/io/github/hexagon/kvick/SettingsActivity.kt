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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val context = LocalContext.current

    var openPack by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialPack) }
    var rules by remember { mutableStateOf(draft ?: store.readRules()) }
    val draftNote = stringResource(R.string.rules_draft)
    var rulesState by remember { mutableStateOf(if (draft != null) draftNote else null) }
    val rulesView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    if (draft != null) androidx.compose.runtime.LaunchedEffect(Unit) { rulesView.bringIntoView() }
    var cleared by remember { mutableIntStateOf(0) }

    Column(
        Modifier
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val pack = openPack?.let { name -> store.packs.firstOrNull { it.pack?.name == name } }
        if (pack != null) {
            PackScreen(store, pack) { openPack = null }
            return@Column
        }
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.tagline), color = MaterialTheme.colorScheme.onSurfaceVariant)

        Section(stringResource(R.string.open_title))
        Text(stringResource(R.string.open_choose))
        Text(stringResource(R.string.open_gesture_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(if (assistant) R.string.assistant_on else R.string.assistant_off), style = MaterialTheme.typography.bodySmall)
        if (!assistant) Button(onClick = openAssistantSettings) { Text(stringResource(R.string.assistant_button)) }

        Text(stringResource(R.string.open_bar_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.open_bar_text), style = MaterialTheme.typography.bodySmall)
        var widgetManual by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { widgetManual = !SearchWidget.requestPin(context) }) { Text(stringResource(R.string.widget_button)) }
        if (widgetManual) Text(stringResource(R.string.widget_manual), style = MaterialTheme.typography.bodySmall)

        if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
            Text(stringResource(R.string.open_samsung_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.samsung_hint), style = MaterialTheme.typography.bodySmall)
        }

        Text(stringResource(R.string.open_extras_title), style = MaterialTheme.typography.titleSmall)
        if (addTile != null) OutlinedButton(onClick = addTile) { Text(stringResource(R.string.tile_button)) }
        else Text(stringResource(R.string.tile_manual), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.select_hint), style = MaterialTheme.typography.bodySmall)
        Button(onClick = tryIt) { Text(stringResource(R.string.try_button)) }

        Section(stringResource(R.string.packs_title))
        Text(stringResource(R.string.packs_text), style = MaterialTheme.typography.bodySmall)
        PackList(store.packs, store.settings.disabledPacks) { openPack = it }

        Section(stringResource(R.string.rules_title))
        Text(stringResource(R.string.rules_text), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            rules,
            { rules = it; rulesState = null },
            modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp)
                .bringIntoViewRequester(rulesView),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
        rulesState?.let { Text(it, color = if (it == "✓") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { rulesState = store.saveRules(rules) ?: "✓" }) { Text(stringResource(R.string.rules_save)) }
            OutlinedButton(onClick = { uri.openUri("https://kvick.56k.guru/rules/") }) { Text(stringResource(R.string.rules_help)) }
        }

        Section(stringResource(R.string.model_title))
        Text(stringResource(R.string.model_text), style = MaterialTheme.typography.bodySmall)
        var modelCheck by remember { mutableStateOf<ModelCheck?>(null) }
        val modelStatus = modelCheck?.status
        var useModel by remember { mutableStateOf(store.settings.useModel) }
        androidx.compose.runtime.LaunchedEffect(Unit) { modelCheck = Models.check(context) }
        Text(
            "${Models.NAME}: " + when (modelStatus) {
                ModelStatus.READY -> stringResource(R.string.model_ready)
                ModelStatus.DOWNLOADABLE -> stringResource(R.string.model_downloadable)
                ModelStatus.DOWNLOADING -> stringResource(R.string.model_downloading)
                ModelStatus.UNAVAILABLE -> stringResource(R.string.model_unavailable)
                null -> "…"
            },
            style = MaterialTheme.typography.bodySmall,
        )
        if (modelStatus == ModelStatus.UNAVAILABLE) {
            modelCheck?.reason?.let { Text(stringResource(R.string.model_reason, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (Models.HAS_MODEL) {
                Text(stringResource(R.string.model_fix), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        modelCheck = null
                        scope.launch { modelCheck = Models.check(context) }
                    }) { Text(stringResource(R.string.model_check_again)) }
                    OutlinedButton(onClick = { uri.openUri("https://play.google.com/store/apps/details?id=com.google.android.aicore") }) {
                        Text(stringResource(R.string.model_aicore))
                    }
                }
                modelCheck?.details?.let { details ->
                    OutlinedButton(onClick = {
                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Kvick model error", details))
                    }) { Text(stringResource(R.string.model_copy_details)) }
                }
            }
        }
        if (modelStatus == ModelStatus.DOWNLOADABLE) {
            OutlinedButton(onClick = {
                modelCheck = ModelCheck(ModelStatus.DOWNLOADING)
                scope.launch { Models.download(context); modelCheck = Models.check(context) }
            }) { Text(stringResource(R.string.model_download)) }
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.Switch(useModel, {
                useModel = it
                store.saveSettings(store.settings.copy(useModel = it))
            })
            Text(stringResource(R.string.model_use), modifier = Modifier.padding(start = 12.dp))
        }

        Section(stringResource(R.string.privacy_title))
        Text(stringResource(R.string.privacy_text), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { store.clearHistory(); cleared++ }) {
            Text(stringResource(if (cleared > 0) R.string.history_cleared else R.string.history_clear))
        }
        val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
        Text("Kvick $version", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(title, style = MaterialTheme.typography.titleMedium)
}

internal fun indexSummary(i: RepoIndex): String =
    if (i.updated == 0L) "No repositories indexed yet."
    else "${i.repos.size} repositories, updated ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(i.updated))}."
