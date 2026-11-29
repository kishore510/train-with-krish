package dev.krishnabuilds.fitness.ui.profiles

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.data.backup.BackupException
import dev.krishnabuilds.fitness.data.backup.BackupManager
import dev.krishnabuilds.fitness.data.backup.StagedBackup
import dev.krishnabuilds.fitness.ui.components.SectionCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.system.exitProcess

sealed interface BackupState {
    data object Idle : BackupState
    data class Working(val label: String) : BackupState
    data class Message(val text: String, val error: Boolean = false) : BackupState
    /** A checked backup, waiting for "Replace everything". */
    data class Confirm(val staged: StagedBackup) : BackupState
    /** Restored: the app restarts now. */
    data object Restart : BackupState
}

@HiltViewModel
class BackupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backups: BackupManager,
    private val clock: Clock,
) : ViewModel() {
    private val _state = MutableStateFlow<BackupState>(BackupState.Idle)
    val state: StateFlow<BackupState> = _state.asStateFlow()

    fun suggestedName(): String = "fitness-backup-${LocalDate.now(clock)}.zip"

    fun export(uri: Uri) = run("Saving backup…") {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Couldn't open the file.")
        val m = out.use { backups.export(it) }
        BackupState.Message("Saved: ${m.profiles} profile${if (m.profiles == 1) "" else "s"} and ${m.photos} photo${if (m.photos == 1) "" else "s"}. Keep the file somewhere private: it holds your health logs and photos.")
    }

    fun open(uri: Uri) = run("Checking backup…") {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open the file.")
        BackupState.Confirm(input.use { backups.stage(it) })
    }

    fun confirm() {
        val s = _state.value as? BackupState.Confirm ?: return
        run("Restoring…") {
            backups.restore(s.staged)
            BackupState.Restart
        }
    }

    fun cancel() {
        (_state.value as? BackupState.Confirm)?.let { backups.discard(it.staged) }
        _state.value = BackupState.Idle
    }

    fun dismiss() { _state.value = BackupState.Idle }

    private fun run(label: String, block: suspend () -> BackupState) {
        if (_state.value is BackupState.Working) return
        _state.value = BackupState.Working(label)
        viewModelScope.launch {
            _state.value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                BackupState.Message(e.message ?: "That backup can't be used.", error = true)
            } catch (e: IOException) {
                BackupState.Message("Couldn't read or write the file. ${e.message.orEmpty()}".trim(), error = true)
            } catch (e: SecurityException) {
                BackupState.Message("The app wasn't allowed to use that file.", error = true)
            }
        }
    }
}

@Composable
fun BackupCard(viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let(viewModel::export) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::open) }
    LaunchedEffect(state) { if (state == BackupState.Restart) restartApp(context) }

    BackupCardContent(
        state = state,
        onExport = { save.launch(viewModel.suggestedName()) },
        onRestore = { pick.launch(arrayOf("application/zip", "application/octet-stream")) },
        onDismiss = viewModel::dismiss,
    )
    (state as? BackupState.Confirm)?.let { c ->
        val m = c.staged.manifest
        val date = Instant.ofEpochMilli(m.createdAt).atZone(java.time.ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault()))
        AlertDialog(
            onDismissRequest = viewModel::cancel,
            title = { Text("Replace everything?") },
            text = {
                Text(
                    "This backup is from $date: ${m.profiles} profile${if (m.profiles == 1) "" else "s"} and ${m.photos} photo${if (m.photos == 1) "" else "s"}.\n\n" +
                        "Restoring replaces all profiles, plans, logs, journal entries, check-ins and photos on this phone. " +
                        "Your AI token stays as it is. The app restarts when it's done.",
                )
            },
            confirmButton = { Button(onClick = viewModel::confirm) { Text("Replace everything") } },
            dismissButton = { TextButton(onClick = viewModel::cancel) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun BackupCardContent(state: BackupState, onExport: () -> Unit, onRestore: () -> Unit, onDismiss: () -> Unit) {
    SectionCard(title = "Backup") {
        Text(
            "Everything on this phone in one file: profiles, plans, logs, journal, check-ins and progress photos. " +
                "Save it to your files or a drive, and restore it on a new phone. The AI token isn't included; set AI up again there.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val busy = state is BackupState.Working || state is BackupState.Restart
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onExport, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.SaveAlt, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export")
            }
            OutlinedButton(onClick = onRestore, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Restore, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restore…")
            }
        }
        when (state) {
            is BackupState.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(state.label, style = MaterialTheme.typography.bodyMedium)
            }
            is BackupState.Message -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text("OK") }
            }
            BackupState.Restart -> Text("Restored. Restarting…", style = MaterialTheme.typography.bodyMedium)
            else -> Unit
        }
    }
}

/** Starts the app afresh in a new process, so nothing still holds the old database. */
fun restartApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    context.startActivity(Intent.makeRestartActivityTask(launch.component))
    context.findActivity()?.finishAffinity()
    exitProcess(0)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
