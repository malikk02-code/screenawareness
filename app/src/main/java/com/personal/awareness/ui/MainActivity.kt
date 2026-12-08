package com.personal.awareness.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.personal.awareness.AwarenessApp
import com.personal.awareness.ui.theme.ScreenAwarenessTheme
import com.personal.awareness.worker.SyncScheduler
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class NavTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Default.Dashboard),
    HISTORY("Riwayat", Icons.Default.History),
    SETTINGS("Pengaturan", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as AwarenessApp

        setContent {
            ScreenAwarenessTheme {
                AwarenessMainScaffold(app = app)
            }
        }
    }
}

@Composable
private fun AwarenessMainScaffold(app: AwarenessApp) {
    var currentTab by rememberSaveable { mutableStateOf(NavTab.DASHBOARD) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        when (currentTab) {
            NavTab.DASHBOARD -> DashboardScreen(
                logDao = app.database.logDao(),
                settingsRepository = app.settingsRepository,
                geminiApiService = app.geminiApiService,
                syncOrchestrator = app.syncOrchestrator,
                onShowMessage = { msg -> showMessage(msg) },
                modifier = Modifier.padding(innerPadding)
            )
            NavTab.HISTORY -> HistoryScreen(
                logDao = app.database.logDao(),
                onRetrySync = { date ->
                    scope.launch {
                        showMessage("Mencoba sync ulang untuk $date...")
                        val parsedDate = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now() }
                        val result = app.syncOrchestrator.executeSync(parsedDate)
                        result.onSuccess { outcome ->
                            showMessage("Sync ulang $date berhasil (${outcome.activityCount} aktivitas)")
                        }.onFailure { err ->
                            showMessage("Gagal sync ulang: ${err.message}")
                        }
                    }
                },
                modifier = Modifier.padding(innerPadding)
            )
            NavTab.SETTINGS -> SettingsScreen(
                settingsRepository = app.settingsRepository,
                onSaved = { hour, minute, msg ->
                    SyncScheduler.scheduleDailySync(app, hour, minute)
                    showMessage(msg)
                },
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}
