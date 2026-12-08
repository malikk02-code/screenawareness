package com.personal.awareness

import android.app.Application
import com.personal.awareness.data.local.AppDatabase
import com.personal.awareness.data.preferences.SettingsRepository
import com.personal.awareness.data.remote.GeminiApiService
import com.personal.awareness.data.remote.NotionApiService
import com.personal.awareness.worker.DailySyncOrchestrator
import com.personal.awareness.worker.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AwarenessApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: AppDatabase
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var geminiApiService: GeminiApiService
        private set

    lateinit var notionApiService: NotionApiService
        private set

    lateinit var syncOrchestrator: DailySyncOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        geminiApiService = GeminiApiService()
        notionApiService = NotionApiService()
        syncOrchestrator = DailySyncOrchestrator(
            context = this,
            database = database,
            settingsRepository = settingsRepository,
            geminiApiService = geminiApiService,
            notionApiService = notionApiService
        )

        appScope.launch {
            val settings = settingsRepository.getSettings()
            SyncScheduler.scheduleDailySync(this@AwarenessApp, settings.syncHour, settings.syncMinute)
        }
    }
}
