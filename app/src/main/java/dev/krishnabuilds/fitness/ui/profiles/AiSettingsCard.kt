package dev.krishnabuilds.fitness.ui.profiles

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.remember
import dev.krishnabuilds.fitness.ai.Member
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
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
import dev.krishnabuilds.fitness.ai.InviteLink
import dev.krishnabuilds.fitness.ai.InviteList
import dev.krishnabuilds.fitness.ai.NewInvite
import dev.krishnabuilds.fitness.ai.PlanClient
import dev.krishnabuilds.fitness.ai.ProxyInviteClient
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
import kotlinx.coroutines.flow.first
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
class AiSettingsViewModel @Inject constructor(
    private val store: AiSettingsStore,
    private val client: PlanClient,
    private val invites: ProxyInviteClient,
) : ViewModel() {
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
        if (_ping.value == PingState.Ok && store.config.first().mode == AiMode.PROXY) refreshInvites()
    }

    // ── Invites ──

    private val _joining = MutableStateFlow(false)
    val joining: StateFlow<Boolean> = _joining

    /** Joins the proxy in [text] (an invite link, or a bare code for a known proxy). Returns an error, or null. */
    fun join(text: String, onResult: (String?) -> Unit) = viewModelScope.launch {
        val link = InviteLink.parse(text, store.config.first().proxyUrl.ifBlank { null })
        if (link == null) {
            onResult("That isn't an invite link. It looks like https://…/join/ABCD-EFGH-JKLM.")
            return@launch
        }
        _joining.value = true
        val error = try {
            store.setProxyUrl(link.baseUrl)
            if (!store.config.first().hasToken) store.createToken()
            invites.redeem(link.code)
            store.setMode(AiMode.PROXY)
            null
        } catch (e: AiException) {
            e.message ?: "Couldn't join"
        } finally {
            _joining.value = false
        }
        onResult(error)
        if (error == null) test()
    }

    /** Null until known; then whether this phone may make invites, and what's out there. */
    private val _admin = MutableStateFlow<InviteList?>(null)
    val admin: StateFlow<InviteList?> = _admin

    private val _newInvite = MutableStateFlow<NewInvite?>(null)
    val newInvite: StateFlow<NewInvite?> = _newInvite

    private val _inviteError = MutableStateFlow<String?>(null)
    val inviteError: StateFlow<String?> = _inviteError

    fun refreshInvites() = viewModelScope.launch {
        _admin.value = runCatching { if (invites.isAdmin()) invites.list() else null }.getOrNull()
    }

    fun createInvite(label: String) = invitesCall { _newInvite.value = invites.create(label.trim()) }

    fun dismissNewInvite() {
        _newInvite.value = null
    }

    fun cancelInvite(id: String) = invitesCall { invites.cancel(id) }

    fun removeMember(id: String) = invitesCall { invites.remove(id) }

    private fun invitesCall(block: suspend () -> Unit) = viewModelScope.launch {
        _inviteError.value = try {
            block()
            null
        } catch (e: AiException) {
            e.message
        }
        _admin.value = runCatching { invites.list() }.getOrNull() ?: _admin.value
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
    val modes = listOf(AiMode.OWN_KEY to "My own key", AiMode.PROXY to "Invite / proxy")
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
                        Text("${m.blurb} ${m.weekCost.replaceFirstChar { it.uppercase() }}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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


/**
 * Invite / proxy. A friend pastes the invite link they were sent; that's all. Setting a
 * proxy up by hand (URL, token, hash) is still there, folded away (docs/AI_SETUP.md).
 * On a phone the Worker lists as admin, "Invite friends" makes and manages invites.
 */
@Composable
fun ColumnScope.ProxySetup(viewModel: AiSettingsViewModel) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ping by viewModel.ping.collectAsStateWithLifecycle()
    val cfg = config ?: return
    var byHand by rememberSaveable { mutableStateOf(false) }
    // Find out whether this phone can invite, once it's connected.
    LaunchedEffect(cfg.ready) { if (cfg.ready) viewModel.refreshInvites() }

    if (!cfg.ready || ping is PingState.Failed) JoinWithInvite(viewModel)
    if (cfg.ready) {
        PingResult(ping)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = viewModel::test,
                enabled = ping != PingState.Checking,
                modifier = Modifier.weight(1f).heightIn(min = TapTarget),
            ) { Text(if (ping == PingState.Checking) "Checking…" else "Test connection") }
        }
        InviteFriends(viewModel)
    }
    TextButton(onClick = { byHand = !byHand }) { Text(if (byHand) "Hide manual setup" else "Set up a proxy by hand") }
    if (byHand) ManualProxySetup(viewModel)
}

