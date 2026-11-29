package dev.krishnabuilds.fitness.ui.profiles

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.ai.AiException
import dev.krishnabuilds.fitness.ai.AiModel
import dev.krishnabuilds.fitness.ai.PlanClient
import dev.krishnabuilds.fitness.data.prefs.AiConfig
import dev.krishnabuilds.fitness.data.prefs.AiMode
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore.Companion.LIMIT_PER_DAY
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore.Companion.LIMIT_PER_HOUR
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PingState {
    data object Idle : PingState
    data object Checking : PingState
    data object Ok : PingState
    data class Failed(val message: String) : PingState
}

@HiltViewModel
class AiSettingsViewModel @Inject constructor(private val store: AiSettingsStore, private val client: PlanClient) : ViewModel() {
    val config: StateFlow<AiConfig?> = store.config.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _ping = MutableStateFlow<PingState>(PingState.Idle)
    val ping: StateFlow<PingState> = _ping

    fun setMode(mode: AiMode) = viewModelScope.launch {
        store.setMode(mode)
        _ping.value = PingState.Idle
    }

    fun setModel(model: AiModel) = viewModelScope.launch {
        store.setModel(model)
        _ping.value = PingState.Idle
    }

    /** Saves the key, then checks it straight away. Returns an error for the field, or null. */
    fun saveKey(key: String, onResult: (String?) -> Unit) = viewModelScope.launch {
        val error = runCatching { store.setApiKey(key) }.exceptionOrNull()?.message
        onResult(error)
        if (error == null) test()
    }

    fun removeKey() = viewModelScope.launch {
        store.clearApiKey()
        _ping.value = PingState.Idle
    }

    fun saveUrl(url: String) = viewModelScope.launch {
        store.setProxyUrl(url)
        _ping.value = PingState.Idle
    }

    fun createToken() = viewModelScope.launch { store.createToken() }

    /** Returns an error message, or null when the token was saved. */
    fun pasteToken(token: String, onResult: (String?) -> Unit) = viewModelScope.launch {
        onResult(runCatching { store.setToken(token) }.exceptionOrNull()?.message)
    }

    fun removeToken() = viewModelScope.launch {
        store.clearToken()
        _ping.value = PingState.Idle
    }

    fun test() = viewModelScope.launch {
        _ping.value = PingState.Checking
        _ping.value = try {
            client.ping()
            PingState.Ok
        } catch (e: AiException) {
            PingState.Failed(e.message ?: "Couldn't reach Claude")
        }
    }
}

