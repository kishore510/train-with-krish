package dev.krishnabuilds.fitness.ui.photos

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.db.ProgressPhoto
import dev.krishnabuilds.fitness.data.photos.PhotoStore
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.progress.Pose
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

sealed interface PhotosUiState {
    data object Loading : PhotosUiState
    data object NoProfile : PhotosUiState
    data class Ready(val profile: Profile, val photos: List<ProgressPhoto>, val today: LocalDate) : PhotosUiState {
        /** Newest first. */
        fun of(pose: Pose): List<ProgressPhoto> = photos.filter { it.pose == pose }
        val takenToday: Set<Pose> get() = photos.filter { it.day == today }.map { it.pose }.toSet()
    }
}

/** Shared by the photo list, the camera and the compare screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PhotosViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val store: PhotoStore,
    private val clock: Clock,
) : ViewModel() {
    val state: StateFlow<PhotosUiState> = profiles.activeProfile.flatMapLatest { p ->
        if (p == null) flowOf(PhotosUiState.NoProfile)
        else store.observe(p.id).map { PhotosUiState.Ready(p, it, LocalDate.now(clock)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PhotosUiState.Loading)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    fun newCaptureFile(): File = store.newCaptureFile()

    /** Keeps a capture; returns null (and says why) if it couldn't be saved. */
    suspend fun keep(capture: File, pose: Pose, mirror: Boolean): ProgressPhoto? {
        val profile = profiles.activeProfile.first() ?: return null
        return runCatching { store.keepCapture(profile.id, pose, capture, mirror) }
            .onFailure { _messages.tryEmit("Couldn't save the photo") }
            .getOrNull()
    }

    fun import(pose: Pose, uri: Uri) = viewModelScope.launch {
        val profile = profiles.activeProfile.first() ?: return@launch
        runCatching { store.import(profile.id, pose, uri) }
            .onSuccess { _messages.emit("${pose.label} photo added for ${it.day}") }
            .onFailure { _messages.emit("Couldn't read that picture") }
    }

    fun delete(photo: ProgressPhoto) = viewModelScope.launch { store.delete(photo) }

    suspend fun loadPhoto(fileName: String, maxPx: Int): ImageBitmap? = store.load(fileName, maxPx)
}
