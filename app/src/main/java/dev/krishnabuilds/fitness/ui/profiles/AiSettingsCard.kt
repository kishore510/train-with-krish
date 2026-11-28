package dev.krishnabuilds.fitness.ui.profiles

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import dev.krishnabuilds.fitness.ai.PlanClient
import dev.krishnabuilds.fitness.data.prefs.AiConfig
import dev.krishnabuilds.fitness.data.prefs.AiSettingsStore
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
            PingState.Failed(e.message ?: "Couldn't reach the proxy")
        }
    }
}

@Composable
fun AiSettingsCard(viewModel: AiSettingsViewModel = hiltViewModel()) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ping by viewModel.ping.collectAsStateWithLifecycle()
    val cfg = config ?: return
    val context = LocalContext.current
    var url by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(cfg.proxyUrl) { if (url.isBlank()) url = cfg.proxyUrl }
    var pasting by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    SectionCard(title = "AI") {
        Text(
            "Plans are written by Claude through your own proxy. A plan request sends targets, diet rules and health notes, never names. Nothing is stored on the proxy.",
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
                "Create one here. Only its hash leaves the phone: you paste the hash into the USER_TOKEN_HASHES secret on GitHub.",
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
                "Add it to the USER_TOKEN_HASHES secret on GitHub (comma-separated if there are two phones), then re-run the “AI proxy” workflow.",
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
            when (val p = ping) {
                PingState.Ok -> Text("Connected. Plans are ready to go.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                is PingState.Failed -> Text(p.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                else -> Unit
            }
            TextButton(onClick = { confirmRemove = true }) { Text("Remove token from this phone") }
        }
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
            text = { Text("Plans already on this phone stay. New plans need a token again, and a new token's hash must be added on GitHub.") },
            confirmButton = { TextButton(onClick = { viewModel.removeToken(); confirmRemove = false }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Keep") } },
        )
    }
}
