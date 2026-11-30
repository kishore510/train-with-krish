package dev.krishnabuilds.fitness.ui.photos

import dev.krishnabuilds.fitness.ui.components.LocalBodyDisplay
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.data.db.ProgressPhoto
import dev.krishnabuilds.fitness.domain.progress.Pose
import dev.krishnabuilds.fitness.ui.components.ChoiceChips
import dev.krishnabuilds.fitness.ui.components.EmptyState
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

enum class CompareMode(val label: String) { SIDE_BY_SIDE("Side by side"), SLIDER("Slider") }

/** Two dates of the same pose, side by side or under a draggable divider. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoCompareScreen(onBack: () -> Unit, viewModel: PhotosViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalPhotoLoader provides viewModel::loadPhoto) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Compare") },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { padding ->
            val s = state as? PhotosUiState.Ready ?: return@Scaffold
            CompareContent(s.photos, Modifier.padding(padding))
        }
    }
}

@Composable
fun CompareContent(photos: List<ProgressPhoto>, modifier: Modifier = Modifier) {
    val poses = Pose.entries.filter { p -> photos.count { it.pose == p } >= 2 }
    if (poses.isEmpty()) {
        EmptyState("🪞", "Nothing to compare yet", "Take the same pose on two different days, and they line up here.", modifier)
        return
    }
    var pose by rememberSaveable { mutableStateOf(poses.first()) }
    if (pose !in poses) pose = poses.first()
    var mode by rememberSaveable { mutableStateOf(CompareMode.SLIDER) }
    // Newest first, as stored.
    val ofPose = photos.filter { it.pose == pose }
    var beforeId by rememberSaveable(pose) { mutableStateOf(ofPose.last().id) }
    var afterId by rememberSaveable(pose) { mutableStateOf(ofPose.first().id) }
    val before = ofPose.firstOrNull { it.id == beforeId } ?: ofPose.last()
    val after = ofPose.firstOrNull { it.id == afterId } ?: ofPose.first()
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChoiceChips(poses, pose, { it.label }, { pose = it })
        ChoiceChips(CompareMode.entries, mode, { it.label }, { mode = it })
        when (mode) {
            CompareMode.SIDE_BY_SIDE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(before to "Before", after to "After").forEach { (p, label) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
                            PhotoImage(p.fileName, "$label, ${p.day.format(fmt)}", Modifier.fillMaxWidth().aspectRatio(PHOTO_ASPECT), maxPx = 900)
                        }
                        Text("$label · ${p.day.format(fmt)}", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            CompareMode.SLIDER -> SliderCompare(before, after, "${before.day.format(fmt)} and ${after.day.format(fmt)}")
        }
        Summary(before, after)
        DateRow("Before", ofPose, before) { beforeId = it.id }
        DateRow("After", ofPose, after) { afterId = it.id }
    }
}

@Composable
private fun SliderCompare(before: ProgressPhoto, after: ProgressPhoto, description: String) {
    var fraction by remember { mutableFloatStateOf(0.5f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(PHOTO_ASPECT)
                .onSizeChanged { size = it }
                .semantics { contentDescription = "Before and after, $description. Drag to move the divider." }
                .pointerInput(Unit) { detectTapGestures { fraction = (it.x / this.size.width).coerceIn(0f, 1f) } }
                .pointerInput(Unit) { detectDragGestures { change, _ -> fraction = (change.position.x / this.size.width).coerceIn(0f, 1f) } },
        ) {
            PhotoImage(after.fileName, null, Modifier.fillMaxSize(), maxPx = 1400)
            PhotoImage(
                before.fileName,
                null,
                Modifier.fillMaxSize().drawWithContent { clipRect(right = this.size.width * fraction) { this@drawWithContent.drawContent() } },
                maxPx = 1400,
            )
            val x = with(density) { (size.width * fraction).toDp() }
            Box(Modifier.align(Alignment.CenterStart).offset(x = x - 1.dp).width(2.dp).fillMaxHeight().background(Color.White))
            Surface(
                color = Color.White,
                shape = CircleShape,
                shadowElevation = 2.dp,
                modifier = Modifier.size(28.dp).align(Alignment.CenterStart).offset(x = x - 14.dp),
            ) {}
            Tag("Before", Modifier.align(Alignment.TopStart))
            Tag("After", Modifier.align(Alignment.TopEnd))
        }
    }
}

@Composable
private fun Tag(text: String, modifier: Modifier) {
    Surface(color = Color.Black.copy(alpha = 0.55f), shape = MaterialTheme.shapes.small, modifier = modifier.padding(8.dp)) {
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun Summary(before: ProgressPhoto, after: ProgressPhoto) {
    val days = abs(ChronoUnit.DAYS.between(before.day, after.day))
    val weight = if (before.weightKg != null && after.weightKg != null) after.weightKg - before.weightKg else null
    val units = LocalBodyDisplay.current.units
    Text(
        listOfNotNull(
            "$days ${if (days == 1L) "day" else "days"} apart",
            weight?.let { units.weightChange(it) },
        ).joinToString(" · "),
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun DateRow(label: String, photos: List<ProgressPhoto>, selected: ProgressPhoto, onPick: (ProgressPhoto) -> Unit) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM yy", Locale.getDefault()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 16.dp)) {
            items(photos.reversed(), key = { it.id }) { p ->
                FilterChip(selected = p.id == selected.id, onClick = { onPick(p) }, label = { Text(p.day.format(fmt)) }, modifier = Modifier.heightIn(min = 44.dp))
            }
        }
    }
}
