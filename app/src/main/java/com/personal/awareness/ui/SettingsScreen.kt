package com.personal.awareness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.personal.awareness.data.preferences.AppSettings
import com.personal.awareness.data.preferences.SettingsRepository
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    onSaved: (hour: Int, minute: Int, message: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val savedSettings by settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()

    var geminiApiKey by remember { mutableStateOf("") }
    var notionToken by remember { mutableStateOf("") }
    var dailySummaryDbId by remember { mutableStateOf("") }
    var activityLogDbId by remember { mutableStateOf("") }
    var syncHourText by remember { mutableStateOf("23") }
    var syncMinuteText by remember { mutableStateOf("55") }

    var showGeminiKey by remember { mutableStateOf(false) }
    var showNotionToken by remember { mutableStateOf(false) }

    LaunchedEffect(savedSettings) {
        geminiApiKey = savedSettings.geminiApiKey
        notionToken = savedSettings.notionToken
        dailySummaryDbId = savedSettings.dailySummaryDbId
        activityLogDbId = savedSettings.activityLogDbId
        syncHourText = "%02d".format(savedSettings.syncHour)
        syncMinuteText = "%02d".format(savedSettings.syncMinute)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Pengaturan",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "API Key dan Token disimpan terenkripsi menggunakan Android Keystore.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = geminiApiKey,
            onValueChange = { geminiApiKey = it },
            label = { Text("Gemini API Key") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                    Icon(
                        imageVector = if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "Toggle visibility"
                    )
                }
            }
        )

        OutlinedTextField(
            value = notionToken,
            onValueChange = { notionToken = it },
            label = { Text("Notion Integration Token") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showNotionToken) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showNotionToken = !showNotionToken }) {
                    Icon(
                        imageVector = if (showNotionToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "Toggle visibility"
                    )
                }
            }
        )

        OutlinedTextField(
            value = dailySummaryDbId,
            onValueChange = { dailySummaryDbId = it },
            label = { Text("Daily Summary Database ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = activityLogDbId,
            onValueChange = { activityLogDbId = it },
            label = { Text("Activity Log Database ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Jadwal Auto-Sync Harian",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = syncHourText,
                onValueChange = { input ->
                    if (input.length <= 2 && input.all { it.isDigit() }) {
                        syncHourText = input
                    }
                },
                label = { Text("Jam (00-23)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = syncMinuteText,
                onValueChange = { input ->
                    if (input.length <= 2 && input.all { it.isDigit() }) {
                        syncMinuteText = input
                    }
                },
                label = { Text("Menit (00-59)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                val hour = syncHourText.toIntOrNull()?.coerceIn(0, 23) ?: 23
                val minute = syncMinuteText.toIntOrNull()?.coerceIn(0, 59) ?: 55
                scope.launch {
                    settingsRepository.saveSettings(
                        AppSettings(
                            geminiApiKey = geminiApiKey,
                            notionToken = notionToken,
                            dailySummaryDbId = dailySummaryDbId,
                            activityLogDbId = activityLogDbId,
                            syncHour = hour,
                            syncMinute = minute
                        )
                    )
                    onSaved(
                        hour,
                        minute,
                        "Pengaturan tersimpan (Auto-sync %02d:%02d)".format(hour, minute)
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Simpan Pengaturan")
        }
    }
}
