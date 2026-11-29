package dev.krishnabuilds.fitness.ui.photos

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TimerOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.data.db.ProgressPhoto
import dev.krishnabuilds.fitness.domain.progress.Pose
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.TapTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.launch

/**
 * Takes a set of progress photos with the camera. The last photo of the same pose is
 * laid faintly over the preview, so the next one lines up. A self-timer helps when
 * nobody else is holding the phone. Each shot is shown to keep or retake.
 */
@Composable
fun PhotoCaptureScreen(onDone: () -> Unit, viewModel: PhotosViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    CompositionLocalProvider(LocalPhotoLoader provides viewModel::loadPhoto) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (granted) {
                Camera(viewModel, onDone)
            } else {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "The camera is needed to take progress photos. They're saved only inside this app, on this phone.",
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(Modifier.size(16.dp))
                    if (!asked) Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                    else Text("Allow it in Settings → Apps → Permissions, or import photos instead.", color = Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.size(8.dp))
                    OutlinedButton(onClick = onDone) { Text("Back", color = Color.White) }
                }
            }
        }
    }
}

@Composable
private fun Camera(viewModel: PhotosViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val s = state as? PhotosUiState.Ready

    var pose by rememberSaveable { mutableStateOf<Pose?>(null) }
    var front by rememberSaveable { mutableStateOf(false) }
    var ghost by rememberSaveable { mutableStateOf(true) }
    var timer by rememberSaveable { mutableStateOf(false) }
    var countdown by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf<ProgressPhoto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Start on the first pose not yet taken today.
    LaunchedEffect(s != null) {
        if (s != null && pose == null) pose = Pose.entries.firstOrNull { it !in s.takenToday } ?: Pose.FRONT
    }
    val current = pose ?: Pose.FRONT
    val reference = s?.of(current)?.firstOrNull { it.id != review?.id && it.day != s.today }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val ratio = remember { ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build() }
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setResolutionSelector(ratio).build()
    }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    LaunchedEffect(front) {
        val p = cameraProvider(context)
        provider = p
        val preview = Preview.Builder().setResolutionSelector(ratio).build().also { it.surfaceProvider = previewView.surfaceProvider }
        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        runCatching {
            p.unbindAll()
            p.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            error = null
        }.onFailure { error = if (front) "No front camera" else "Couldn't start the camera" }
    }
    DisposableEffect(Unit) { onDispose { provider?.unbindAll() } }

    fun shoot() {
        if (busy) return
        busy = true
        scope.launch {
            if (timer) for (n in TIMER_SECONDS downTo 1) { countdown = n; delay(1_000) }
            countdown = 0
            val file = viewModel.newCaptureFile()
            imageCapture.takePicture(
                ImageCapture.OutputFileOptions.Builder(file).build(),
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        scope.launch {
                            review = viewModel.keep(file, current, mirror = front)
                            busy = false
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        file.delete()
                        error = "Couldn't take the photo"
                        busy = false
                    }
                },
            )
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White) }
            Text("${current.label} photo", color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            s?.let { Text("${it.takenToday.size}/${Pose.entries.size} today", color = Color.White, style = MaterialTheme.typography.labelLarge) }
        }

        Box(Modifier.fillMaxWidth().aspectRatio(PHOTO_ASPECT), contentAlignment = Alignment.Center) {
            val shown = review
            if (shown != null) {
                PhotoImage(shown.fileName, "${shown.pose.label} photo just taken", Modifier.fillMaxSize(), maxPx = 1200)
            } else {
                AndroidView({ previewView }, Modifier.fillMaxSize())
                if (ghost && reference != null) {
                    PhotoImage(reference.fileName, null, Modifier.fillMaxSize(), maxPx = 1200, alpha = GHOST_ALPHA)
                }
                // A faint frame edge, so the head and feet sit in the same place every time.
                Box(Modifier.fillMaxSize().padding(horizontal = 1.dp).border(1.dp, Color.White.copy(alpha = 0.25f)))
            }
            if (countdown > 0) Text("$countdown", color = Color.White, style = MaterialTheme.typography.displayLarge)
            error?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)) }
        }

        Column(Modifier.fillMaxWidth().weight(1f).padding(16.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            val shown = review
            if (shown != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.delete(shown); review = null }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) {
                        Text("Retake", color = Color.White)
                    }
                    Button(onClick = {
                        review = null
                        val taken = (s?.takenToday.orEmpty()) + current
                        val next = Pose.entries.firstOrNull { it !in taken }
                        if (next == null) onDone() else pose = next
                    }, modifier = Modifier.weight(1f).heightIn(min = TapTarget)) { Text("Keep") }
                }
            } else {
                Surface(color = Color.White, shape = MaterialTheme.shapes.medium) {
                    ChoiceChips(Pose.entries, current, { it.label + if (s != null && it in s.takenToday) " ✓" else "" }, { pose = it }, Modifier.padding(8.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = { ghost = !ghost }, enabled = reference != null, modifier = Modifier.size(52.dp)) {
                        Icon(if (ghost) Icons.Outlined.Layers else Icons.Outlined.LayersClear, if (ghost) "Hide last photo" else "Show last photo")
                    }
                    Surface(
                        onClick = { shoot() },
                        enabled = !busy && error == null,
                        shape = CircleShape,
                        color = Color.White,
                        modifier = Modifier.size(76.dp).border(4.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                    ) {}
                    FilledTonalIconButton(onClick = { timer = !timer }, modifier = Modifier.size(52.dp)) {
                        Icon(if (timer) Icons.Outlined.Timer else Icons.Outlined.TimerOff, if (timer) "Timer on, $TIMER_SECONDS seconds" else "Timer off")
                    }
                    FilledTonalIconButton(onClick = { front = !front }, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Outlined.Cameraswitch, "Switch camera")
                    }
                }
            }
        }
    }
}

private const val GHOST_ALPHA = 0.4f
private const val TIMER_SECONDS = 5

private suspend fun cameraProvider(context: Context): ProcessCameraProvider = suspendCancellableCoroutine { cont ->
    val future = ProcessCameraProvider.getInstance(context)
    future.addListener({
        runCatching { future.get() }.onSuccess { cont.resume(it) }.onFailure { cont.resumeWithException(it) }
    }, ContextCompat.getMainExecutor(context))
}
