package io.github.hexagon.kvick

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.github.hexagon.kvick.core.Assist
import io.github.hexagon.kvick.core.Candidate
import io.github.hexagon.kvick.core.RuleCheck
import io.github.hexagon.kvick.core.Shortcut
import io.github.hexagon.kvick.core.Target
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The input box. Opened by the launcher icon, the assistant gesture (ACTION_ASSIST), the Quick Settings tile,
 * "Kvick" in the text selection menu and sharing text to Kvick. Translucent over whatever was on screen, with the
 * keyboard up; it closes itself after running something.
 */
@android.annotation.SuppressLint("CustomSplashScreen") // Not a splash screen: the input box itself.
class LaunchActivity : ComponentActivity() {
    /**
     * What the box starts with, and a counter that resets it. The activity is singleTask and often still alive when
     * Kvick is opened again; without a reset the last input would still be there and have to be deleted first.
     */
    private data class Opening(val text: String, val id: Int)

    private val opening = androidx.compose.runtime.mutableStateOf(Opening("", 0))

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (runSuggestion(intent)) return finishAndRemoveTask()
        opening.value = Opening(initialText(intent), opening.value.id + 1)
    }

    /** Leaving Kvick (home, another app, screen off) empties the box for next time; rotating the phone does not. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            opening.value = Opening("", opening.value.id + 1)
            // The home screen bar shows another command next time, from what was just run.
            SearchWidget.refresh(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val store = Store.get(this)
        if (!store.settings.onboarded && intent.action == Intent.ACTION_MAIN) {
            startActivity(Intent(this, SettingsActivity::class.java))
            finish()
            return
        }
        if (runSuggestion(intent)) return finishAndRemoveTask()
        opening.value = Opening(initialText(intent), 0)
        setContent {
            KvickTheme {
                val o = opening.value
                androidx.compose.runtime.key(o.id) { Launcher(
                    store = store,
                    initial = o.text,
                    onRun = ::run,
                    onSettings = { draft, pack ->
                        val i = Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_TOKEN, store.token)
                        if (draft != null) i.putExtra(SettingsActivity.EXTRA_RULES_DRAFT, draft)
                        if (pack != null) i.putExtra(SettingsActivity.EXTRA_PACK, pack)
                        startActivity(i)
                        finish()
                    },
                    onDismiss = ::finishAndRemoveTask,
                ) }
            }
        }
        lifecycleScope.launch(Dispatchers.IO) { store.refreshIndex() }
        lifecycleScope.launch(Dispatchers.IO) { store.loadApps() }
    }

    private fun initialText(intent: Intent): String = when (intent.action) {
        Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        Intent.ACTION_SEARCH, Intent.ACTION_WEB_SEARCH, SuggestionProvider.ACTION ->
            intent.getStringExtra(android.app.SearchManager.QUERY)
        else -> null
    }.orEmpty().trim().replace(Regex("\\s+"), " ")

    /**
     * A result tapped in the phone's search ([SuggestionProvider]): runs it, as Enter would here. False if it is gone
     * or needs the box (a pack to configure), or if the intent is not from a row of the provider; then the box opens
     * with the text, and nothing runs or is recorded.
     */
    private fun runSuggestion(intent: Intent): Boolean {
        if (intent.action != SuggestionProvider.ACTION) return false
        val input = intent.getStringExtra(android.app.SearchManager.QUERY)?.trim().orEmpty()
        val data = intent.getStringExtra(android.app.SearchManager.EXTRA_DATA_KEY) ?: return false
        val store = Store.get(this)
        if (!data.startsWith(store.token)) return false
        val title = data.removePrefix(store.token)
        val engine = store.engine()
        val c = SuggestionProvider.results(engine.suggest(input, System.currentTimeMillis())).firstOrNull { it.title == title }
        if (c == null || c.target is Target.Configure || !Runner.run(this, c.target)) return false
        lifecycleScope.launch(Dispatchers.IO) { store.record(engine, input, c, System.currentTimeMillis()) }
        return true
    }

    /**
     * Runs a candidate; false if the input box should stay open. [learn] is what was typed before the model rewrote it
     * as a command: it is recorded too, so the same words find the result next time without the model.
     */
    private fun run(input: String, candidate: Candidate, learn: String?) {
        val store = Store.get(this)
        if (candidate.target is Target.AddAlias || candidate.target is Target.Notice || candidate.target is Target.Configure) return
        if (Runner.run(this, candidate.target)) {
            val engine = store.engine()
            lifecycleScope.launch(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                store.record(engine, input, candidate, now)
                if (learn != null) store.record(store.engine(), learn, candidate, now)
            }
            finishAndRemoveTask()
        }
    }
}

