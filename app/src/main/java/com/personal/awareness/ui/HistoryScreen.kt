package com.personal.awareness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personal.awareness.data.local.LogDao
import com.personal.awareness.data.local.SyncRecordEntity

@Composable
fun HistoryScreen(
    logDao: LogDao,
    onRetrySync: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val records by logDao.observeAllSyncRecords().collectAsState(initial = emptyList())

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Riwayat Sync",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        if (records.isEmpty()) {
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Belum ada riwayat sync harian. Hasil sync AI & Notion (berhasil maupun gagal untuk retry) akan tampil di sini.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(records, key = { it.date }) { record ->
                SyncHistoryCard(record = record, onRetry = { onRetrySync(record.date) })
            }
        }
    }
}

@Composable
private fun SyncHistoryCard(
    record: SyncRecordEntity,
    onRetry: () -> Unit
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = record.date,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                AssistChip(
                    onClick = {},
                    label = { Text(record.status) }
                )
            }

            if (record.awarenessScore != null) {
                Text(
                    text = "Skor Kesadaran: ${record.awarenessScore}/10 • Total ${record.totalMinutes}m • Scrolling ${record.scrollingMinutes}m",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!record.honestEvaluation.isNullOrBlank()) {
                Text(
                    text = record.honestEvaluation,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (!record.errorMessage.isNullOrBlank()) {
                Text(
                    text = "Error: ${record.errorMessage}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (record.status != "SUCCESS") {
                FilledTonalButton(onClick = onRetry) {
                    Text("Coba Sync Ulang")
                }
            }
        }
    }
}