/** Settings → AI. */
@Composable
fun AiSettingsCard(viewModel: AiSettingsViewModel = hiltViewModel()) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val cfg = config ?: return
    SectionCard(title = "AI") {
        Text(
            "AI writes your meal and workout plans and can change them on request. Without it, the app makes simpler built-in plans on the phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AiModeChooser(cfg.mode, viewModel::setMode)
        when (cfg.mode) {
            AiMode.OWN_KEY -> OwnKeySetup(viewModel)
            AiMode.PROXY -> ProxySetup(viewModel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiModeChooser(mode: AiMode, onChange: (AiMode) -> Unit) {
    val modes = listOf(AiMode.OWN_KEY to "My own key", AiMode.PROXY to "A proxy")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        modes.forEachIndexed { i, (m, label) ->
            SegmentedButton(
                selected = mode == m,
                onClick = { onChange(m) },
                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(label) }
        }
    }
}

/** A Claude API key typed or pasted in, kept encrypted on this phone. */
@Composable
fun ColumnScope.OwnKeySetup(viewModel: AiSettingsViewModel) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ping by viewModel.ping.collectAsStateWithLifecycle()
    val cfg = config ?: return
    var key by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    Text(
        "Plans go straight from this phone to Claude, on your own Anthropic account. Get a key at platform.claude.com → API keys, and set a monthly spend limit there.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (!cfg.hasKey) {
        OutlinedTextField(
            value = key,
            onValueChange = { key = it.trim(); error = null },
            label = { Text("Claude API key") },
            placeholder = { Text("sk-ant-…") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            isError = error != null,
            supportingText = { Text(error ?: "Stored encrypted on this phone only. Never in backups.") },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
        )
        Button(
            onClick = { viewModel.saveKey(key) { e -> if (e == null) key = "" else error = e } },
            enabled = key.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
        ) { Text("Save and check key") }
    } else {
        Text("Key ending …${cfg.keyHint}", style = MaterialTheme.typography.titleMedium)
        Text("Model", style = MaterialTheme.typography.titleSmall)
        Column(Modifier.selectableGroup()) {
            AiModel.entries.forEach { m ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = TapTarget)
                        .selectable(selected = cfg.model == m, onClick = { viewModel.setModel(m) }, role = Role.RadioButton),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = cfg.model == m, onClick = null)
                    Column(Modifier.weight(1f)) {
                        Text(m.label, style = MaterialTheme.typography.bodyLarge)
                        Text(m.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Text(
            "To protect your bill, this phone sends at most $LIMIT_PER_HOUR requests an hour and $LIMIT_PER_DAY a day. A week's plan uses 1–3.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { confirmRemove = true }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Remove key") }
            Button(
                onClick = viewModel::test,
                enabled = ping != PingState.Checking,
                modifier = Modifier.weight(1f).heightIn(min = TapTarget),
            ) { Text(if (ping == PingState.Checking) "Checking…" else "Test") }
        }
    }
    PingResult(ping)

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove the key?") },
            text = { Text("Plans already on this phone stay. New AI plans need a key again; built-in plans still work.") },
            confirmButton = { TextButton(onClick = { viewModel.removeKey(); confirmRemove = false }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Keep") } },
        )
    }
}

@Composable
private fun PingResult(ping: PingState) {
    when (ping) {
        PingState.Ok -> Text("Connected. AI plans are ready to go.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        is PingState.Failed -> Text(ping.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        else -> Unit
    }
}

/** The household Worker: its URL and this phone's token (docs/AI_SETUP.md). */
@Composable
fun ColumnScope.ProxySetup(viewModel: AiSettingsViewModel) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ping by viewModel.ping.collectAsStateWithLifecycle()
    val cfg = config ?: return
    val context = LocalContext.current
    var url by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(cfg.proxyUrl) { if (url.isBlank()) url = cfg.proxyUrl }
    var pasting by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    Text(
        "Plans go through a proxy someone runs for you, so the API key stays off this phone. A request sends targets, diet rules and health notes, never names. Nothing is stored on the proxy.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = url,
        onValueChange = { url = it.trim() },
        label = { Text("Proxy URL") },
        placeholder = { Text("https://fitness-ai-proxy.you.workers.dev") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        isError = url.isNotEmpty() && !url.startsWith("https://"),
        supportingText = if (url.isNotEmpty() && !url.startsWith("https://")) ({ Text("Must start with https://") }) else null,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    )
    if (url.trimEnd('/') != cfg.proxyUrl) {
        Button(onClick = { viewModel.saveUrl(url) }, enabled = url.startsWith("https://"), modifier = Modifier.heightIn(min = 48.dp)) { Text("Save URL") }
    }

    val hash = cfg.tokenHash
    if (hash == null) {
        Text("This phone has no token yet.", style = MaterialTheme.typography.titleMedium)
        Text(
            "Create one here. Only its hash leaves the phone: send it to whoever runs the proxy, to add to USER_TOKEN_HASHES.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = viewModel::createToken, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Create token") }
            OutlinedButton(onClick = { pasting = true }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Enter a token") }
        }
    } else {
        Text("Token hash (safe to share)", style = MaterialTheme.typography.titleMedium)
        SelectionContainer {
            Text(hash, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
        }
        Text(
            "It goes in the USER_TOKEN_HASHES secret on GitHub (comma-separated if there are several phones), then the “AI proxy” workflow is re-run.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Token hash", hash))
                },
                modifier = Modifier.weight(1f).heightIn(min = TapTarget),
            ) { Text("Copy hash") }
            Button(
                onClick = viewModel::test,
                enabled = cfg.ready && ping != PingState.Checking,
                modifier = Modifier.weight(1f).heightIn(min = TapTarget),
            ) { Text(if (ping == PingState.Checking) "Checking…" else "Test") }
        }
        PingResult(ping)
        TextButton(onClick = { confirmRemove = true }) { Text("Remove token from this phone") }
    }

    if (pasting) {
        var token by rememberSaveable { mutableStateOf("") }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { pasting = false },
            title = { Text("Enter a token") },
            text = {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it.trim(); error = null },
                    label = { Text("Token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.pasteToken(token) { e -> if (e == null) pasting = false else error = e } }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { pasting = false }) { Text("Cancel") } },
        )
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove the token?") },
            text = { Text("Plans already on this phone stay. New AI plans need a token again, and a new token's hash must be added to the proxy.") },
            confirmButton = { TextButton(onClick = { viewModel.removeToken(); confirmRemove = false }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Keep") } },
        )
    }
}
