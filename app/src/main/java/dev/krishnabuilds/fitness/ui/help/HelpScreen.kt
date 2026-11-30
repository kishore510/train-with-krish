package dev.krishnabuilds.fitness.ui.help

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.krishnabuilds.fitness.domain.help.ChangeLog
import dev.krishnabuilds.fitness.domain.help.ChangeLogEntry
import dev.krishnabuilds.fitness.domain.help.Help
import dev.krishnabuilds.fitness.domain.help.HelpItem
import dev.krishnabuilds.fitness.domain.help.HelpTopic
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Reached from the "?" on every tab: the health guides, what's new, and searchable answers by area. Works offline. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit, onOpenGuides: () -> Unit = {}) {
    var query by rememberSaveable { mutableStateOf("") }
    var allNews by rememberSaveable { mutableStateOf(false) }
    val topics = remember(query) { Help.search(query) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Help & guides", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(60) },
                    placeholder = { Text("Search help, e.g. pounds or reminders") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isBlank()) {
                item {
                    SectionCard(title = "Health guides") {
                        Text(
                            "Short reads on protein, iron, sleep, strength, your waist and more, with sources.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = onOpenGuides, modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget)) {
                            Icon(Icons.Outlined.LocalLibrary, null)
                            Text("  Browse health guides")
                        }
                    }
                }
                item {
                    SectionCard(title = "What's new") {
                        val shown = if (allNews) ChangeLog.entries else ChangeLog.entries.take(1)
                        shown.forEachIndexed { i, e ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            NewsEntry(e)
                        }
                        if (ChangeLog.entries.size > 1) {
                            TextButton(onClick = { allNews = !allNews }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(if (allNews) "Show less" else "Earlier updates")
                            }
                        }
                    }
                }
            }
            if (topics.isEmpty()) {
                item {
                    Text(
                        "Nothing matches \"${query.trim()}\". Try a shorter word.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(topics, key = { it.id }) { TopicCard(it, startOpen = query.isNotBlank()) }
        }
    }
}

private val newsFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

@Composable
private fun NewsEntry(e: ChangeLogEntry) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(e.day.format(newsFmt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(e.title, style = MaterialTheme.typography.titleMedium)
        e.points.forEach { p ->
            Row {
                Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(p, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun TopicCard(t: HelpTopic, startOpen: Boolean) {
    var open by rememberSaveable(t.id, startOpen) { mutableStateOf(startOpen) }
    SectionCard(modifier = Modifier.animateContentSize()) {
        Surface(onClick = { open = !open }, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.emoji, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${t.items.size} ${if (t.items.size == 1) "answer" else "answers"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (open) "Collapse" else "Expand")
            }
        }
        if (open) t.items.forEach { QuestionRow(it) }
    }
}

@Composable
private fun QuestionRow(i: HelpItem) {
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(i.question, style = MaterialTheme.typography.titleSmall)
        Text(i.answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
