package dev.krishnabuilds.fitness.ui.photos

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import dev.krishnabuilds.fitness.data.db.ProgressPhoto
import dev.krishnabuilds.fitness.domain.progress.Pose

/** Loads a stored photo at about the given long-edge size; null if it can't. */
typealias PhotoLoader = suspend (fileName: String, maxPx: Int) -> ImageBitmap?

/** Provided by each screen from its view model, so photo views stay plain composables. */
val LocalPhotoLoader = staticCompositionLocalOf<PhotoLoader> { { _, _ -> null } }

/** Portrait frame used for every progress photo. */
const val PHOTO_ASPECT = 3f / 4f

@Composable
fun PhotoImage(
    fileName: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxPx: Int = 1200,
    contentScale: ContentScale = ContentScale.Crop,
    alpha: Float = 1f,
) {
    val loader = LocalPhotoLoader.current
    val bitmap by produceState<ImageBitmap?>(null, fileName, maxPx) { value = loader(fileName, maxPx) }
    Box(modifier, contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it, contentDescription, Modifier.fillMaxSize(), contentScale = contentScale, alpha = alpha) }
    }
}

/** A small portrait tile: the photo, or the pose's name on a tonal fill when there's none. */
@Composable
fun PhotoThumb(photo: ProgressPhoto?, pose: Pose, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val content: @Composable () -> Unit = {
        if (photo != null) {
            PhotoImage(photo.fileName, "${pose.label} photo", Modifier.fillMaxSize(), maxPx = 480)
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(pose.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val m = modifier.aspectRatio(PHOTO_ASPECT)
    if (onClick != null) {
        Surface(onClick = onClick, modifier = m, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) { content() }
    } else {
        Surface(modifier = m, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) { content() }
    }
}