@Composable
private fun ColumnScope.JoinWithInvite(viewModel: AiSettingsViewModel) {
    val context = LocalContext.current
    val joining by viewModel.joining.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    fun join(value: String) = viewModel.join(value) { e -> error = e; if (e == null) text = "" }

    Text("Join with an invite", style = MaterialTheme.typography.titleMedium)
    Text(
        "Got an invite link from a friend? Copy it, then tap Paste invite. They pay for the AI; nothing to set up.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = {
            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
            val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            if (pasted.isBlank()) error = "Nothing copied yet. Copy the invite link, then tap again." else { text = pasted.trim(); join(pasted) }
        },
        enabled = !joining,
        modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
    ) {
        Icon(Icons.Outlined.ContentPaste, null)
        Spacer(Modifier.width(8.dp))
        Text(if (joining) "Joining…" else "Paste invite", style = MaterialTheme.typography.titleMedium)
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; error = null },
        label = { Text("Or type the invite link or code") },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    )
    if (text.isNotBlank()) {
        OutlinedButton(onClick = { join(text) }, enabled = !joining, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Join") }
    }
}

/** On the owner's phone: make an invite, share it, see who joined, remove someone. */
@Composable
private fun ColumnScope.InviteFriends(viewModel: AiSettingsViewModel) {
    val list by viewModel.admin.collectAsStateWithLifecycle()
    val created by viewModel.newInvite.collectAsStateWithLifecycle()
    val error by viewModel.inviteError.collectAsStateWithLifecycle()
    val state = list ?: return
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<Member?>(null) }

    HorizontalDivider()
    Text("Invite friends", style = MaterialTheme.typography.titleMedium)
    Text(
        "Make a link for each friend. It works once, on one phone, for 7 days. Their plans then use this proxy and its limits.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = name,
        onValueChange = { name = it.take(40) },
        label = { Text("Their name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    )
    Button(onClick = { viewModel.createInvite(name); name = "" }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
        Text("Create invite link")
    }
    error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }

    if (state.invites.isNotEmpty()) {
        Text("Waiting to join", style = MaterialTheme.typography.titleSmall)
        state.invites.forEach { i ->
            PersonRow(i.label, "Link runs out ${shortDate(i.expiresAt)}") { TextButton(onClick = { viewModel.cancelInvite(i.id) }) { Text("Cancel") } }
        }
    }
    if (state.members.isNotEmpty()) {
        Text("Joined", style = MaterialTheme.typography.titleSmall)
        state.members.forEach { m ->
            PersonRow(m.label, "Since ${shortDate(m.joinedAt)}") { TextButton(onClick = { removing = m }) { Text("Remove") } }
        }
    }

    created?.let { invite ->
        val message = "Join me for AI meal and workout plans in the fitness app. Install the app, then open this link for the steps:\n${invite.link}"
        AlertDialog(
            onDismissRequest = viewModel::dismissNewInvite,
            title = { Text("Invite ready") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Send this link with the app. It works once, for 7 days.")
                    SelectionContainer { Text(invite.link, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
                    context.startActivity(Intent.createChooser(send, "Send invite"))
                    viewModel.dismissNewInvite()
                }) { Text("Share") }
            },
            dismissButton = {
                TextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Invite", invite.link))
                    viewModel.dismissNewInvite()
                }) { Text("Copy") }
            },
        )
    }
    removing?.let { m ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${m.label}?") },
            text = { Text("Their phone stops getting AI plans from this proxy. Plans already on it stay. You can invite them again later.") },
            confirmButton = { TextButton(onClick = { viewModel.removeMember(m.id); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun PersonRow(name: String, detail: String, action: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = TapTarget), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action()
    }
}

private fun shortDate(epochSec: Long): String =
    Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))

/** The manual way: the proxy's URL and this phone's token, whose hash the owner adds on GitHub. */
@Composable
private fun ColumnScope.ManualProxySetup(viewModel: AiSettingsViewModel) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val cfg = config ?: return
    val context = LocalContext.current
    var url by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(cfg.proxyUrl) { if (url.isBlank()) url = cfg.proxyUrl }
    var pasting by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    Text(
        "For whoever runs the proxy. The API key stays on the proxy; this phone holds only a random token. Requests send targets, diet rules and health notes, never names.",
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
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = viewModel::createToken, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Create token") }
            OutlinedButton(onClick = { pasting = true }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Enter a token") }
        }
    } else {
        Text("Token hash (safe to share)", style = MaterialTheme.typography.titleSmall)
        SelectionContainer {
            Text(hash, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
        }
        Text(
            "Added to USER_TOKEN_HASHES (or ADMIN_TOKEN_HASHES, to make invites) on GitHub, then the “AI proxy” workflow is re-run.",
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
            TextButton(onClick = { confirmRemove = true }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Remove token") }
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
            text = { Text("Plans already on this phone stay. New AI plans need a new invite or token.") },
            confirmButton = { TextButton(onClick = { viewModel.removeToken(); confirmRemove = false }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Keep") } },
        )
    }
}
