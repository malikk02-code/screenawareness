package com.personal.awareness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.personal.awareness.data.local.ContextLogEntity
import com.personal.awareness.data.local.LogDao
import com.personal.awareness.data.local.SyncRecordEntity
import com.personal.awareness.data.preferences.SettingsRepository
import com.personal.awareness.data.remote.DailyPayloadBuilder
import com.personal.awareness.data.remote.GeminiApiService
import com.personal.awareness.data.remote.dto.DailyEvaluationResult
import com.personal.awareness.service.AppUsageItem
import com.personal.awareness.service.DailyUsageSnapshot
import com.personal.awareness.service.PermissionHelper
import com.personal.awareness.service.PermissionStatus
import com.personal.awareness.service.UsageStatsCollector
import com.personal.awareness.worker.DailySyncOrchestrator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    logDao: LogDao,
    settingsRepository: SettingsRepository,
    geminiApiService: GeminiApiService,
    syncOrchestrator: DailySyncOrchestrator,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val collector = remember(context) { UsageStatsCollector(context.applicationContext) }
    val todayString = remember { LocalDate.now().toString() }

    var permissionStatus by remember { mutableStateOf(PermissionHelper.checkAll(context)) }
    var snapshot by remember {
        mutableStateOf(DailyUsageSnapshot(LocalDate.now(), 0L, 0, emptyList()))
    }
    var isRefreshing by remember { mutableStateOf(false) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var aiEvaluation by remember { mutableStateOf<DailyEvaluationResult?>(null) }

    val contextLogs by logDao.observeContextLogsForDate(todayString)
        .collectAsState(initial = emptyList())
    val latestSync by logDao.observeLatestSyncRecord()
        .collectAsState(initial = null)

    fun refreshData() {
        scope.launch {
            isRefreshing = true
            permissionStatus = PermissionHelper.checkAll(context)
            snapshot = withContext(Dispatchers.IO) { collector.collectToday() }
            isRefreshing = false
        }
    }

    fun runAiPreview() {
        if (isAnalyzing || isSyncing) return
        scope.launch {
            isAnalyzing = true
            val settings = settingsRepository.getSettings()
            val freshSnapshot = withContext(Dispatchers.IO) { collector.collectToday() }
            snapshot = freshSnapshot
            val logs = withContext(Dispatchers.IO) { logDao.getContextLogsForDate(todayString) }
            val payload = DailyPayloadBuilder.build(freshSnapshot, logs)
            val result = geminiApiService.evaluateDay(settings.geminiApiKey, payload)
            result.onSuccess { eval ->
                aiEvaluation = eval
                onShowMessage("Evaluasi AI selesai (Skor ${eval.summary.awarenessScore}/10)")
            }.onFailure { err ->
                onShowMessage(err.message ?: "Gagal memanggil Gemini API")
            }
            isAnalyzing = false
        }
    }

    fun runManualSync() {
        if (isSyncing || isAnalyzing) return
        scope.launch {
            isSyncing = true
            val result = syncOrchestrator.executeSync(LocalDate.now())
            result.onSuccess { outcome ->
                aiEvaluation = outcome.evaluation
                onShowMessage("Berhasil sync ke Notion (${outcome.activityCount} aktivitas, Skor ${outcome.evaluation.summary.awarenessScore}/10)")
            }.onFailure { err ->
                onShowMessage(err.message ?: "Gagal sync ke Notion")
            }
            isSyncing = false
        }
    }

    LaunchedEffect(Unit) { refreshData() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshData() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Dashboard Hari Ini",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = todayString,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { refreshData() }, enabled = !isRefreshing) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh data")
                }
            }
        }

        item {
            PermissionBanner(
                status = permissionStatus,
                onOpenUsageAccess = { context.startActivity(PermissionHelper.usageAccessSettingsIntent()) },
                onOpenAccessibility = { context.startActivity(PermissionHelper.accessibilitySettingsIntent()) },
                onOpenBatteryOpt = { context.startActivity(PermissionHelper.batteryOptimizationIntent(context)) }
            )
        }

        item {
            TodaySummaryCard(
                snapshot = snapshot,
                latestSync = latestSync,
                isAnalyzing = isAnalyzing,
                isSyncing = isSyncing,
                onAnalyzeAiClick = { runAiPreview() },
                onManualSyncClick = { runManualSync() }
            )
        }

        aiEvaluation?.let { evaluation ->
            item {
                AiEvaluationPreviewCard(evaluation = evaluation)
            }
        }

        item {
            Text(
                text = "Penggunaan Aplikasi (${snapshot.apps.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (!permissionStatus.hasUsageAccess) {
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Aktifkan izin Usage Access di atas agar durasi, frekuensi buka, dan waktu dominan aplikasi dapat terbaca.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else if (snapshot.apps.isEmpty()) {
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Belum ada aktivitas aplikasi tercatat hari ini.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(snapshot.apps, key = { it.packageName }) { item ->
                AppUsageRowCard(item = item)
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Konteks Brave & YouTube (${contextLogs.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (contextLogs.isEmpty()) {
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (permissionStatus.hasAccessibility) {
                            "Belum ada log konteks Brave/YouTube hari ini. Buka Brave atau YouTube minimal 10 detik untuk melihat hasil tangkapan di sini."
                        } else {
                            "Aktifkan Accessibility Service di atas agar domain Brave & judul video/Shorts YouTube dapat tercatat."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            item {
                ContextSummaryStrip(logs = contextLogs)
            }
            items(contextLogs.take(30), key = { it.id }) { log ->
                ContextLogCard(log = log)
            }
        }
    }
}

@Composable
private fun PermissionBanner(
    status: PermissionStatus,
    onOpenUsageAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenBatteryOpt: () -> Unit
) {
    if (status.allGranted) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Semua izin aktif (Usage Access, Accessibility, Battery)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        return
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Izin Diperlukan",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }

            PermissionRow(
                title = "Usage Access",
                granted = status.hasUsageAccess,
                onAction = onOpenUsageAccess
            )
            PermissionRow(
                title = "Accessibility Service",
                granted = status.hasAccessibility,
                onAction = onOpenAccessibility
            )
            PermissionRow(
                title = "Disable Battery Optimization",
                granted = status.isBatteryOptimizationDisabled,
                onAction = onOpenBatteryOpt
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (granted) "✓ $title" else "• $title",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer
        )
        if (!granted) {
            FilledTonalButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("Aktifkan", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun TodaySummaryCard(
    snapshot: DailyUsageSnapshot,
    latestSync: SyncRecordEntity?,
    isAnalyzing: Boolean,
    isSyncing: Boolean,
    onAnalyzeAiClick: () -> Unit,
    onManualSyncClick: () -> Unit
) {
    val topApp = snapshot.apps.firstOrNull()
    val syncLabel = latestSync?.let {
        val formatter = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
        "Sync terakhir: ${formatter.format(Date(it.syncedAtMillis))} (${it.status})"
    } ?: "Belum pernah sync ke Notion"

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricColumn(
                    label = "Total Layar",
                    value = formatDuration(snapshot.totalDurationMillis)
                )
                MetricColumn(
                    label = "Total Buka",
                    value = "${snapshot.totalOpenCount}x"
                )
                MetricColumn(
                    label = "Top App",
                    value = topApp?.appName?.take(12) ?: "-"
                )
            }

            HorizontalDivider()

            Text(
                text = syncLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(
                onClick = onAnalyzeAiClick,
                enabled = !isAnalyzing && !isSyncing,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isAnalyzing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Menganalisis dengan Gemini...")
                } else {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Preview Evaluasi AI (Gemini)")
                }
            }

            Button(
                onClick = onManualSyncClick,
                enabled = !isSyncing && !isAnalyzing,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Menyinkronkan ke Notion...")
                } else {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sync ke Notion Sekarang")
                }
            }
        }
    }
}

@Composable
private fun AiEvaluationPreviewCard(evaluation: DailyEvaluationResult) {
    val summary = evaluation.summary
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Evaluasi Jujur AI",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                AssistChip(
                    onClick = {},
                    label = { Text("Skor ${summary.awarenessScore}/10") }
                )
            }

            Text(
                text = "Positif ${summary.positiveMinutes}m • Scrolling ${summary.scrollingMinutes}m (${summary.scrollingOpenCount}x buka)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )

            Text(
                text = summary.honestEvaluation,
                style = MaterialTheme.typography.bodyMedium
            )

            HorizontalDivider()

            Text(
                text = "Saran Besok: ${summary.tomorrowAction}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )

            if (evaluation.activities.isNotEmpty()) {
                Text(
                    text = "Kategori AI (${evaluation.activities.size} aktivitas): " +
                        evaluation.activities.take(5).joinToString(" • ") {
                            "${it.source} [${it.category} ${it.durationMinutes}m]"
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
private fun MetricColumn(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun AppUsageRowCard(item: AppUsageItem) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.appName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.openCount}x buka • Dominan ${item.dominantTime.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            AssistChip(
                onClick = {},
                label = { Text(formatDuration(item.durationMillis)) }
            )
        }
    }
}

@Composable
private fun ContextSummaryStrip(logs: List<ContextLogEntity>) {
    val braveSec = logs.filter { it.sourceApp == "Brave" }.sumOf { it.durationSeconds }
    val ytVideoSec = logs.filter { it.sourceApp == "YouTube" && !it.isShorts }.sumOf { it.durationSeconds }
    val ytShortsSec = logs.filter { it.isShorts }.sumOf { it.durationSeconds }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricColumn(label = "Brave", value = formatSeconds(braveSec))
            MetricColumn(label = "YT Video", value = formatSeconds(ytVideoSec))
            MetricColumn(label = "YT Shorts", value = formatSeconds(ytShortsSec))
        }
    }
}

@Composable
private fun ContextLogCard(log: ContextLogEntity) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeStr = timeFormatter.format(Date(log.startedAtMillis))
    val labelColor = if (log.isShorts) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${log.sourceApp} • $timeStr",
                    style = MaterialTheme.typography.labelMedium,
                    color = labelColor,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = formatSeconds(log.durationSeconds),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = log.contentTitle,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!log.channelOrDomain.isNullOrBlank() && log.channelOrDomain != log.contentTitle) {
                Text(
                    text = log.channelOrDomain,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun formatSeconds(totalSeconds: Long): String {
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return when {
        mins >= 60 -> "${mins / 60}j ${mins % 60}m"
        mins > 0 -> "${mins}m ${secs}d"
        else -> "${secs}d"
    }
}

private fun formatDuration(millis: Long): String {
    val totalMinutes = (millis / 60_000L).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 -> "${hours}j ${minutes}m"
        totalMinutes > 0 -> "${minutes}m"
        else -> "<1m"
    }
}
