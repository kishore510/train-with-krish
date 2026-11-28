package dev.krishnabuilds.fitness.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.JournalDao
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.SectionCard
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JournalViewModel @Inject constructor(profiles: ProfileRepository, dao: JournalDao, clock: Clock) : ViewModel() {
    val entries: StateFlow<List<JournalEntry>> = profiles.activeProfile.flatMapLatest { p ->
        if (p == null) flowOf(emptyList()) else dao.observeSince(p.id, LocalDate.now(clock).minusDays(30))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

private val MOODS = listOf("😞", "😕", "😐", "🙂", "😄")

@Composable
fun JournalScreen(viewModel: JournalViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    if (entries.isEmpty()) {
        EmptyState(
            emoji = "📓",
            title = "Your journal",
            body = "Check-ins from Today show up here. Trends for weight, mood, energy and sleep, plus progress photos, arrive in a later update.",
            modifier = Modifier.statusBarsPadding(),
        )
        return
    }
    val fmt = DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.getDefault())
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Journal", style = MaterialTheme.typography.headlineLarge) }
        items(entries, key = { it.id }) { e ->
            SectionCard {
                Text(e.loggedAt.atZone(ZoneId.systemDefault()).format(fmt), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    listOfNotNull(
                        e.mood?.let { "Mood ${MOODS[it - 1]}" },
                        e.energy?.let { "Energy $it/5" },
                        e.sleepHours?.let { "Sleep ${it}h" },
                        e.weightKg?.let { "$it kg" },
                    ).joinToString("   "),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