@Composable
private fun Launcher(
    store: Store,
    initial: String,
    onRun: (input: String, candidate: Candidate, learn: String?) -> Unit,
    /** Opens the settings: with the rules text plus a draft rule ("Make a rule" without a model), or at a pack. */
    onSettings: (draft: String?, pack: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var text by remember { mutableStateOf(initial) }
    val hint = remember { store.hint() }
    var results by remember { mutableStateOf(emptyList<Candidate>()) }
    /** With the box empty, the command that gave the preselected row: shown as the placeholder in place of [hint]. */
    var topInput by remember { mutableStateOf<String?>(null) }
    var modelReady by remember { mutableStateOf(false) }
    var thinking by remember { mutableStateOf(false) }
    var proposal by remember { mutableStateOf<RuleCheck.Result?>(null) }
    /** What was typed, and the command the model rewrote it as ([Assist.rewriteCommand]). */
    var rewritten by remember { mutableStateOf<Pair<String, String>?>(null) }
    /** Inputs the model found no command for: Enter searches the web for them at once. */
    val noCommand = remember { mutableSetOf<String>() }

    LaunchedEffect(Unit) {
        modelReady = store.settings.useModel && Models.status(context) == ModelStatus.READY
    }

    /** `add juicessh as j`: saves the shortcut and puts its name in the box, so Enter tries it. */
    fun runOrAdd(c: Candidate) {
        when (val t = c.target) {
            is Target.AddAlias -> {
                val error = store.addAlias(t.name, t.value)
                val msg = error ?: resources.getString(R.string.alias_added, t.name, t.label)
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                if (error == null) text = t.name
            }
            is Target.Configure -> onSettings(null, t.pack)
            is Target.Notice -> android.widget.Toast.makeText(context, t.message, android.widget.Toast.LENGTH_LONG).show()
            else -> onRun(text, c, rewritten?.takeIf { it.second == text }?.first)
        }
    }

    /** Enter: the best result, unless it is too close to call; then the on-device model picks among the best. */
    fun go() {
        val top = results.firstOrNull() ?: return
        // Only the web search: the model may know the command for it ("väck mig halv sju" → "a 6:30"). It goes in the
        // box with its result in the list, and Enter runs it; if there is none, Enter searches as before.
        if (modelReady && top.source == Candidate.Source.SEARCH && text !in noCommand) {
            val original = text
            thinking = true
            scope.launch {
                val rw = withTimeoutOrNull(4_000) {
                    Assist.rewriteCommand(Models.model(context), original, store.engine(), System.currentTimeMillis())
                }
                thinking = false
                if (rw == null) {
                    noCommand += original
                    return@launch runOrAdd(top)
                }
                rewritten = original to rw.command
                text = rw.command
                android.widget.Toast.makeText(context, resources.getString(R.string.rewritten, original, rw.result.title), android.widget.Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (!modelReady || !Assist.isUncertain(results, text, store.engine().usage)) return runOrAdd(top)
        thinking = true
        scope.launch {
            val chosen = withTimeoutOrNull(3_000) { Assist.choose(Models.model(context), text, results) }
            thinking = false
            runOrAdd(chosen ?: top)
        }
    }

    /** "Make a rule": a shortcut in the user's own words becomes `add … as …` in the box; otherwise a rule. */
    fun proposeRule() {
        if (!modelReady) {
            val engine = store.engine()
            return onSettings(Shortcut.draft(text, store.readRules(), engine.rules, store.registry), null)
        }
        thinking = true
        scope.launch {
            val engine = store.engine()
            val rewritten = withTimeoutOrNull(10_000) { Assist.rewriteShortcut(Models.model(context), text, store.apps) }
            if (rewritten != null) {
                thinking = false
                text = rewritten
                return@launch
            }
            proposal = withTimeoutOrNull(20_000) {
                Assist.proposeRule(Models.model(context), text, engine.rules, store.registry)
            } ?: RuleCheck.Result(null, null, listOf("The on-device model took too long."))
            thinking = false
        }
    }

    val makeRuleTitle = stringResource(R.string.make_rule, text)
    val makeRuleSub = stringResource(if (modelReady) R.string.make_rule_sub else R.string.make_rule_draft_sub)
    // Opened with text (selected, shared or a web search), the results are empty until the engine has answered.
    val noRuleMatched = text.isNotBlank() && results.isNotEmpty() && results.all { it.source == Candidate.Source.SEARCH || it.source == Candidate.Source.HISTORY }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    LaunchedEffect(text) {
        // Rules and ranking take a few milliseconds; the first call also loads the rules.
        val (found, input) = withContext(Dispatchers.Default) {
            val engine = store.engine()
            val found = engine.suggest(text, System.currentTimeMillis())
            found to if (text.isBlank()) found.firstOrNull()?.let(engine::lastInput) else null
        }
        results = found
        topInput = input
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            // Not clickable(): a screen reader would find a button without a name over the whole screen. Back closes too.
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
            .imePadding()
            .navigationBarsPadding()
            .statusBarsPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
                .pointerInput(Unit) { detectTapGestures {} },
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
        ) {
            // A screen reader reads the input first, then messages, then the results from the best match, which is at the
            // bottom of the list, and the settings button last.
            Column(Modifier.semantics { isTraversalGroup = true }) {
                Column(Modifier.semantics { isTraversalGroup = true; traversalIndex = -2f }) {
                    store.rulesError?.let {
                        Text(
                            stringResource(R.string.rules_error, it),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp),
                        )
                    }
                    proposal?.let { p ->
                        ProposalPanel(
                            p,
                            onAccept = {
                                val error = store.appendRule(p.toml!!)
                                proposal = if (error == null) null else p.copy(problems = listOf(error))
                                if (error == null) p.preview?.let { onRun(text, it, null) }
                            },
                            onEdit = {
                                proposal = null
                                onSettings(
                                    store.readRules().trimEnd() + "\n\n# Suggested by Kvick for \"$text\": change it if you like, then Save.\n" + p.toml!!.trim() + "\n",
                                    null,
                                )
                            },
                            onCancel = { proposal = null },
                        )
                    }
                    if (thinking) {
                        Text(
                            stringResource(R.string.thinking),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(16.dp, 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                // The best match is nearest the input, where the thumb is.
                // Shrinks to what is left, so the input row (and the settings button) stays above the keyboard.
                LazyColumn(
                    reverseLayout = true,
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).semantics { isTraversalGroup = true; traversalIndex = -1f },
                ) {
                    itemsIndexed(results) { i, c -> ResultRow(c, index = i) { runOrAdd(c) } }
                    if (noRuleMatched && proposal == null) {
                        item {
                            ResultRow(
                                Candidate(makeRuleTitle, makeRuleSub, results.first().target, 0.0),
                                index = results.size,
                                onClick = ::proposeRule,
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.weight(1f).focusRequester(focus).semantics { traversalIndex = -3f },
                        singleLine = true,
                        placeholder = { Text(topInput ?: hint ?: stringResource(R.string.hint), fontFamily = FontFamily.Monospace, maxLines = 1) },
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(onGo = { go() }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    val settings = stringResource(R.string.settings)
                    TextButton(onClick = { onSettings(null, null) }) {
                        Text("⚙", Modifier.clearAndSetSemantics { contentDescription = settings }, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
    }
}

/** A result, [index] from the best match (0), which is the one Enter runs. */
@Composable
private fun ResultRow(c: Candidate, index: Int, onClick: () -> Unit) {
    val first = index == 0
    val enterRuns = stringResource(R.string.enter_runs)
    Row(
        Modifier
            .fillMaxWidth()
            .semantics {
                traversalIndex = index.toFloat()
                if (first) {
                    // Read out when it changes, so what Enter will run is known while typing.
                    contentDescription = "${c.title}, ${c.subtitle}"
                    stateDescription = enterRuns
                    liveRegion = LiveRegionMode.Polite
                }
            }
            .clickable(onClick = onClick)
            .background(if (first) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f) else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                c.title,
                fontWeight = if (first) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                c.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (first) {
            Spacer(Modifier.width(8.dp))
            Text("⏎", Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A rule the model proposed, checked by the engine: shown in full, added only if the user accepts it. */
@Composable
private fun ProposalPanel(p: RuleCheck.Result, onAccept: () -> Unit, onEdit: () -> Unit, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp)) {
        Text(stringResource(R.string.proposal_title), style = MaterialTheme.typography.titleSmall)
        p.toml?.let {
            // Selectable, so it can be copied.
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(it, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.padding(vertical = 6.dp))
            }
        }
        if (p.ok) {
            p.preview?.let { Text(stringResource(R.string.proposal_result, it.subtitle), style = MaterialTheme.typography.bodySmall) }
        } else {
            p.problems.forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (p.ok) androidx.compose.material3.Button(onClick = onAccept) { Text(stringResource(R.string.proposal_accept)) }
            if (p.toml != null) TextButton(onClick = onEdit) { Text(stringResource(R.string.proposal_edit)) }
            TextButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel)) }
        }
    }
}
