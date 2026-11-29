package dev.krishnabuilds.fitness.ui.reminders

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.krishnabuilds.fitness.ui.components.SectionCard
import dev.krishnabuilds.fitness.ui.components.TapTarget

/** Steps for one phone maker's battery settings. */
data class MakerTips(val name: String, val makers: Set<String>, val steps: List<String>)

/** Phone makers whose battery savers are known to hold back alarms, with where to look. */
val MAKER_TIPS = listOf(
    MakerTips(
        "Samsung", setOf("samsung"),
        listOf(
            "Settings → Apps → this app → Battery → Unrestricted.",
            "Settings → Battery → Background usage limits → Never sleeping apps → add this app.",
            "Make sure it isn't in Sleeping apps or Deep sleeping apps.",
        ),
    ),
    MakerTips(
        "Xiaomi, Redmi, POCO", setOf("xiaomi", "redmi", "poco"),
        listOf(
            "Settings → Apps → Manage apps → this app → Autostart: on.",
            "Same screen → Battery saver → No restrictions.",
            "In recent apps, long-press this app and tap the lock, so cleaning doesn't close it.",
        ),
    ),
    MakerTips(
        "OnePlus, OPPO, realme", setOf("oneplus", "oppo", "realme"),
        listOf(
            "Settings → Apps → this app → Battery usage → Allow background activity and Allow auto launch.",
            "Settings → Battery → turn off Optimise battery use for this app (wording varies by version).",
            "In recent apps, lock this app so cleaning doesn't close it.",
        ),
    ),
    MakerTips(
        "Vivo, iQOO", setOf("vivo", "iqoo"),
        listOf(
            "Settings → Battery → Background power consumption management → this app → Allow.",
            "Settings → Apps → Autostart → turn on for this app.",
        ),
    ),
    MakerTips(
        "Pixel and others", emptySet(),
        listOf("Settings → Apps → this app → Battery (or App battery usage) → Unrestricted."),
    ),
)

/** The tips for this phone's maker first, the rest after. */
fun tipsFor(manufacturer: String): List<MakerTips> {
    val m = manufacturer.lowercase()
    // No specific tips for this maker: the general steps come first.
    val mine = MAKER_TIPS.firstOrNull { tips -> tips.makers.any { m.contains(it) } } ?: MAKER_TIPS.first { it.makers.isEmpty() }
    return listOf(mine) + MAKER_TIPS.filter { it != mine }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryGuideScreen(onBack: () -> Unit, viewModel: RemindersViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.refreshStatus()
        onPauseOrDispose { }
    }
    val unrestricted = (state as? RemindersUiState.Ready)?.status?.batteryUnrestricted ?: false
    val tips = tipsFor(Build.MANUFACTURER)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Reminders not arriving?", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SectionCard(title = "Battery optimisation") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (unrestricted) Icons.Outlined.CheckCircle else Icons.Outlined.BatteryChargingFull, null,
                            tint = if (unrestricted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            if (unrestricted) "  Android isn't holding this app back." else "  Android may delay this app's reminders.",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Text(
                        "To save battery, Android can hold an app's alarms until you next pick up the phone. Letting this app run " +
                            "unrestricted costs very little: it only wakes for the reminders you set.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!unrestricted) {
                        Button(
                            onClick = {
                                context.startSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
                        ) { Text("Let reminders through") }
                    }
                    OutlinedButton(
                        onClick = { context.startSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = TapTarget),
                    ) { Text("Open battery settings") }
                }
            }
            items(tips, key = { it.name }) { t ->
                val mine = t == tips.first() && t.makers.isNotEmpty()
                SectionCard(title = if (mine) "${t.name} (this phone)" else t.name) {
                    t.steps.forEachIndexed { i, step ->
                        Text("${i + 1}. $step", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item {
                Text(
                    "Menu names change between versions; if a step doesn't match, search Settings for \"battery\" or \"autostart\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
