package dev.krishnabuilds.fitness.ui.photos

import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.data.db.ProgressPhoto
import dev.krishnabuilds.fitness.domain.progress.Pose
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.TapTarget
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Every set of progress photos, newest first, with import and compare. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressPhotosScreen(
    onBack: () -> Unit,
    onTakePhotos: () -> Unit,
    onCompare: () -> Unit,
    viewModel: PhotosViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var importPose by remember { mutableStateOf<Pose?>(null) }
    var askPose by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<ProgressPhoto?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val pose = importPose
        if (uri != null && pose != null) viewModel.import(pose, uri)
        importPose = null
    }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    CompositionLocalProvider(LocalPhotoLoader provides viewModel::loadPhoto) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Progress photos") },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            containerColor = MaterialTheme.colorScheme.background,
        ) { padding ->
            val s = state as? PhotosUiState.Ready
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onTakePhotos, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) {
                            Icon(Icons.Outlined.CameraAlt, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Take photos")
                        }
                        OutlinedButton(onClick = { askPose = true }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Import") }
                    }
                }
                if (s != null && s.photos.size >= 2) {
                    item { OutlinedButton(onClick = onCompare, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) { Text("Compare two dates") } }
                }
                if (s != null && s.photos.isEmpty()) {
                    item {
                        EmptyState(
                            emoji = "📸",
                            title = "No photos yet",
                            body = "Stand in the same spot and light each time. The camera shows your last photo faintly, so lining up is easy. Photos stay on this phone.",
                        )
                    }
                }
                if (s != null) {
                    val sets = s.photos.groupBy { it.day }.toSortedMap(compareByDescending { it })
                    items(sets.entries.toList(), key = { it.key.toEpochDay() }) { (day, photos) -> PhotoSetRow(day, photos) { viewing = it } }
                }
            }
        }

        if (askPose) {
            AlertDialog(
                onDismissRequest = { askPose = false },
                title = { Text("Import which pose?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("The photo is dated by when it was taken, if the file says.", style = MaterialTheme.typography.bodyMedium)
                        ChoiceChips(Pose.entries, null, { it.label }, { pose ->
                            askPose = false
                            importPose = pose
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { askPose = false }) { Text("Cancel") } },
            )
        }

        viewing?.let { photo ->
            PhotoViewer(photo, onDelete = { viewModel.delete(photo); viewing = null }, onDismiss = { viewing = null })
        }
    }
}

@Composable
private fun PhotoSetRow(day: LocalDate, photos: List<ProgressPhoto>, onOpen: (ProgressPhoto) -> Unit) {
    val fmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val weight = photos.firstNotNullOfOrNull { it.weightKg }
        val display = LocalBodyDisplay.current
        Text(day.format(fmt) + (weight?.takeIf { display.showNumbers }?.let { " · ${display.units.weight(it)}" } ?: ""), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pose.entries.forEach { pose ->
                val photo = photos.firstOrNull { it.pose == pose }
                PhotoThumb(photo, pose, Modifier.weight(1f), onClick = photo?.let { { onOpen(it) } })
            }
        }
    }
}

@Composable
private fun PhotoViewer(photo: ProgressPhoto, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            PhotoImage(photo.fileName, "${photo.pose.label} photo", Modifier.fillMaxWidth().aspectRatio(PHOTO_ASPECT).align(Alignment.Center), maxPx = 1600, contentScale = ContentScale.Fit)
            Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { confirm = true }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Delete", color = Color.White) }
                Button(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Close") }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete this photo?") },
            text = { Text("It's removed from this phone. This can't be undone.") },
            confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep") } },
        )
    }
}
