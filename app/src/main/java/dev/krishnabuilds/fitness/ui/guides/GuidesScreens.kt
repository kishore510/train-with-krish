package dev.krishnabuilds.fitness.ui.guides

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.domain.guides.Block
import dev.krishnabuilds.fitness.domain.guides.Guide
import dev.krishnabuilds.fitness.domain.guides.GuideCategory
import dev.krishnabuilds.fitness.domain.guides.Span
import dev.krishnabuilds.fitness.ui.components.EmptyState
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuideScaffold(title: String, onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { content(it) }
}

@Composable
fun GuidesScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: GuideLibraryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    GuideLibrary(state, onBack, onOpen)
}

@Composable
fun GuideLibrary(state: LibraryState, onBack: () -> Unit = {}, onOpen: (String) -> Unit = {}) {
    GuideScaffold("Health guides", onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "Short reads from public health guidance, each with its sources. They work offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GuideCategory.entries.forEach { cat ->
                val inCat = state.guides.filter { it.category == cat }
                if (inCat.isEmpty()) return@forEach
                item(key = "h-$cat") {
                    Text("${cat.emoji}  ${cat.label}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
                }
                items(inCat, key = { it.id }) { g -> GuideRow(g, read = g.id in state.read) { onOpen(g.id) } }
            }
        }
    }
}

@Composable
private fun GuideRow(g: Guide, read: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(g.title, style = MaterialTheme.typography.titleMedium)
                Text(g.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${g.minutes} min read" + if (read) " · read" else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (read) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun GuideScreen(onBack: () -> Unit, viewModel: GuideViewModel = hiltViewModel()) {
    GuideArticle(viewModel.guide, onBack)
}

@Composable
fun GuideArticle(guide: Guide?, onBack: () -> Unit = {}) {
    GuideScaffold(guide?.category?.label ?: "Guide", onBack) { padding ->
        if (guide == null) {
            Box(Modifier.padding(padding)) { EmptyState("📖", "Guide not found", "It may have been removed in an update.") }
            return@GuideScaffold
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(guide.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                    Text("${guide.category.emoji} ${guide.category.label} · ${guide.minutes} min read", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(guide.blocks) { b -> BlockView(b) }
            item {
                SectionCard(title = "Sources") {
                    guide.sources.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    Text(
                        "General information, not medical advice. If something here doesn't fit your situation, talk to your GP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun annotated(spans: List<Span>) = buildAnnotatedString {
    spans.forEach { s -> if (s.bold) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(s.text) } else append(s.text) }
}

@Composable
private fun BlockView(b: Block) {
    when (b) {
        is Block.Heading -> Text(b.text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
        is Block.Paragraph -> Text(annotated(b.spans), style = MaterialTheme.typography.bodyLarge)
        is Block.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            b.items.forEach { item ->
                Row {
                    Text("•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(20.dp))
                    Text(annotated(item), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Today's card: one guide picked for this person, with read and not-now. */
@Composable
fun GuideForYouCard(guide: Guide, onRead: () -> Unit, onSkip: () -> Unit) {
    SectionCard {
        Text("GUIDE FOR YOU", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Top) {
            Text(guide.category.emoji, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.width(40.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(guide.title, style = MaterialTheme.typography.titleLarge)
                Text(guide.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp)) { Text("Not now") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onRead, modifier = Modifier.heightIn(min = TapTarget)) { Text("Read · ${guide.minutes} min") }
        }
    }
}
